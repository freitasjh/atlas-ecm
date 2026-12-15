package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.impl.entity.AuditEventEntity;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Read projection of one {@code audit_event} row (ADR-002 section 3.6 item
 * fields). Lives in {@code audit/impl} so the web layer consumes one type.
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

    static AuditEventView from(AuditEventEntity entity) {
        return new AuditEventView(
                entity.getEventId(),
                entity.getActorUserId(),
                entity.getActorCompanyUserId(),
                entity.getAction(),
                entity.getResourceType(),
                entity.getResourceId(),
                entity.getOutcome(),
                entity.getOccurredAt(),
                entity.getCorrelationId(),
                entity.getClientIp() == null ? null : entity.getClientIp().getHostAddress(),
                entity.getDetails());
    }
}
