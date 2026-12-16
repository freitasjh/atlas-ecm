package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import br.com.fusionlf.ecm.audit.api.exception.AuditErasureException;
import br.com.fusionlf.ecm.audit.api.service.AuditErasurePort;
import br.com.fusionlf.ecm.audit.api.service.ErasureCounts;
import br.com.fusionlf.ecm.audit.api.service.ErasureLockHandle;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunPort;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunView;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.ErasureHashMismatchException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureIpPartialException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureRunInProgressException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureRunNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureRunTerminalException;
import br.com.fusionlf.ecm.identity.api.exception.SameAdminException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.ErasurePreview;
import br.com.fusionlf.ecm.identity.api.service.ErasureResult;
import br.com.fusionlf.ecm.identity.api.service.UserErasureService;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Non-transactional LGPD erasure orchestrator (C-11/ADR-002, SPEC §6.2/D-F).
 * It never opens a transaction: the tombstone is committed by
 * {@link UserTombstoneWriter} in its own tx BEFORE the client-IP window, and
 * the run lifecycle is owned by {@link RetentionRunPort}. All audit access is
 * through {@link AuditErasurePort} — no SQL, no recorder calls, no action
 * literals, no original PII in logs.
 */
@Component
public class UserErasureServiceImpl implements UserErasureService {

    private static final Logger log = LoggerFactory.getLogger(UserErasureServiceImpl.class);
    private static final String CLIENT_IP_STEP = "CLIENT_IP";

    private final UserRepository userRepository;
    private final CompanyUserRepository companyUserRepository;
    private final AuditErasurePort auditErasurePort;
    private final RetentionRunPort retentionRunPort;
    private final UserTombstoneWriter userTombstoneWriter;

