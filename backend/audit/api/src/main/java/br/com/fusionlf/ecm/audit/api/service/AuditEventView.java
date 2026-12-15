package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Read projection of one {@code audit_event} row (ADR-002 section 3.6 item
 * fields). Lives in {@code audit/api} so the web layer consumes one type
 * without reaching {@code audit/impl} (C-10 batch 7.1).
 */
public record AuditEventView(UUID eventId,
                             UUID actorUserId,
                             UUID actorCompanyUserId,
                             String action,
                             String resourceType,
                             UUID resourceId,
                             AuditOutcome outcome,
                             OffsetDateTime occurredAt,
                             UUID correlationId,
                             String clientIp,
                             String details) {
}
