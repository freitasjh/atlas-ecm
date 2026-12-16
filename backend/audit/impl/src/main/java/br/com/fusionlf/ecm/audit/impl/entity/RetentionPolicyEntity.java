package br.com.fusionlf.ecm.audit.impl.entity;

import br.com.fusionlf.ecm.audit.api.domain.RetentionScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * JPA mirror of the frozen {@code retention_policy} DDL (C-11/ADR-001 §3.1,
 * migration {@code V20261218001}). Standalone like {@code AuditEventEntity}:
 * it does not extend {@code BaseEntity} because the PK is named {@code policy_id}
 * and the frozen DDL carries its own authorship columns ({@code created_by}/
 * {@code updated_by}), and {@code @Id} carries no {@code @GeneratedValue}
 * because the service generates the UUID (SPEC §5.5).
 */
@Entity
@Table(name = "retention_policy")
public class RetentionPolicyEntity {

    @Id
    @Column(name = "policy_id", nullable = false)
    private UUID policyId;

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "document_type_id")
    private UUID documentTypeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 16)
    private RetentionScope scope;

    @Column(name = "retention_interval", nullable = false, columnDefinition = "INTERVAL")
    private Duration retentionInterval;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
    private OffsetDateTime createdAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
    private OffsetDateTime updatedAt;

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public UUID getDocumentTypeId() {
        return documentTypeId;
    }

    public void setDocumentTypeId(UUID documentTypeId) {
        this.documentTypeId = documentTypeId;
    }

    public RetentionScope getScope() {
        return scope;
    }

    public void setScope(RetentionScope scope) {
        this.scope = scope;
    }

    public Duration getRetentionInterval() {
        return retentionInterval;
    }

    public void setRetentionInterval(Duration retentionInterval) {
        this.retentionInterval = retentionInterval;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(UUID updatedBy) {
        this.updatedBy = updatedBy;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