    public UserErasureServiceImpl(UserRepository userRepository,
                                  CompanyUserRepository companyUserRepository,
                                  AuditErasurePort auditErasurePort,
                                  RetentionRunPort retentionRunPort,
                                  UserTombstoneWriter userTombstoneWriter) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
        this.companyUserRepository = Objects.requireNonNull(companyUserRepository, "companyUserRepository must not be null");
        this.auditErasurePort = Objects.requireNonNull(auditErasurePort, "auditErasurePort must not be null");
        this.retentionRunPort = Objects.requireNonNull(retentionRunPort, "retentionRunPort must not be null");
        this.userTombstoneWriter = Objects.requireNonNull(userTombstoneWriter, "userTombstoneWriter must not be null");
    }

    @Override
    public ErasurePreview requestErasure(UUID userId, UUID requestedBy) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));
        List<UUID> memberships = membershipIds(userId);
        ErasureCounts counts = auditErasurePort.countForTitular(userId, memberships);
        long membershipsCount = memberships.size();
        String hash = UserErasureService.confirmationHash(userId, counts.byActorUserId(),
                counts.byActorCompanyUserId(), counts.clientIpRows(), membershipsCount);

        Map<String, Object> runCounts = new LinkedHashMap<>();
        runCounts.put("run_kind", "ERASURE");
        runCounts.put("subject_user_id", userId);
        runCounts.put("by_actor_user_id", counts.byActorUserId());
        runCounts.put("by_actor_company_user_id", counts.byActorCompanyUserId());
        runCounts.put("ip_rows", counts.clientIpRows());
        runCounts.put("memberships", membershipsCount);
        runCounts.put("client_ip_erased", 0L);
        runCounts.put("confirmed_snapshot", false);

        UUID runId = retentionRunPort.createRun(RunKind.ERASURE, null, true,
                requestedBy, hash, runCounts);
        log.info("erasure request userId={} runId={} byActor={} byMembership={} ipRows={} memberships={}",
                userId, runId, counts.byActorUserId(), counts.byActorCompanyUserId(),
                counts.clientIpRows(), membershipsCount);
        return new ErasurePreview(userId, runId, counts.byActorUserId(), counts.byActorCompanyUserId(),
                counts.clientIpRows(), membershipsCount, hash, user.getGlobalStatus() == UserStatus.ERASED);
    }

    @Override
    public ErasureResult execute(UUID runId, UUID confirmedBy) {
        // Frozen two-arg contract: no submitted hash to compare (direct callers).
        return execute(runId, confirmedBy, null);
    }

    @Override
    public ErasureResult execute(UUID runId, UUID confirmedBy, String submittedHash) {
        // ---- fast-fail reads (no write) BEFORE the lock: fail a stale/bad
        // confirmation without taking the global ADR-001 lock. ----
        RetentionRunView pre = retentionRunPort.findRun(runId)
                .orElseThrow(ErasureRunNotFoundException::new);
        requireErasureKind(pre);
        requireNonTerminal(pre, runId);
        Map<String, Object> preStored = countsOf(pre);
        UUID preSubject = subjectOf(preStored);
        rejectSameAdmin(runId, confirmedBy, pre, preSubject, true);
        List<UUID> preMemberships = membershipIds(preSubject);
        ErasureCounts preCounts = auditErasurePort.countForTitular(preSubject, preMemberships);
        if (!validCounts(preStored, preCounts, preMemberships.size(), pre.confirmationHash(), submittedHash)) {
            rejectHashMismatch(runId, preSubject, true);
        }

        // ---- F1: acquire FIRST relative to every write/batch. Contention is
        // a typed 409 with ZERO run mutation (no failRun/rejectRun here). ----
        ErasureLockHandle handle = auditErasurePort.tryAcquireLock();
        if (handle == null) {
            log.info("erasure confirm contended: another run holds the advisory lock runId={}", runId);
            throw new ErasureRunInProgressException();
        }
        try (ErasureLockHandle held = handle) {
            // ---- authoritative re-read UNDER the lock (ADR-001 F3 precedent):
            // a racing confirmer that completed between the fast-fail read and
            // lock acquisition is caught here — 409, no tombstone, no window. ----
            RetentionRunView run = retentionRunPort.findRun(runId)
                    .orElseThrow(ErasureRunNotFoundException::new);
            requireErasureKind(run);
            requireNonTerminal(run, runId);
            Map<String, Object> stored = countsOf(run);
            UUID subjectUserId = subjectOf(stored);
            rejectSameAdmin(runId, confirmedBy, run, subjectUserId, false);

            List<UUID> memberships = membershipIds(subjectUserId);
            ErasureCounts current = auditErasurePort.countForTitular(subjectUserId, memberships);
            if (!validCounts(stored, current, memberships.size(), run.confirmationHash(), submittedHash)) {
                rejectHashMismatch(runId, subjectUserId, false);
            }

            long alreadyErased = number(stored, "client_ip_erased");
            boolean tombstoneWritten = userTombstoneWriter.tombstone(subjectUserId);
            long erasedThisRun;
            try {
                // The lock is already held by `held`; eraseClientIpLocked does
                // not re-acquire it and does not release it — held.close() does.
                erasedThisRun = auditErasurePort.eraseClientIpLocked(subjectUserId, memberships, held);
            } catch (AuditErasureException failure) {
                long accumulated = alreadyErased + failure.getErasedSoFar();
                Map<String, Object> failCounts = new LinkedHashMap<>(stored);
                failCounts.put("client_ip_erased", accumulated);
                failCounts.put("confirmed_snapshot", true);
                retentionRunPort.failRun(runId, confirmedBy, CLIENT_IP_STEP,
                        "client_ip window failed", failCounts);
                log.info("erasure confirm partial runId={} userId={} erasedSoFar={} accumulated={}",
                        runId, subjectUserId, failure.getErasedSoFar(), accumulated);
                throw new ErasureIpPartialException(failure.getErasedSoFar());
            }

            long accumulated = alreadyErased + erasedThisRun;
            Map<String, Object> finalCounts = new LinkedHashMap<>(stored);
            finalCounts.put("client_ip_erased", accumulated);
            finalCounts.put("confirmed_snapshot", true);
            retentionRunPort.completeRun(runId, confirmedBy, finalCounts);
            log.info("erasure confirm completed runId={} userId={} erasedNow={} alreadyErased={} accumulated={}",
                    runId, subjectUserId, erasedThisRun, !tombstoneWritten, accumulated);
            return new ErasureResult(subjectUserId, runId, erasedThisRun, !tombstoneWritten, "COMPLETED");
        }
    }

    private void requireNonTerminal(RetentionRunView run, UUID runId) {
        if (run.status() == RunStatus.COMPLETED || run.status() == RunStatus.REJECTED) {
            log.info("erasure confirm rejected: terminal runId={} status={}", runId, run.status());
            throw new ErasureRunTerminalException();
        }
    }

    /** A non-ERASURE run is not a valid erasure confirmation: anti-oracle 404, no write. */
    private static void requireErasureKind(RetentionRunView run) {
        if (run.runKind() != RunKind.ERASURE) {
            throw new ErasureRunNotFoundException();
        }
    }

    /** rejectRun only on the pre-lock pass; under the lock the winner already won. */
    private void rejectSameAdmin(UUID runId, UUID confirmedBy, RetentionRunView run,
                                 UUID subjectUserId, boolean reject) {
        if (confirmedBy.equals(run.requestedBy())) {
            if (reject) {
                retentionRunPort.rejectRun(runId, "SAME_ADMIN");
            }
            log.info("erasure confirm rejected: same admin runId={} userId={}", runId, subjectUserId);
            throw new SameAdminException();
        }
    }

    /**
     * D-D arithmetic (frozen) PLUS F2's submitted-hash equality check. A
     * {@code null} submittedHash means "direct service caller, no body hash" —
     * the frozen two-arg contract. Stored-count drift and hash divergence are
     * both HASH_MISMATCH, never a second reason code.
     */
    private static boolean validCounts(Map<String, Object> stored, ErasureCounts current,
                                       int membershipsCount, String storedHash, String submittedHash) {
        long previewByActor = number(stored, "by_actor_user_id");
        long previewByMembership = number(stored, "by_actor_company_user_id");
        long previewIpRows = number(stored, "ip_rows");
        long previewMemberships = number(stored, "memberships");
        long alreadyErased = number(stored, "client_ip_erased");
        UUID subject = subjectOf(stored);

        String recomputedHash = UserErasureService.confirmationHash(subject,
                current.byActorUserId(), current.byActorCompanyUserId(), previewIpRows, membershipsCount);
        return membershipsCount == previewMemberships
                && current.byActorUserId() == previewByActor
                && current.byActorCompanyUserId() == previewByMembership
                && current.clientIpRows() <= previewIpRows
                && (previewIpRows - current.clientIpRows()) == alreadyErased
                && recomputedHash.equals(storedHash)
                && (submittedHash == null || submittedHash.equals(storedHash));
    }

    /** rejectRun only on the pre-lock pass; under the lock never mutate a rival run. */
    private void rejectHashMismatch(UUID runId, UUID subjectUserId, boolean reject) {
        if (reject) {
            retentionRunPort.rejectRun(runId, "HASH_MISMATCH");
        }
        log.info("erasure confirm rejected: hash mismatch runId={} userId={}", runId, subjectUserId);
        throw new ErasureHashMismatchException();
    }

    private static Map<String, Object> countsOf(RetentionRunView run) {
        return run.counts() == null ? Map.of() : run.counts();
    }

    private List<UUID> membershipIds(UUID userId) {
        return companyUserRepository.findByUserId(userId).stream()
                .map(CompanyUserEntity::getId)
                .toList();
    }

    private static UUID subjectOf(Map<String, Object> counts) {
        Object raw = counts.get("subject_user_id");
        if (raw instanceof UUID uuid) {
            return uuid;
        }
        if (raw instanceof String text) {
            return UUID.fromString(text);
        }
        throw new IllegalStateException("Erasure run has no subject_user_id");
    }

    private static long number(Map<String, Object> counts, String key) {
        Object raw = counts.get(key);
        if (raw instanceof Number value) {
            return value.longValue();
        }
        if (raw instanceof String text) {
            return Long.parseLong(text);
        }
        return 0L;
    }
}
