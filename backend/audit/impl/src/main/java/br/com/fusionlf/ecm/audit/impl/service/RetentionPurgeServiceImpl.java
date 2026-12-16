package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditPurgePort;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditPurgeResult;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import br.com.fusionlf.ecm.audit.api.exception.RetentionPurgeExecutionException;
import br.com.fusionlf.ecm.audit.api.exception.RetentionPurgeRejectedException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeRequest;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeRunView;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeService;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunPort;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunView;
import br.com.fusionlf.ecm.audit.impl.repository.AuditEventPurgeRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgePort;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgeResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * {@link RetentionPurgeService} orchestrator (RT-007, SPEC section 5.2/5.5):
 * <b>no ambient transaction</b> — no {@code @Transactional} anywhere on this
 * bean. Every run-row write goes through {@link RetentionRunPort} (own
 * {@code REQUIRES_NEW} tx, committed before any window opens; {@code
 * started_at} &lt; first DELETE by construction); every audit literal rides
 * one {@link TransactionTemplate} tx outside the window (the recorder is
 * fail-closed without a tx); every destructive batch is one {@code
 * REQUIRES_NEW} call on its port/executor bean.
 *
 * <p>Order is frozen (SPEC section 7.2): documents (binaries inside the port)
 * -&gt; ACL -&gt; audit window, looped per family until a zero batch. Dry-run
 * counts only through the three mirrors and never opens a window.
 *
 * <p>Manual scope (SPEC section 8.1): the tenant always comes from
 * {@link CompanyContext}; a foreign explicit tenant by a non-platform actor —
 * or a nonexistent run, or a global run confirmed by a non-platform actor —
 * answers the constant anti-oracle 404. Global manual runs exist only for
 * PLATFORM_ADMIN and, like scheduler-global and ERASURE runs, emit no
 * {@code audit_event} (SPEC section 5.2/D-E).
 *
 * <p><b>Recorder choreography (chosen where SPEC is silent, stated here):</b>
 * on request, the {@code RETENTION_PURGE_REQUESTED} line is recorded
 * <i>before</i> {@code createRun} in its own tx — a fail-closed recorder
 * failure leaves nothing created and propagates, never an orphan {@code
 * RUNNING} run. On confirm the {@code RETENTION_PURGE_CONFIRMED} line is
 * recorded after the batches but before {@code completeRun}: a failure closes
 * the run {@code FAILED} (step {@code AUDIT_EVENT}) with a typed execution
 * exception — committed batches are already destructive, so the failure is
 * surfaced, never silently swallowed nor resurrected.
 */
@Service
public class RetentionPurgeServiceImpl implements RetentionPurgeService {

    private static final Logger log = LoggerFactory.getLogger(RetentionPurgeServiceImpl.class);

    static final String NOT_FOUND_MESSAGE = "Resource not found";
    static final String LOCK_SQL = "SELECT pg_try_advisory_lock(hashtext('atlas.retention.purge'))";
    static final String UNLOCK_SQL = "SELECT pg_advisory_unlock(hashtext('atlas.retention.purge'))";

    static final String KEY_BINARIES_DELETED = "binaries_deleted";
    static final String KEY_DOCUMENTS_DELETED = "documents_deleted";
    static final String KEY_DOCUMENT_VERSIONS_DELETED = "document_versions_deleted";
    static final String KEY_DOCUMENT_LOCKS_DELETED = "document" + "_locks_deleted";
    static final String KEY_CONTENTS_DELETED = "contents_deleted";
    static final String KEY_ACL_EVENTS_DELETED = "acl_audit_events_deleted";
    static final String KEY_ACL_OPERATIONS_DELETED = "acl_audit_operations_deleted";
    static final String KEY_AUDIT_EVENTS_DELETED = "audit_events_deleted";
    static final String KEY_DANGLING_PENDING = "dangling_pending";
    static final String KEY_BATCHES_COMPLETED = "batches_completed";
    static final String KEY_CLIENT_IP_ERASED = "client_ip_erased";
    static final String KEY_CONFIRMED_SNAPSHOT = "confirmed_snapshot";
    static final String KEY_RUN_KIND = "run_kind";
    static final String KEY_FAILED_STEP = "failed_step";

