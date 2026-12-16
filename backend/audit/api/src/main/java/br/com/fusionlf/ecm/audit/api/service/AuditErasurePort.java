package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.exception.AuditErasureException;

import java.util.List;
import java.util.UUID;

/**
 * The single {@code identity → audit} bridge for LGPD erasure (SPEC-002
 * §6.3, RF-03/CA-03). Deliberately NOT an extension of the tenant-scoped
 * {@link AuditEventQueryService}: counts are global by titular and the only
 * write allowed is {@code client_ip} inside the ADR-001 window. There are no
 * run parameters here — the run lifecycle belongs to {@code RetentionRunPort}
 * in identity (D-C).
 */
public interface AuditErasurePort {

    /** Read-only counts for the data subject (erasure-request). Zero writes. */
    ErasureCounts countForTitular(UUID actorUserId, List<UUID> actorCompanyUserIds);

    /**
     * F1 (TOCTOU): try to take the dedicated-connection ADR-001 session
     * advisory lock BEFORE any erasure window or run mutation. Returns a fresh
     * {@link ErasureLockHandle} owned by the caller, or {@code null} when
     * another purge/erasure holds the lock (the caller answers 409 with zero
     * run mutation). Connection-pool failures fail closed with a 503
     * {@link AuditErasureException}. Never reuse a shared field: each call
     * acquires its own connection.
     */
    ErasureLockHandle tryAcquireLock();

    /**
     * Zeroes client_ip for the titular INSIDE the ADR-001 window via
     * RetentionBatchExecutor.eraseAuditIpWindow (REQUIRES_NEW + session
     * advisory lock held by the caller), calling the guarded erasure function
     * (B1 tripod, B3 separate statements). batchLimit is internal to the port
     * impl. Returns rows actually nulled in THIS execution; on window failure
     * throws {@link AuditErasureException} carrying erasedSoFar.
     */
    long eraseClientIp(UUID actorUserId, List<UUID> actorCompanyUserIds);

    /**
     * Same window as {@link #eraseClientIp(UUID, List)} but the advisory lock
     * is already held by the caller's {@code handle}: NO internal acquisition
     * and NO release here — {@code handle.close()} (try-with-resources) owns
     * the release after all batches and the run transition finished. This is
     * the F1 atomic-confirm path used by identity's service.
     */
    long eraseClientIpLocked(UUID actorUserId, List<UUID> actorCompanyUserIds, ErasureLockHandle handle);
}
