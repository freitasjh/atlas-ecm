package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import br.com.fusionlf.ecm.audit.api.exception.RetentionRunClaimException;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunPort;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunView;
import br.com.fusionlf.ecm.audit.impl.entity.RetentionPurgeRunEntity;
import br.com.fusionlf.ecm.audit.impl.repository.RetentionPurgeRunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * {@link RetentionRunPort} impl (RT-012): the only write path to
 * {@code retention_purge_run}. Every mutator runs in its own committed
 * {@code REQUIRES_NEW} transaction (SPEC §5.2) so a purge-window rollback can
 * never erase the run row itself; callers reach these methods through the
 * Spring proxy, never by self-invocation. The port emits nothing into
 * {@code audit_event} (SPEC §5.5/D-E).
 *
 * <p>{counts} handling follows SPEC §5.4/D-A and SPEC-002 §6.4: {createRun}
 * stamps {@code run_kind} from the {@link RunKind} parameter (overwriting any
 * stale value) on a <b>copy</b> of the caller's map; {completeRun} replaces
 * {counts} wholesale with the final map (the caller preserves
 * {@code confirmed_snapshot} in it); {failRun} merges the progress map into
 * the stored {counts}, then stamps {@code failed_step}/
 * {@code failure_reason}, and never rewrites {@code run_kind};
 * {rejectRun} merges only {@code rejection_reason} into the stored {counts}
 * and keeps {@code dry_run=true}. {completeRun}/{@code failRun} flip
 * {@code dry_run=false} in the same closing tx.
 *
 * <p>{findRun} derives {@code runKind} from {@code counts.run_kind}; a missing
 * or unknown literal is an integrity error ({@link IllegalStateException}) —
 * SPEC §5.4: "run_kind ausente em run nao-legado e erro de integridade". No
 * silent default kind is ever manufactured.
 */
@Service
public class RetentionRunPortImpl implements RetentionRunPort {

    private static final Logger log = LoggerFactory.getLogger(RetentionRunPortImpl.class);

    static final String KEY_RUN_KIND = "run_kind";
    static final String KEY_FAILED_STEP = "failed_step";
    static final String KEY_FAILURE_REASON = "failure_reason";
    static final String KEY_REJECTION_REASON = "rejection_reason";

    private final RetentionPurgeRunRepository repository;
    private final Clock clock;

    @Autowired
    public RetentionRunPortImpl(RetentionPurgeRunRepository repository) {
        this(repository, Clock.systemUTC());
    }

