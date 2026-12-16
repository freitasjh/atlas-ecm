package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.domain.RunKind;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Narrow port over {@code retention_purge_run} (SPEC §5.5/D-B, C-11/ADR-001):
 * the <b>only</b> read/write path to the run row. {@code createRun} commits
 * its {@code RUNNING} row in its own transaction before any purge window
 * opens; {@code completeRun}/{@code failRun} close the run in a new
 * transaction, flipping {@code dry_run=false} in that same closing tx
 * (SPEC §5.4/D-A); {@code rejectRun} preserves the stored {counts} and never
 * flips. The port emits <b>nothing</b> into {@code audit_event} (D-E): the
 * caller decides the {@code AuditRecorder} literals, and global/{@code ERASURE}
 * runs emit none.
 *
 * <p>{@code counts} is the frozen JSONB schema of SPEC §5.4, carried as a raw
 * {@code Map<String,Object>} (numbers may come back {@code Integer}/
 * {@code Long} from JSONB). {@code run_kind} is derived by the port from the
 * {@link RunKind} parameter on create and re-stamped on every transition, so
 * {@code counts.run_kind} always matches the run's kind.
 */
public interface RetentionRunPort {

    UUID createRun(RunKind runKind, UUID companyId, boolean dryRun,
                   UUID requestedBy, String confirmationHash, Map<String, Object> counts);

    void completeRun(UUID runId, UUID approvedBy, Map<String, Object> counts);

    void failRun(UUID runId, UUID approvedBy, String failedStep, String reason, Map<String, Object> counts);

    void rejectRun(UUID runId, String reason);

    Optional<RetentionRunView> findRun(UUID runId);
}