    static final String STEP_DOCUMENTS = "DOCUMENTS";
    static final String STEP_ACL = "ACL";
    static final String STEP_AUDIT_EVENT = "AUDIT_EVENT";
    static final String STEP_DRY_RUN = "DRY_RUN";
    static final String STEP_CLIENT_IP = "CLIENT_IP";

    static final String REASON_HASH_MISMATCH = "HASH_MISMATCH";
    static final String REASON_SAME_ADMIN = "SAME_ADMIN";

    private static final String AUDIT_RESOURCE_TYPE = "RETENTION_PURGE_RUN";

    private final RetentionRunPort runPort;
    private final DocumentPurgePort documentPurgePort;
    private final AclAuditPurgePort aclAuditPurgePort;
    private final AuditEventPurgeRepository auditEventPurgeRepository;
    private final RetentionBatchExecutor batchExecutor;
    private final AuditRecorder auditRecorder;
    private final DataSource dataSource;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final boolean enabled;
    private final boolean dryRun;
    private final int batchSize;

    @Autowired
    public RetentionPurgeServiceImpl(RetentionRunPort runPort,
                                     DocumentPurgePort documentPurgePort,
                                     AclAuditPurgePort aclAuditPurgePort,
                                     AuditEventPurgeRepository auditEventPurgeRepository,
                                     RetentionBatchExecutor batchExecutor,
                                     AuditRecorder auditRecorder,
                                     DataSource dataSource,
                                     PlatformTransactionManager transactionManager,
                                     @Value("${atlas.retention.enabled:false}") boolean enabled,
                                     @Value("${atlas.retention.dry-run:true}") boolean dryRun,
                                     @Value("${atlas.retention.batch-size:500}") int batchSize) {
        this(runPort, documentPurgePort, aclAuditPurgePort, auditEventPurgeRepository,
                batchExecutor, auditRecorder, dataSource,
                new TransactionTemplate(transactionManager), Clock.systemUTC(),
                enabled, dryRun, batchSize);
    }

