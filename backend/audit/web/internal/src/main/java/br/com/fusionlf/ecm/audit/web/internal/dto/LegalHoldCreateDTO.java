package br.com.fusionlf.ecm.audit.web.internal.dto;

import br.com.fusionlf.ecm.audit.api.service.LegalHoldPlaceCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Body of {@code POST /internal/audit/legal-holds} (ADR-001, SPEC section 8.1
 * frozen shape). {@code companyId} is an explicit target honored only for a
 * PLATFORM_ADMIN actor (a foreign value by a non-platform actor answers the
 * anti-oracle 404 in the service); {@code null} targets the ambient
 * {@code CompanyContext} tenant. The three targets all null are a tenant-wide
 * hold (PLATFORM_ADMIN only, SPEC section 3) — that authorization lives in
 * the service, never here. {@code reason} blank is rejected by bean
 * validation (400) and again by the service domain rule; {@code expiresAt}
 * in the past is the service's typed 422.
 */
public class LegalHoldCreateDTO {

    private UUID companyId;

    @Size(max = 64, message = "resourceType max 64")
    @Pattern(regexp = "^[A-Z][A-Z0-9_]{0,63}$", message = "resourceType must be uppercase code")
    private String resourceType;

    private UUID resourceId;

    private UUID documentTypeId;

    @NotBlank(message = "reason is required")
    @Size(max = 1000, message = "reason max 1000")
    private String reason;

    private OffsetDateTime expiresAt;

    public LegalHoldCreateDTO() {
    }

    public LegalHoldCreateDTO(UUID companyId, String resourceType, UUID resourceId,
                              UUID documentTypeId, String reason, OffsetDateTime expiresAt) {
        this.companyId = companyId;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.documentTypeId = documentTypeId;
        this.reason = reason;
        this.expiresAt = expiresAt;
    }

    public LegalHoldPlaceCommand toCommand() {
        return new LegalHoldPlaceCommand(companyId, resourceType, resourceId, documentTypeId, reason, expiresAt);
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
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

    public UUID getDocumentTypeId() {
        return documentTypeId;
    }

    public void setDocumentTypeId(UUID documentTypeId) {
        this.documentTypeId = documentTypeId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(OffsetDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }
}
