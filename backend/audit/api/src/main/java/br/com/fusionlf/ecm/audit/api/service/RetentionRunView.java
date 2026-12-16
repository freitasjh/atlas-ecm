package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Read projection of one {@code retention_purge_run} row (SPEC §5.5): carries
 * the row verbatim plus {@code runKind} derived from {@code counts.run_kind}
 * (there is no kind column — SPEC §5.4/D-A). {@code companyId} is {@code null}
 * for scheduler-global and {@code ERASURE} runs alike; discriminate by
 * {@code runKind}, never by the null alone.
 */
public record RetentionRunView(UUID runId,
                               RunKind runKind,
                               RunStatus status,
                               boolean dryRun,
                               UUID companyId,
                               String confirmationHash,
                               Map<String, Object> counts,
                               UUID requestedBy,
                               UUID approvedBy,
                               OffsetDateTime startedAt,
                               OffsetDateTime finishedAt) {
}
