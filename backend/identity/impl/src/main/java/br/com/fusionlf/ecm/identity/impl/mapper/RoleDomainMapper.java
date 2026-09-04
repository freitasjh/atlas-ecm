package br.com.fusionlf.ecm.identity.impl.mapper;

import br.com.fusionlf.ecm.identity.api.domain.Role;
import br.com.fusionlf.ecm.identity.impl.entity.RoleEntity;

public final class RoleDomainMapper {

    private RoleDomainMapper() {
    }

    public static RoleDomainMapper of() {
        return new RoleDomainMapper();
    }

    public Role toDomain(RoleEntity entity) {
        if (entity == null) {
            return null;
        }
        Role domain = new Role();
        domain.setId(entity.getId());
        domain.setCode(entity.getCode());
        domain.setType(entity.getType());
        domain.setDescription(entity.getDescription());
        domain.setCreatedAt(entity.getCreatedAt());
        return domain;
    }

    public RoleEntity toEntity(Role domain) {
        if (domain == null) {
            return null;
        }
        RoleEntity entity = new RoleEntity();
        entity.setId(domain.getId());
        entity.setCode(domain.getCode());
        entity.setType(domain.getType());
        entity.setDescription(domain.getDescription());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }
}
