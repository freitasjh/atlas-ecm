package br.com.fusionlf.ecm.accesscontrol.api.domain;

import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Rich domain mirror of a {@code node_grant} row (ADR-012). Exactly one subject
 * must be set: {@code subjectUserId}, {@code subjectGroupId} or
 * {@code subjectEveryone} (RN-13 / C22).
 */
public class NodeGrant extends BaseDomain {

    private UUID companyId;
    private ResourceType resourceType;
    private UUID resourceId;
    private UUID subjectUserId;
    private UUID subjectGroupId;
    private boolean subjectEveryone;
    private PermissionLevel level;
    private UUID grantedBy;
    private GrantOrigin grantOrigin;
    private LocalDateTime updatedAt;

    public NodeGrant() {
    }

    public static NodeGrant of(UUID companyId, ResourceType resourceType, UUID resourceId,
                               UUID subjectUserId, UUID subjectGroupId, boolean subjectEveryone,
                               PermissionLevel level, UUID grantedBy) {
        int subjects = (subjectUserId != null ? 1 : 0)
                + (subjectGroupId != null ? 1 : 0)
                + (subjectEveryone ? 1 : 0);
        if (subjects != 1) {
            throw new br.com.fusionlf.ecm.commons.api.exceptions.DomainException(
                    "Exactly one subject (user, group or everyone) is required");
        }
        NodeGrant grant = new NodeGrant();
        grant.companyId = companyId;
        grant.resourceType = resourceType;
        grant.resourceId = resourceId;
        grant.subjectUserId = subjectUserId;
        grant.subjectGroupId = subjectGroupId;
        grant.subjectEveryone = subjectEveryone;
        grant.level = level;
        grant.grantedBy = grantedBy;
        return grant;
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

    public PermissionLevel getLevel() {
        return level;
    }

    public void setLevel(PermissionLevel level) {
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

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