    /** Test seam: explicit clock + transaction template, no property resolution. */
    RetentionPurgeServiceImpl(RetentionRunPort runPort,
                              DocumentPurgePort documentPurgePort,
                              AclAuditPurgePort aclAuditPurgePort,
                              AuditEventPurgeRepository auditEventPurgeRepository,
                              RetentionBatchExecutor batchExecutor,
                              AuditRecorder auditRecorder,
                              DataSource dataSource,
                              TransactionTemplate transactions,
                              Clock clock,
                              boolean enabled,
                              boolean dryRun,
                              int batchSize) {
        this.runPort = Objects.requireNonNull(runPort, "runPort must not be null");
        this.documentPurgePort = Objects.requireNonNull(documentPurgePort, "documentPurgePort must not be null");
        this.aclAuditPurgePort = Objects.requireNonNull(aclAuditPurgePort, "aclAuditPurgePort must not be null");
        this.auditEventPurgeRepository = Objects.requireNonNull(auditEventPurgeRepository,
                "auditEventPurgeRepository must not be null");
        this.batchExecutor = Objects.requireNonNull(batchExecutor, "batchExecutor must not be null");
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource must not be null");
        this.transactions = Objects.requireNonNull(transactions, "transactions must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.enabled = enabled;
        this.dryRun = dryRun;
        this.batchSize = batchSize;
    }

    // ------------------------------------------------------------------
    // manual request
    // ------------------------------------------------------------------

    @Override
    public UUID requestManualPurge(RetentionPurgeRequest request) {
        Objects.requireNonNull(request, "retention purge request must not be null");
        UUID actorUserId = requireActor();
        UUID companyId = resolveRequestCompany(request);
        boolean global = companyId == null;

        OffsetDateTime now = now();
        Map<String, Object> counts = dryCounts(now, companyId);
        String hash = confirmationHash(companyId, counts);
        // F8: confirmed_snapshot is OMITTED at request time (SPEC object|null):
        // it is stamped only on confirm-execution paths (true snapshot), so a
        // requested-but-unconfirmed run never carries a false snapshot that
        // failRun's merge would preserve.

        // Trail FIRST, in its own tx (see class javadoc): a fail-closed
        // recorder failure leaves nothing created and propagates.
        if (!global) {
            recordInOwnTx(AuditAction.RETENTION_PURGE_REQUESTED, null, companyId, false, hash, counts);
        }
        UUID runId = runPort.createRun(RunKind.PURGE, companyId, true, actorUserId, hash, counts);
        log.info("retention purge requested runId={} companyId={} actorUserId={}", runId, companyId, actorUserId);
        return runId;
    }

    /**
     * Scope of a manual request (SPEC section 8.1 route rule): {@code
     * global=true} is PLATFORM_ADMIN only; an explicit foreign tenant by a
     * non-platform actor is the anti-oracle 404; no tenant anywhere is a
     * domain rejection.
     */
    private UUID resolveRequestCompany(RetentionPurgeRequest request) {
        UUID contextCompanyId = CompanyContext.getCurrentCompanyId();
        if (request.global()) {
            if (!CompanyContext.isPlatformAdmin()) {
                throw new RetentionPurgeRejectedException("Global retention purge requires PLATFORM_ADMIN",
                        RetentionPurgeRejectedException.Reason.GLOBAL_REQUIRES_PLATFORM_ADMIN);
            }
            return null;
        }
        if (request.companyId() == null) {
            if (contextCompanyId != null) {
                return contextCompanyId;
            }
            if (CompanyContext.isPlatformAdmin()) {
                throw new DomainException("Retention purge companyId is required without a company context");
            }
            throw new RetentionPurgeRejectedException(NOT_FOUND_MESSAGE,
                    RetentionPurgeRejectedException.Reason.NOT_FOUND);
        }
        if (!CompanyContext.isPlatformAdmin() && !request.companyId().equals(contextCompanyId)) {
            throw new RetentionPurgeRejectedException(NOT_FOUND_MESSAGE,
                    RetentionPurgeRejectedException.Reason.NOT_FOUND);
        }
        return request.companyId();
    }

    // ------------------------------------------------------------------
    // manual confirm
    // ------------------------------------------------------------------

    @Override
    public RetentionPurgeRunView confirmManualPurge(UUID runId, String confirmationHash) {
        RetentionRunView run = runPort.findRun(runId)
                .orElseThrow(() -> new RetentionPurgeRejectedException(NOT_FOUND_MESSAGE,
                        RetentionPurgeRejectedException.Reason.NOT_FOUND));
        // F7: tenant scope BEFORE kind — a foreign-tenant ERASURE run stays the
        // constant 404 (no kind oracle across tenants).
        boolean global = run.companyId() == null;
        if (!CompanyContext.isPlatformAdmin()) {
            // SPEC section 8.1: lookup scoped — another tenant OR a global run
            // for a non-platform actor answers the constant 404.
            if (global || !run.companyId().equals(CompanyContext.getCurrentCompanyId())) {
                throw new RetentionPurgeRejectedException(NOT_FOUND_MESSAGE,
                        RetentionPurgeRejectedException.Reason.NOT_FOUND);
            }
        }
        if (run.runKind() != RunKind.PURGE) {
            throw new RetentionPurgeRejectedException("Only PURGE runs confirm on this endpoint",
                    RetentionPurgeRejectedException.Reason.NOT_PURGE);
        }
        if (run.status() == RunStatus.COMPLETED || run.status() == RunStatus.REJECTED) {
            throw new RetentionPurgeRejectedException("Retention purge run is already terminal",
                    RetentionPurgeRejectedException.Reason.ALREADY_TERMINAL);
        }
        if (run.status() == RunStatus.FAILED
                && !STEP_CLIENT_IP.equals(run.counts() == null ? null : run.counts().get(KEY_FAILED_STEP))) {
            throw new RetentionPurgeRejectedException("Retention purge run failed on a non-resumable step",
                    RetentionPurgeRejectedException.Reason.ALREADY_TERMINAL);
        }
        // F7: scheduler-owned runs (requestedBy null, confirmationHash null) are
        // never manually confirmable — 409 with NO rejectRun (never burn the
        // scheduler run). Placed before the same-admin/hash paths so the hash
        // mismatch cannot rejectRun it either.
        if (run.requestedBy() == null) {
            throw new RetentionPurgeRejectedException("Retention purge run is already terminal",
                    RetentionPurgeRejectedException.Reason.ALREADY_TERMINAL);
        }

        UUID actorUserId = requireActor();
        if (actorUserId.equals(run.requestedBy())) {
            runPort.rejectRun(runId, REASON_SAME_ADMIN);
            // The refusal is already the trail (run REJECTED): a recorder
            // failure here must not mask the typed SAME_ADMIN refusal.
            if (!global) {
                recordRefusalQuietly(AuditAction.RETENTION_PURGE_REJECTED, runId, run.companyId(),
                        REASON_SAME_ADMIN, run.counts());
            }
            throw new RetentionPurgeRejectedException("Retention purge requires a second administrator",
                    RetentionPurgeRejectedException.Reason.SAME_ADMIN);
        }
        if (confirmationHash == null || !confirmationHash.equals(run.confirmationHash())) {
            rejectHashMismatch(run, global);
        }

        OffsetDateTime now = now();
        Map<String, Object> currentDry;
        try {
            currentDry = dryCounts(now, run.companyId());
        } catch (RuntimeException failure) {
            throw executionFailure(runId, actorUserId, STEP_DRY_RUN, failure, baseCounts(run));
        }
        if (!confirmationHash(run.companyId(), currentDry).equals(run.confirmationHash())) {
            rejectHashMismatch(run, global);
        }

        Connection lockConnection;
        try {
            lockConnection = tryAcquireLock();
        } catch (SQLException failure) {
            throw executionFailure(runId, actorUserId, STEP_DRY_RUN, failure, baseCounts(run));
        }
        if (lockConnection == null) {
            throw new RetentionPurgeRejectedException("Another retention purge run is in progress",
                    RetentionPurgeRejectedException.Reason.RUN_IN_PROGRESS);
        }
        try {
            // F3 (TOCTOU): under the advisory lock, re-read the run and repeat
            // kind + terminal-status + tenant-scope checks before any batch —
            // a racing confirmer that completed between the pre-lock read and
            // lock acquisition is caught here (409, zero batches executed).
            RetentionRunView locked = runPort.findRun(runId)
                    .orElseThrow(() -> new RetentionPurgeRejectedException(NOT_FOUND_MESSAGE,
                            RetentionPurgeRejectedException.Reason.NOT_FOUND));
            boolean lockedGlobal = locked.companyId() == null;
            if (!CompanyContext.isPlatformAdmin()
                    && (lockedGlobal || !locked.companyId().equals(CompanyContext.getCurrentCompanyId()))) {
                throw new RetentionPurgeRejectedException(NOT_FOUND_MESSAGE,
                        RetentionPurgeRejectedException.Reason.NOT_FOUND);
            }
            if (locked.runKind() != RunKind.PURGE) {
                throw new RetentionPurgeRejectedException("Only PURGE runs confirm on this endpoint",
                        RetentionPurgeRejectedException.Reason.NOT_PURGE);
            }
            if (locked.status() == RunStatus.COMPLETED || locked.status() == RunStatus.REJECTED) {
                throw new RetentionPurgeRejectedException("Retention purge run is already terminal",
                        RetentionPurgeRejectedException.Reason.ALREADY_TERMINAL);
            }
            if (locked.status() == RunStatus.FAILED
                    && !STEP_CLIENT_IP.equals(locked.counts() == null ? null : locked.counts().get(KEY_FAILED_STEP))) {
                throw new RetentionPurgeRejectedException("Retention purge run failed on a non-resumable step",
                        RetentionPurgeRejectedException.Reason.ALREADY_TERMINAL);
            }
            // SPEC section 7.2: numeric keys are OVERWRITTEN by the real counts;
            // the confirmed dry snapshot survives under confirmed_snapshot.
            Map<String, Object> progress = zeroCounts();
            try {
                executeBatches(now, run.companyId(), progress);
            } catch (RuntimeException failure) {
                throw executionFailure(runId, actorUserId, currentStep(progress), failure, progress);
            }
            if (!global) {
                try {
                    recordInOwnTx(AuditAction.RETENTION_PURGE_CONFIRMED, runId, run.companyId(), false,
                            run.confirmationHash(), progress);
                } catch (RuntimeException failure) {
                    throw executionFailure(runId, actorUserId, STEP_AUDIT_EVENT, failure, progress);
                }
            }
            progress.put(KEY_CONFIRMED_SNAPSHOT, confirmedSnapshotOf(currentDry));
            runPort.completeRun(runId, actorUserId, progress);
            return findView(runId);
        } finally {
            releaseLock(lockConnection);
        }
    }

    private void rejectHashMismatch(RetentionRunView run, boolean global) {
        runPort.rejectRun(run.runId(), REASON_HASH_MISMATCH);
        if (!global) {
            recordRefusalQuietly(AuditAction.RETENTION_PURGE_REJECTED, run.runId(), run.companyId(),
                    REASON_HASH_MISMATCH, run.counts());
        }
        throw new RetentionPurgeRejectedException("Confirmation hash mismatch",
                RetentionPurgeRejectedException.Reason.HASH_MISMATCH);
    }

    // ------------------------------------------------------------------
    // scheduler path
    // ------------------------------------------------------------------

    @Override
    public void runScheduledOnce() {
        if (!enabled) {
            return;
        }
        Connection lockConnection = null;
        UUID runId = null;
        try {
            lockConnection = tryAcquireLock();
            if (lockConnection == null) {
                log.info("retention purge skipped: advisory lock held by another run");
                return;
            }
            // Run row FIRST, committed (its own tx), before any batch —
            // started_at < first DELETE and a window rollback cannot erase it.
            // SPEC section 5.2/D-A: completeRun/failRun flip dry_run=false in
            // the closing tx for every closed run, so a scheduled DRY run ends
            // dry_run=false meaning "executed (as dry)"; counts carry the truth.
            // Flagged in the RT-007 report.
            runId = runPort.createRun(RunKind.PURGE, null, dryRun, null, null, zeroCounts());
            Map<String, Object> progress = zeroCounts();
            try {
                if (dryRun) {
                    progress.putAll(dryCounts(now(), null));
                    progress.put(KEY_DANGLING_PENDING, documentPurgePort.countDanglingBlobs(null));
                } else {
                    executeBatches(now(), null, progress);
                }
            } catch (RuntimeException failure) {
                safeFail(runId, null, currentStep(progress), failure, progress);
                log.error("retention purge scheduled run failed runId={}", runId, failure);
                return;
            }
            runPort.completeRun(runId, null, progress);
            log.info("retention purge scheduled run completed runId={} dryRun={}", runId, dryRun);
        } catch (RuntimeException failure) {
            log.error("retention purge scheduled run failed", failure);
            if (runId != null) {
                safeFail(runId, null, STEP_DRY_RUN, failure, zeroCounts());
            }
        } catch (SQLException failure) {
            log.error("retention purge scheduled run failed to acquire lock", failure);
        } finally {
            if (lockConnection != null) {
                releaseLock(lockConnection);
            }
        }
    }

    // ------------------------------------------------------------------
    // batch execution (frozen order)
    // ------------------------------------------------------------------

    /**
     * Frozen order (SPEC section 7.2): documents (binaries inside the port)
     * -&gt; ACL -&gt; audit window, each family looped until a zero batch.
     * {@code dangling_pending} is stamped after the documents family (SPEC
     * section 5.4 operational definition); a drained audience forces it to 0.
     */
    private void executeBatches(OffsetDateTime now, UUID companyId, Map<String, Object> progress) {
        progress.put(KEY_FAILED_STEP, STEP_DOCUMENTS);
        try {
            DocumentPurgeResult documents;
            do {
                documents = documentPurgePort.purgeDeletedBatch(now, companyId, batchSize);
                addTo(progress, KEY_DOCUMENTS_DELETED, documents.documentsDeleted());
                addTo(progress, KEY_DOCUMENT_VERSIONS_DELETED, documents.versionsDeleted());
                addTo(progress, KEY_DOCUMENT_LOCKS_DELETED, documents.locksDeleted());
                addTo(progress, KEY_CONTENTS_DELETED, documents.contentsDeleted());
                addTo(progress, KEY_BINARIES_DELETED, documents.binariesDeleted());
                addTo(progress, KEY_BATCHES_COMPLETED, 1L);
            } while (documents.documentsDeleted() > 0);
        } catch (RuntimeException failure) {
            // SPEC section 5.4 (B4): a run FAILED at the documents step records
            // dangling_pending > 0 when a binary was deleted while its batch tx
            // rolled back. The post-family stamp below never runs on this path,
            // so measure the dangling set here (best-effort: a probe failure
            // must never mask the step failure being closed).
            try {
                progress.put(KEY_DANGLING_PENDING, documentPurgePort.countDanglingBlobs(companyId));
            } catch (RuntimeException probeFailure) {
                log.warn("retention purge dangling probe failed during failure close", probeFailure);
            }
            throw failure;
        }
        progress.remove(KEY_FAILED_STEP);
        progress.put(KEY_DANGLING_PENDING, documentPurgePort.countDanglingBlobs(companyId));

        progress.put(KEY_FAILED_STEP, STEP_ACL);
        AclAuditPurgeResult acl;
        do {
            acl = aclAuditPurgePort.purgeExpiredBatch(now, companyId, batchSize);
            addTo(progress, KEY_ACL_EVENTS_DELETED, acl.eventsDeleted());
            addTo(progress, KEY_ACL_OPERATIONS_DELETED, acl.operationsDeleted());
            addTo(progress, KEY_BATCHES_COMPLETED, 1L);
            // F13: keep looping while EITHER family still drains — operations
            // can outlive the event batches that orphaned them.
        } while (acl.eventsDeleted() > 0 || acl.operationsDeleted() > 0);
        progress.remove(KEY_FAILED_STEP);

        progress.put(KEY_FAILED_STEP, STEP_AUDIT_EVENT);
        long deleted;
        do {
            deleted = batchExecutor.purgeAuditBatchWindow(batchSize, companyId);
            addTo(progress, KEY_AUDIT_EVENTS_DELETED, deleted);
            addTo(progress, KEY_BATCHES_COMPLETED, 1L);
        } while (deleted > 0);
        progress.remove(KEY_FAILED_STEP);

        Object dangling = progress.get(KEY_DANGLING_PENDING);
        if (dangling instanceof Number number && number.longValue() != 0L) {
            progress.put(KEY_DANGLING_PENDING, documentPurgePort.countDanglingBlobs(companyId));
        }
    }

    private static String currentStep(Map<String, Object> progress) {
        Object step = progress.get(KEY_FAILED_STEP);
        return step instanceof String value ? value : STEP_DRY_RUN;
    }

    // ------------------------------------------------------------------
    // counts + canonical hash (SPEC section 5.4 / TASKS RT-007 freeze)
    // ------------------------------------------------------------------

    /** All §5.4 numeric keys at zero, {@code run_kind=PURGE} stamped. */
    static Map<String, Object> zeroCounts() {
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put(KEY_RUN_KIND, RunKind.PURGE.name());
        counts.put(KEY_BINARIES_DELETED, 0L);
        counts.put(KEY_DOCUMENTS_DELETED, 0L);
        counts.put(KEY_DOCUMENT_VERSIONS_DELETED, 0L);
        counts.put(KEY_DOCUMENT_LOCKS_DELETED, 0L);
        counts.put(KEY_CONTENTS_DELETED, 0L);
        counts.put(KEY_ACL_EVENTS_DELETED, 0L);
        counts.put(KEY_ACL_OPERATIONS_DELETED, 0L);
        counts.put(KEY_AUDIT_EVENTS_DELETED, 0L);
        counts.put(KEY_DANGLING_PENDING, 0L);
        counts.put(KEY_BATCHES_COMPLETED, 0L);
        counts.put(KEY_CLIENT_IP_ERASED, 0L);
        return counts;
    }

    /** Stored counts with numeric keys reset — the failure-progress base. */
    private Map<String, Object> baseCounts(RetentionRunView run) {
        Map<String, Object> counts = zeroCounts();
        // F8: only a stored OBJECT snapshot is carried forward — a legacy
        // false/absent value is never re-stamped onto the failure progress
        // (failRun merges this map, so a false here would revive the bug).
        Object stored = run.counts() == null ? null : run.counts().get(KEY_CONFIRMED_SNAPSHOT);
        if (stored instanceof Map<?, ?>) {
            counts.put(KEY_CONFIRMED_SNAPSHOT, confirmedSnapshotOf(run.counts()));
        }
        return counts;
    }

    /** Nested snapshot object (SPEC section 5.4): the confirmed dry counts, verbatim. */
    private static Map<String, Object> confirmedSnapshotOf(Map<String, Object> dryCounts) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        if (dryCounts != null) {
            snapshot.putAll(dryCounts);
        }
        snapshot.put(KEY_RUN_KIND, RunKind.PURGE.name());
        return snapshot;
    }

