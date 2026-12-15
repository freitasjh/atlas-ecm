package br.com.fusionlf.ecm.audit.web.internal.dto;

import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.impl.service.AuditEventView;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One trail row as the API exposes it (ADR-002 section 3.6 item fields). No
 * {@code companyId} is ever serialized: the caller already knows its tenant
 * and a foreign company must never be observable.
 */
public class AuditEventResponseDTO {

    private UUID eventId;
    private UUID actorUserId;
    private UUID actorCompanyUserId;
    private String action;
    private String resourceType;
    private UUID resourceId;
    private AuditOutcome outcome;
    private OffsetDateTime occurredAt;
    private UUID correlationId;
    private String clientIp;
    private String details;

    public AuditEventResponseDTO() {
    }

    public static AuditEventResponseDTO from(AuditEventView view) {
        AuditEventResponseDTO dto = new AuditEventResponseDTO();
        dto.eventId = view.eventId();
        dto.actorUserId = view.actorUserId();
        dto.actorCompanyUserId = view.actorCompanyUserId();
        dto.action = view.action();
        dto.resourceType = view.resourceType();
        dto.resourceId = view.resourceId();
        dto.outcome = view.outcome();
        dto.occurredAt = view.occurredAt();
        dto.correlationId = view.correlationId();
        dto.clientIp = view.clientIp();
        dto.details = view.details();
        return dto;
    }

    public UUID getEventId() {
        return eventId;
    }

    public void setEventId(UUID eventId) {
        this.eventId = eventId;
    }

    public UUID getActorUserId() {
        return actorUserId;
    }

    public void setActorUserId(UUID actorUserId) {
        this.actorUserId = actorUserId;
    }

    public UUID getActorCompanyUserId() {
        return actorCompanyUserId;
    }

    public void setActorCompanyUserId(UUID actorCompanyUserId) {
        this.actorCompanyUserId = actorCompanyUserId;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getResourceType() {
        return resourceType;
    }

    public void setResourceType(String resourceType) {
        this.resourceType = resourceType;
    }

    public UUID getResourceId() {
        return resourceId;
    }

    public void setResourceId(UUID resourceId) {
        this.resourceId = resourceId;
    }

    public AuditOutcome getOutcome() {
        return outcome;
    }

    public void setOutcome(AuditOutcome outcome) {
        this.outcome = outcome;
    }

    public OffsetDateTime getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(OffsetDateTime occurredAt) {
        this.occurredAt = occurredAt;
    }

    public UUID getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(UUID correlationId) {
        this.correlationId = correlationId;
    }

    public String getClientIp() {
        return clientIp;
    }

    public void setClientIp(String clientIp) {
        this.clientIp = clientIp;
    }

    public String getDetails() {
        return details;
    }

    public void setDetails(String details) {
        this.details = details;
    }
}
