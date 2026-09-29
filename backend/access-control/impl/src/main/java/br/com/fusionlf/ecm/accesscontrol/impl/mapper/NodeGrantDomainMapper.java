package br.com.fusionlf.ecm.accesscontrol.impl.mapper;

import br.com.fusionlf.ecm.accesscontrol.api.converter.NodeGrantConverter;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;

/**
 * Manual entity to domain mapper for {@code node_grant}. Private constructor +
 * static {@code of()}; no MapStruct.
 */
public final class NodeGrantDomainMapper {

    private final NodeGrantConverter converter = NodeGrantConverter.of();

    private NodeGrantDomainMapper() {
    }

    public static NodeGrantDomainMapper of() {
        return new NodeGrantDomainMapper();
    }

    public NodeGrant toDomain(NodeGrantEntity entity) {
        if (entity == null) {
            return null;
        }
        return converter.toDomain(entity.getId(), entity.getCompanyId(), entity.getResourceType(),
                entity.getResourceId(), entity.getSubjectUserId(), entity.getSubjectGroupId(),
                entity.isSubjectEveryone(), PermissionLevel.fromValue(entity.getLevel()),
                entity.getGrantedBy(), entity.getGrantOrigin(), entity.getCreatedAt(), entity.getUpdatedAt());
    }

    public NodeGrantEntity toEntity(NodeGrant domain) {
        if (domain == null) {
            return null;
        }
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setId(domain.getId());
        entity.setCompanyId(domain.getCompanyId());
        entity.setResourceType(domain.getResourceType());
        entity.setResourceId(domain.getResourceId());
        entity.setSubjectUserId(domain.getSubjectUserId());
        entity.setSubjectGroupId(domain.getSubjectGroupId());
        entity.setSubjectEveryone(domain.isSubjectEveryone());
        entity.setLevel(domain.getLevel() == null ? 0 : domain.getLevel().value());
        entity.setGrantedBy(domain.getGrantedBy());
        entity.setGrantOrigin(domain.getGrantOrigin());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }
}
