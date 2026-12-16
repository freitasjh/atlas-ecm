package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.exception.RetentionPurgeExecutionException;
import br.com.fusionlf.ecm.audit.api.exception.RetentionPurgeRejectedException;

import java.util.UUID;

/**
 * Audit purge orchestrator (C-11/ADR-001, SPEC section 5.5 frozen signatures):
 * the only place where run row, purge window and the destructive ports meet.
 * Every run-row write delegates to {@link RetentionRunPort}; this service
 * never writes {@code retention_purge_run} directly and carries <b>no ambient
 * transaction</b> (SPEC section 5.2) — each batch and each run-row transition
 * commits in its own transaction so a window rollback can never erase the run
 * row itself.
 *
 * <p>Manual runs are tenant-scoped by {@code CompanyContext}; the scheduler
 * path is global ({@code companyId == null}) and emits <b>no</b>
 * {@code audit_event} literals (SPEC section 5.2/D-E — the run row is the
 * trail). Recorder literals exist only for manual tenant-scoped
 * request/confirm/refusal, always outside the purge window.
 */
public interface RetentionPurgeService {

    /**
     * Records a manual purge request as a committed {@code RUNNING}/dry run
     * carrying the dry mirror counts and the {@code confirmation_hash} over
     * them (SPEC section 5.4 canonical form), plus the
     * {@code RETENTION_PURGE_REQUESTED} trail line in the run-row tx.
     *
     * @return the created run id (the hash travels on the run view at confirm)
     */
    UUID requestManualPurge(RetentionPurgeRequest request);

    /**
     * Confirms a pending manual purge with a second, distinct administrator:
     * revalidates scope/kind/status/hash, takes the dedicated-connection
     * advisory lock, executes the batches in frozen order and closes the run
     * {@code COMPLETED} with the real counts (the confirmed dry snapshot is
     * preserved under {@code confirmed_snapshot}).
     *
     * @throws RetentionPurgeRejectedException typed refusal (hash mismatch /
     *         same admin / terminal / lock busy / cross-tenant / unknown run)
     * @throws RetentionPurgeExecutionException execution failed after the run
     *         was closed {@code FAILED} — the caller maps it to a generic 500
     */
    RetentionPurgeRunView confirmManualPurge(UUID runId, String confirmationHash)
            throws RetentionPurgeRejectedException, RetentionPurgeExecutionException;

    /**
     * One scheduler tick: no-op while {@code atlas.retention.enabled=false};
     * otherwise one global run (dry or real per config) under the advisory
     * lock. Never throws to the scheduler — a failed run is closed
     * {@code FAILED} and logged.
     */
    void runScheduledOnce();
}
