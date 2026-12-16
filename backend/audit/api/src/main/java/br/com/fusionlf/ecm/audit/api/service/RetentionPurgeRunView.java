package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Read projection of one {@code retention_purge_run} row for the manual purge
 * endpoints (C-11/ADR-001, SPEC section 5.5): mirrors the frozen DDL of
 * {@code V20261218001} field by field so the RT-008 web layer consumes one
 * type without reaching {@code audit/impl}. {@code companyId} is {@code null}
 * for global/scheduler runs; {@code runKind} is derived from
 * {@code counts.run_kind} (there is no kind column — SPEC section 5.4/D-A).
 * {@code counts} is the frozen JSONB schema of SPEC section 5.4.
 */
public record RetentionPurgeRunView(UUID runId,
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
