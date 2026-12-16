package br.com.fusionlf.ecm.audit.api.service;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Read projection of one {@code legal_hold} row (C-11/ADR-001, SPEC section
 * 5.5). Mirrors the frozen DDL of {@code V20261218001} field by field so the
 * RT-008 web layer consumes one type without reaching {@code audit/impl}.
 * {@code releasedAt}/{@code releasedBy} are {@code null} while the hold has
 * never been released.
 */
public record LegalHoldView(UUID holdId,
                            UUID companyId,
                            String resourceType,
                            UUID resourceId,
                            UUID documentTypeId,
                            String reason,
                            UUID placedBy,
                            OffsetDateTime placedAt,
                            OffsetDateTime expiresAt,
                            OffsetDateTime releasedAt,
                            UUID releasedBy) {
}
