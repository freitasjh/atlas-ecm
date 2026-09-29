package br.com.fusionlf.ecm.accesscontrol.api.converter;

import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Manual converter between a persisted {@code node_grant} row and the rich
 * {@link NodeGrant} domain. Private constructor + static {@code of()} (no
 * MapStruct, per project coding standards).
 *
 * <p>Lives in {@code access-control/api} so both the impl mapper
 * ({@code NodeGrantDomainMapper}) and unit tests share a single mapping.</p>
 */
public final class NodeGrantConverter {

    private static final NodeGrantConverter INSTANCE = new NodeGrantConverter();

    private NodeGrantConverter() {
    }

    /**
     * Returns the stateless shared instance. The converter holds no state, so a
     * single instance is safe to reuse across mappers and threads.
     */
    public static NodeGrantConverter of() {
        return INSTANCE;
    }

    public NodeGrant toDomain(UUID id, UUID companyId, ResourceType resourceType, UUID resourceId,
                              UUID subjectUserId, UUID subjectGroupId, boolean subjectEveryone,
                              PermissionLevel level, UUID grantedBy,
                              LocalDateTime createdAt, LocalDateTime updatedAt) {
        return toDomain(id, companyId, resourceType, resourceId, subjectUserId, subjectGroupId,
                subjectEveryone, level, grantedBy, null, createdAt, updatedAt);
    }

    public NodeGrant toDomain(UUID id, UUID companyId, ResourceType resourceType, UUID resourceId,
                              UUID subjectUserId, UUID subjectGroupId, boolean subjectEveryone,
                              PermissionLevel level, UUID grantedBy, GrantOrigin grantOrigin,
                              LocalDateTime createdAt, LocalDateTime updatedAt) {
        NodeGrant grant = new NodeGrant();
        grant.setId(id);
        grant.setCompanyId(companyId);
        grant.setResourceType(resourceType);
        grant.setResourceId(resourceId);
        grant.setSubjectUserId(subjectUserId);
        grant.setSubjectGroupId(subjectGroupId);
        grant.setSubjectEveryone(subjectEveryone);
        grant.setLevel(level);
        grant.setGrantedBy(grantedBy);
        grant.setGrantOrigin(grantOrigin);
        grant.setCreatedAt(createdAt);
        grant.setUpdatedAt(updatedAt);
        return grant;
    }
}