    /**
     * Dry mirror counts (SPEC section 7.2: same selection as the real path,
     * zero DELETE). {@code countPurgable} counts eligible <i>documents</i> —
     * versions/locks/contents/binaries have no mirror — so only
     * {@code documents_deleted} is stamped from it; the remaining document
     * keys stay 0 in the snapshot and the canonical hash binds the auditable
     * selection. Flagged in the RT-007 report.
     */
    private Map<String, Object> dryCounts(OffsetDateTime now, UUID companyId) {
        Map<String, Object> counts = zeroCounts();
        counts.put(KEY_DOCUMENTS_DELETED, documentPurgePort.countPurgable(now, companyId));
        counts.put(KEY_ACL_EVENTS_DELETED, aclAuditPurgePort.countExpirable(now, companyId));
        counts.put(KEY_AUDIT_EVENTS_DELETED, auditEventPurgeRepository.countEligibleAuditEvents(now, companyId));
        return counts;
    }

    private static void addTo(Map<String, Object> counts, String key, long delta) {
        if (delta == 0L) {
            counts.putIfAbsent(key, 0L);
            return;
        }
        counts.merge(key, delta, (a, b) -> ((Number) a).longValue() + ((Number) b).longValue());
    }

    /**
     * Canonical confirmation form (TASKS RT-007 freeze, digit-exact):
     * {@code company=<uuid-or-GLOBAL>;binaries_deleted=N;documents_deleted=N;
     * document_versions_deleted=N;document" + "_locks_deleted"=N;contents_deleted=N;
     * acl_audit_events_deleted=N;acl_audit_operations_deleted=N;
     * audit_events_deleted=N} — SHA-256, lowercase hex, 64 chars.
     */
    static String canonical(UUID companyId, Map<String, Object> counts) {
        return "company=" + (companyId == null ? "GLOBAL" : companyId)
                + ";" + KEY_BINARIES_DELETED + "=" + longValue(counts, KEY_BINARIES_DELETED)
                + ";" + KEY_DOCUMENTS_DELETED + "=" + longValue(counts, KEY_DOCUMENTS_DELETED)
                + ";" + KEY_DOCUMENT_VERSIONS_DELETED + "=" + longValue(counts, KEY_DOCUMENT_VERSIONS_DELETED)
                + ";" + KEY_DOCUMENT_LOCKS_DELETED + "=" + longValue(counts, KEY_DOCUMENT_LOCKS_DELETED)
                + ";" + KEY_CONTENTS_DELETED + "=" + longValue(counts, KEY_CONTENTS_DELETED)
                + ";" + KEY_ACL_EVENTS_DELETED + "=" + longValue(counts, KEY_ACL_EVENTS_DELETED)
                + ";" + KEY_ACL_OPERATIONS_DELETED + "=" + longValue(counts, KEY_ACL_OPERATIONS_DELETED)
                + ";" + KEY_AUDIT_EVENTS_DELETED + "=" + longValue(counts, KEY_AUDIT_EVENTS_DELETED);
    }

