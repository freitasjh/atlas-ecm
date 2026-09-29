package br.com.fusionlf.ecm.accesscontrol.impl.entity;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrantSeedManifestState;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "node_grant_seed_manifest")
public class NodeGrantSeedManifestEntity {

    @Id
    @Column(name = "grant_id", nullable = false)
    private UUID grantId;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", nullable = false, length = 16)
    private ResourceType resourceType;

    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @Column(name = "subject_everyone", nullable = false)
    private boolean subjectEveryone;

    @Column(name = "level", nullable = false)
    private int level;

    @Column(name = "source_migration", length = 255)
    private String sourceMigration;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 32)
    private NodeGrantSeedManifestState state;

    @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
    private LocalDateTime createdAt;

    @Column(name = "captured_at", columnDefinition = "TIMESTAMPTZ")
    private LocalDateTime capturedAt;

    @Column(name = "restored_at", columnDefinition = "TIMESTAMPTZ")
    private LocalDateTime restoredAt;

    public UUID getGrantId() {
        return grantId;
    }

    public void setGrantId(UUID grantId) {
        this.grantId = grantId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public ResourceType getResourceType() {
        return resourceType;
    }

    public void setResourceType(ResourceType resourceType) {
        this.resourceType = resourceType;
    }

    public UUID getResourceId() {
        return resourceId;
    }

    public void setResourceId(UUID resourceId) {
        this.resourceId = resourceId;
    }

    public boolean isSubjectEveryone() {
        return subjectEveryone;
    }

    public void setSubjectEveryone(boolean subjectEveryone) {
        this.subjectEveryone = subjectEveryone;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public String getSourceMigration() {
        return sourceMigration;
    }

    public void setSourceMigration(String sourceMigration) {
        this.sourceMigration = sourceMigration;
    }

    public NodeGrantSeedManifestState getState() {
        return state;
    }

    public void setState(NodeGrantSeedManifestState state) {
        this.state = state;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(LocalDateTime capturedAt) {
        this.capturedAt = capturedAt;
    }

    public LocalDateTime getRestoredAt() {
        return restoredAt;
    }

    public void setRestoredAt(LocalDateTime restoredAt) {
        this.restoredAt = restoredAt;
    }
}
