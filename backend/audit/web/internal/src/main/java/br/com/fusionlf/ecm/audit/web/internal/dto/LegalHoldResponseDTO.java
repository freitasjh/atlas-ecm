package br.com.fusionlf.ecm.audit.web.internal.dto;

import br.com.fusionlf.ecm.audit.api.service.LegalHoldView;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One legal hold as the API exposes it (ADR-001, SPEC section 8.1): response
 * of the place endpoint (201) and of the release endpoint (200 — release is a
 * state transition, the row stays). Mirrors the frozen {@code legal_hold} DDL
 * field by field, including the placed/released actor trail.
 */
public class LegalHoldResponseDTO {

    private UUID holdId;
    private UUID companyId;
    private String resourceType;
    private UUID resourceId;
    private UUID documentTypeId;
    private String reason;
    private UUID placedBy;
    private OffsetDateTime placedAt;
    private OffsetDateTime expiresAt;
    private OffsetDateTime releasedAt;
    private UUID releasedBy;

    public LegalHoldResponseDTO() {
    }

    public static LegalHoldResponseDTO from(LegalHoldView view) {
        LegalHoldResponseDTO dto = new LegalHoldResponseDTO();
        dto.holdId = view.holdId();
        dto.companyId = view.companyId();
        dto.resourceType = view.resourceType();
        dto.resourceId = view.resourceId();
        dto.documentTypeId = view.documentTypeId();
        dto.reason = view.reason();
        dto.placedBy = view.placedBy();
        dto.placedAt = view.placedAt();
        dto.expiresAt = view.expiresAt();
        dto.releasedAt = view.releasedAt();
        dto.releasedBy = view.releasedBy();
        return dto;
    }

    public UUID getHoldId() {
        return holdId;
    }

    public void setHoldId(UUID holdId) {
        this.holdId = holdId;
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

    public UUID getPlacedBy() {
        return placedBy;
    }

    public void setPlacedBy(UUID placedBy) {
        this.placedBy = placedBy;
    }

    public OffsetDateTime getPlacedAt() {
        return placedAt;
    }

    public void setPlacedAt(OffsetDateTime placedAt) {
        this.placedAt = placedAt;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(OffsetDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public OffsetDateTime getReleasedAt() {
        return releasedAt;
    }

    public void setReleasedAt(OffsetDateTime releasedAt) {
        this.releasedAt = releasedAt;
    }

    public UUID getReleasedBy() {
        return releasedBy;
    }

    public void setReleasedBy(UUID releasedBy) {
        this.releasedBy = releasedBy;
    }
}