    static String confirmationHash(UUID companyId, Map<String, Object> counts) {
        return sha256(canonical(companyId, counts));
    }

    private static long longValue(Map<String, Object> counts, String key) {
        Object value = counts == null ? null : counts.get(key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        return value == null ? 0L : Long.parseLong(value.toString());
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte item : digest) {
                hex.append(String.format("%02x", item));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    // ------------------------------------------------------------------
    // advisory lock on a dedicated connection (SPEC section 5.2)
    // ------------------------------------------------------------------

    /** @return the locked dedicated connection, or {@code null} when held elsewhere. */
    private Connection tryAcquireLock() throws SQLException {
        Connection connection = dataSource.getConnection();
        boolean locked;
        try (PreparedStatement statement = connection.prepareStatement(LOCK_SQL)) {
            try (ResultSet result = statement.executeQuery()) {
                locked = result.next() && result.getBoolean(1);
            }
        } catch (SQLException failure) {
            closeQuietly(connection);
            throw failure;
        }
        if (!locked) {
            closeQuietly(connection);
            return null;
        }
        return connection;
    }

    private void releaseLock(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement(UNLOCK_SQL)) {
            try (ResultSet ignored = statement.executeQuery()) {
                // unlock acknowledged; the close below releases it regardless
            }
        } catch (SQLException failure) {
            log.warn("retention purge advisory unlock failed; closing connection", failure);
        } finally {
            closeQuietly(connection);
        }
    }

    private static void closeQuietly(Connection connection) {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // closing a dead dedicated connection: the session lock dies with it
        }
    }

