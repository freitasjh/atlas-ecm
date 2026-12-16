package br.com.fusionlf.ecm.audit.impl.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * JPA mirror of the frozen {@code legal_hold} DDL (C-11/ADR-001 §3.1,
 * migration {@code V20261218001}). Standalone like {@code AuditEventEntity}:
 * it does not extend {@code BaseEntity} because the PK is named {@code hold_id},
 * and {@code @Id} carries no {@code @GeneratedValue} because the service
 * generates the UUID (SPEC §5.5).
 */
@Entity
@Table(name = "legal_hold")
public class LegalHoldEntity {

    @Id
    @Column(name = "hold_id", nullable = false)
    private UUID holdId;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "resource_type", length = 64)
    private String resourceType;

    @Column(name = "resource_id")
    private UUID resourceId;

    @Column(name = "document_type_id")
    private UUID documentTypeId;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "placed_by", nullable = false)
    private UUID placedBy;

    @Column(name = "placed_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
    private OffsetDateTime placedAt;

    @Column(name = "expires_at", columnDefinition = "TIMESTAMPTZ")
    private OffsetDateTime expiresAt;

    @Column(name = "released_at", columnDefinition = "TIMESTAMPTZ")
    private OffsetDateTime releasedAt;

    @Column(name = "released_by")
    private UUID releasedBy;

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
