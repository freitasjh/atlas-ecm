package br.com.fusionlf.ecm.audit.web.internal.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Query filters of {@code GET /internal/audit/events} (COV-010, ADR-002
 * section 3.6). Deliberately has NO company field: the tenant always comes
 * from the {@code CompanyContext}; a client-supplied company parameter is
 * ignored by the binding and never reaches the query.
 */
public class AuditEventFilterDTO {

    @Size(max = 64, message = "resourceType max 64")
    @Pattern(regexp = "^[A-Z][A-Z0-9_]{0,63}$", message = "resourceType must be uppercase code")
    private String resourceType;

    private UUID resourceId;

    private UUID actorCompanyUserId;

    private OffsetDateTime from;

    private OffsetDateTime to;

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

    public UUID getActorCompanyUserId() {
        return actorCompanyUserId;
    }

    public void setActorCompanyUserId(UUID actorCompanyUserId) {
        this.actorCompanyUserId = actorCompanyUserId;
    }

    public OffsetDateTime getFrom() {
        return from;
    }

    public void setFrom(OffsetDateTime from) {
        this.from = from;
    }

    public OffsetDateTime getTo() {
        return to;
    }

    public void setTo(OffsetDateTime to) {
        this.to = to;
    }
}
