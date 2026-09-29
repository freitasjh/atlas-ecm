package br.com.fusionlf.ecm.accesscontrol.impl.entity;

import br.com.fusionlf.atlas.ecm.impl.entity.BaseEntity;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.io.Serial;
import java.util.UUID;

/**
 * JPA entity for the {@code node_grant} table (ADR-012, migration
 * {@code V20260912001}). Column names mirror the DDL exactly; the
 * {@code SchemaAlignmentTest} gate pins this contract.
 */
@Entity
@Table(name = "node_grant")
public class NodeGrantEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", nullable = false, length = 16)
    private ResourceType resourceType;

    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @Column(name = "subject_user_id")
    private UUID subjectUserId;

    @Column(name = "subject_group_id")
    private UUID subjectGroupId;

    @Column(name = "subject_everyone", nullable = false)
    private boolean subjectEveryone;

    @Column(name = "level", nullable = false)
    private int level;

    @Column(name = "granted_by")
    private UUID grantedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "grant_origin", length = 32)
    private GrantOrigin grantOrigin;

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

    public UUID getSubjectUserId() {
        return subjectUserId;
    }

    public void setSubjectUserId(UUID subjectUserId) {
        this.subjectUserId = subjectUserId;
    }

    public UUID getSubjectGroupId() {
        return subjectGroupId;
    }

    public void setSubjectGroupId(UUID subjectGroupId) {
        this.subjectGroupId = subjectGroupId;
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

    public UUID getGrantedBy() {
        return grantedBy;
    }

    public void setGrantedBy(UUID grantedBy) {
        this.grantedBy = grantedBy;
    }

    public GrantOrigin getGrantOrigin() {
        return grantOrigin;
    }

    public void setGrantOrigin(GrantOrigin grantOrigin) {
        this.grantOrigin = grantOrigin;
    }
}
