package br.com.fusionlf.ecm.identity.impl.mapper;

import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;

public final class UserDomainMapper {

    private UserDomainMapper() {
    }

    public static UserDomainMapper of() {
        return new UserDomainMapper();
    }

    public User toDomain(UserEntity entity) {
        if (entity == null) {
            return null;
        }
        User domain = new User();
        domain.setId(entity.getId());
        if (entity.getEmail() != null) {
            domain.setEmail(Email.of(entity.getEmail()));
        }
        domain.setName(entity.getName());
        domain.setUsername(entity.getUsername());
        domain.setPasswordHash(entity.getPasswordHash());
        domain.setGlobalStatus(entity.getGlobalStatus());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public UserEntity toEntity(User domain) {
        if (domain == null) {
            return null;
        }
        UserEntity entity = new UserEntity();
        entity.setId(domain.getId());
        if (domain.getEmail() != null) {
            entity.setEmail(domain.getEmail().value());
        }
        entity.setName(domain.getName());
        entity.setUsername(domain.getUsername());
        entity.setPasswordHash(domain.getPasswordHash());
        entity.setGlobalStatus(domain.getGlobalStatus());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public void updateEntity(User domain, UserEntity entity) {
        if (domain == null || entity == null) {
            return;
        }
        if (domain.getEmail() != null) {
            entity.setEmail(domain.getEmail().value());
        }
        entity.setName(domain.getName());
        entity.setUsername(domain.getUsername());
        if (domain.getPasswordHash() != null) {
            entity.setPasswordHash(domain.getPasswordHash());
        }
        entity.setGlobalStatus(domain.getGlobalStatus());
    }
}
