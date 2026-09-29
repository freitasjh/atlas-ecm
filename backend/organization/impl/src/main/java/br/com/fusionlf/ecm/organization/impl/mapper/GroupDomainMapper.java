package br.com.fusionlf.ecm.organization.impl.mapper;

import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;

public final class GroupDomainMapper {

    private GroupDomainMapper() {
    }

    public static GroupDomainMapper of() {
        return new GroupDomainMapper();
    }

    public GroupEntity toEntity(Group domain) {
        if (domain == null) {
            return null;
        }
        GroupEntity entity = new GroupEntity();
        entity.setId(domain.getId());
        entity.setCompanyId(domain.getCompanyId());
        entity.setCode(domain.getCode());
        entity.setName(domain.getName());
        entity.setDescription(domain.getDescription());
        entity.setStatus(domain.getStatus());
        entity.setType(domain.getType());
        entity.setCreatedBy(domain.getCreatedBy());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public Group toDomain(GroupEntity entity) {
        if (entity == null) {
            return null;
        }
        Group domain = new Group();
        domain.setId(entity.getId());
        domain.setCompanyId(entity.getCompanyId());
        domain.setCode(entity.getCode());
        domain.setName(entity.getName());
        domain.setDescription(entity.getDescription());
        domain.setStatus(entity.getStatus());
        domain.setType(entity.getType());
        domain.setCreatedBy(entity.getCreatedBy());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }
}