    // ------------------------------------------------------------------
    // recorder (outside the window, own tx, tenant-scoped only)
    // ------------------------------------------------------------------

    private void recordInOwnTx(AuditAction action, UUID runId, UUID companyId,
                               boolean rejected, String hashOrReason, Map<String, Object> counts) {
        transactions.executeWithoutResult(status -> {
            String details = "{\"runId\":" + (runId == null ? "null" : "\"" + runId + "\"")
                    + ",\"companyId\":\"" + companyId + "\""
                    + ",\"hash\":" + jsonStringOrNull(hashOrReason)
                    + ",\"documents\":" + longValue(counts, KEY_DOCUMENTS_DELETED)
                    + ",\"auditEvents\":" + longValue(counts, KEY_AUDIT_EVENTS_DELETED) + "}";
            String key = action.name().toLowerCase() + ":" + (runId == null ? "request" : runId)
                    + ":" + UUID.randomUUID();
            auditRecorder.record(new AuditEventDraft(
                    action, AUDIT_RESOURCE_TYPE, runId,
                    rejected ? AuditOutcome.REJECTED : AuditOutcome.SUCCESS,
                    UUID.randomUUID(), key, key, details, companyId));
        });
    }

    /**
     * Post-reject trail: the run is ALREADY rejected (durable), so a recorder
     * failure must never mask the typed refusal — log and continue.
     */
    private void recordRefusalQuietly(AuditAction action, UUID runId, UUID companyId,
                                      String hashOrReason, Map<String, Object> counts) {
        try {
            recordInOwnTx(action, runId, companyId, true, hashOrReason, counts);
        } catch (RuntimeException failure) {
            log.error("retention purge refusal trail failed runId={} action={}", runId, action, failure);
        }
    }