    /** Test seam: started/finished stamps live in the injected clock. */
    RetentionRunPortImpl(RetentionPurgeRunRepository repository, Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public UUID createRun(RunKind runKind, UUID companyId, boolean dryRun,
                          UUID requestedBy, String confirmationHash, Map<String, Object> counts) {
        Objects.requireNonNull(runKind, "runKind must not be null");
        Objects.requireNonNull(counts, "counts must not be null");
        Map<String, Object> stamped = new LinkedHashMap<>(counts);
        stamped.put(KEY_RUN_KIND, runKind.name());

        RetentionPurgeRunEntity entity = new RetentionPurgeRunEntity();
        entity.setRunId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setDryRun(dryRun);
        entity.setStatus(RunStatus.RUNNING);
        entity.setRequestedBy(requestedBy);
        entity.setConfirmationHash(confirmationHash);
        entity.setCounts(stamped);
        entity.setStartedAt(now());
        repository.save(entity);
        log.info("retention run created runId={} kind={} dryRun={}",
                entity.getRunId(), runKind, dryRun);
        return entity.getRunId();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void completeRun(UUID runId, UUID approvedBy, Map<String, Object> counts) {
        Objects.requireNonNull(counts, "counts must not be null");
        requireRun(runId); // missing-run fails loudly as before (IllegalArgumentException)
        claim(runId, RunStatus.COMPLETED, java.util.List.of(RunStatus.RUNNING, RunStatus.FAILED));
        RetentionPurgeRunEntity entity = requireRun(runId); // fresh after the claim's context clear
        Map<String, Object> finalCounts = new LinkedHashMap<>(counts);
        finalCounts.put(KEY_RUN_KIND, kindOf(entity).name());
        entity.setStatus(RunStatus.COMPLETED);
        entity.setApprovedBy(approvedBy);
        entity.setCounts(finalCounts);
        entity.setDryRun(false);
        entity.setFinishedAt(now());
        log.info("retention run completed runId={}", runId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failRun(UUID runId, UUID approvedBy, String failedStep, String reason,
                        Map<String, Object> counts) {
        Objects.requireNonNull(failedStep, "failedStep must not be null");
        requireRun(runId);
        claim(runId, RunStatus.FAILED, java.util.List.of(RunStatus.RUNNING, RunStatus.FAILED));
        RetentionPurgeRunEntity entity = requireRun(runId);
        Map<String, Object> merged = new HashMap<>(storedCounts(entity));
        if (counts != null) {
            merged.putAll(counts);
        }
        merged.put(KEY_RUN_KIND, kindOf(entity).name());
        merged.put(KEY_FAILED_STEP, failedStep);
        merged.put(KEY_FAILURE_REASON, reason);
        entity.setStatus(RunStatus.FAILED);
        entity.setApprovedBy(approvedBy);
        entity.setCounts(merged);
        entity.setDryRun(false);
        entity.setFinishedAt(now());
        log.warn("retention run failed runId={} failedStep={} reason={}", runId, failedStep, reason);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void rejectRun(UUID runId, String reason) {
        requireRun(runId);
        claim(runId, RunStatus.REJECTED, java.util.List.of(RunStatus.RUNNING));
        RetentionPurgeRunEntity entity = requireRun(runId);
        Map<String, Object> merged = new HashMap<>(storedCounts(entity));
        merged.put(KEY_REJECTION_REASON, reason);
        entity.setStatus(RunStatus.REJECTED);
        entity.setCounts(merged);
        entity.setFinishedAt(now());
        log.info("retention run rejected runId={} reason={}", runId, reason);
    }

    @Override
    public Optional<RetentionRunView> findRun(UUID runId) {
        Objects.requireNonNull(runId, "runId must not be null");
        return repository.findById(runId).map(this::toView);
    }

    private RetentionRunView toView(RetentionPurgeRunEntity entity) {
        return new RetentionRunView(
                entity.getRunId(),
                kindOf(entity),
                entity.getStatus(),
                entity.isDryRun(),
                entity.getCompanyId(),
                entity.getConfirmationHash(),
                entity.getCounts(),
                entity.getRequestedBy(),
                entity.getApprovedBy(),
                entity.getStartedAt(),
                entity.getFinishedAt());
    }

    /** run_kind is derived from counts (SPEC §5.4/D-A): missing/unknown is integrity corruption, never a default. */
    private RunKind kindOf(RetentionPurgeRunEntity entity) {
        Object raw = storedCounts(entity).get(KEY_RUN_KIND);
        if (raw instanceof String literal) {
            try {
                return RunKind.valueOf(literal);
            } catch (IllegalArgumentException unknown) {
                throw integrityError(entity, literal);
            }
        }
        throw integrityError(entity, raw);
    }

    private IllegalStateException integrityError(RetentionPurgeRunEntity entity, Object raw) {
        return new IllegalStateException(
                "retention_purge_run " + entity.getRunId()
                        + " has missing/unknown counts.run_kind=" + raw
                        + " (SPEC §5.4: run_kind ausente e erro de integridade)");
    }

    private Map<String, Object> storedCounts(RetentionPurgeRunEntity entity) {
        Map<String, Object> counts = entity.getCounts();
        return counts == null ? Map.of() : counts;
    }

    private RetentionPurgeRunEntity requireRun(UUID runId) {
        Objects.requireNonNull(runId, "runId must not be null");
        return repository.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "retention run not found: " + runId));
    }

    /** F1(d): CAS guard — 0 rows means a concurrent closer already won; no write. */
    private void claim(UUID runId, RunStatus target, Collection<RunStatus> allowed) {
        if (repository.claimStatus(runId, target, allowed) == 0) {
            log.warn("retention run claim lost runId={} target={}", runId, target);
            throw new RetentionRunClaimException();
        }
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