    private static String jsonStringOrNull(String value) {
        return value == null ? "null" : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    // ------------------------------------------------------------------
    // failure closing
    // ------------------------------------------------------------------

    private RetentionPurgeExecutionException executionFailure(UUID runId, UUID approvedBy, String step,
                                                              Throwable failure,
                                                              Map<String, Object> progress) {
        String reason = sanitizeReason(failure);
        safeFail(runId, approvedBy, step, reason, progress);
        log.error("retention purge run failed runId={} step={} reason={}", runId, step, reason);
        return new RetentionPurgeExecutionException("Retention purge execution failed", failure);
    }

    private void safeFail(UUID runId, UUID approvedBy, String step, String reason,
                          Map<String, Object> progress) {
        try {
            runPort.failRun(runId, approvedBy, step, reason, progress);
        } catch (RuntimeException failFailure) {
            log.error("retention purge failRun failed runId={} step={}", runId, step, failFailure);
        }
    }

    /** Safe overload for raw throwables (scheduler/DryRun paths). */
    private void safeFail(UUID runId, UUID approvedBy, String step, Throwable failure,
                          Map<String, Object> progress) {
        safeFail(runId, approvedBy, step, sanitizeReason(failure), progress);
    }

    /**
     * F14: {@code failure_reason} persists the exception SIMPLE CLASS NAME
     * only (truncated at 200 like before) — the message can carry SQL
     * fragments, ids or paths and must never reach the run row / response.
     */
    private static String sanitizeReason(Throwable failure) {
        if (failure == null) {
            return "unknown";
        }
        String simpleName = failure.getClass().getSimpleName();
        return simpleName.length() > 200 ? simpleName.substring(0, 200) : simpleName;
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private RetentionPurgeRunView findView(UUID runId) {
        RetentionRunView view = runPort.findRun(runId).orElseThrow(
                () -> new IllegalStateException("retention purge run vanished: " + runId));
        return new RetentionPurgeRunView(view.runId(), view.runKind(), view.status(), view.dryRun(),
                view.companyId(), view.confirmationHash(), view.counts(), view.requestedBy(),
                view.approvedBy(), view.startedAt(), view.finishedAt());
    }

    private UUID requireActor() {
        UUID actorUserId = CompanyContext.getCurrentUserId();
        if (actorUserId == null) {
            throw new DomainException("Retention purge actor is required (no authenticated user in context)");
        }
        return actorUserId;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
