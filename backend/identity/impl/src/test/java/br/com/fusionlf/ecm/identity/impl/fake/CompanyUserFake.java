package br.com.fusionlf.ecm.identity.impl.fake;

import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;

import java.time.LocalDateTime;
import java.util.UUID;

public final class CompanyUserFake {

    private CompanyUserFake() {
    }

    public static CompanyUser fakeDomain() {
        CompanyUser domain = new CompanyUser();
        domain.setId(UUID.randomUUID());
        domain.setCompanyId(UUID.randomUUID());
        domain.setUserId(UUID.randomUUID());
        domain.setStatus(CompanyUserStatus.ACTIVE);
        domain.setMustChangePassword(false);
        domain.setCreatedAt(LocalDateTime.now());
        domain.setUpdatedAt(LocalDateTime.now());
        return domain;
    }

    public static CompanyUser fake() {
        return fakeDomain();
    }

    public static CompanyUserEntity fakeEntity() {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(UUID.randomUUID());
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        entity.setMustChangePassword(false);
        entity.setCreatedAt(LocalDateTime.now());
        entity.setUpdatedAt(LocalDateTime.now());
        return entity;
    }

    public static UserEntity fakeUserEntity(String email, String name) {
        UserEntity entity = new UserEntity();
        entity.setId(UUID.randomUUID());
        entity.setEmail(email);
        entity.setName(name);
        entity.setPasswordHash("$2a$10$hash");
        entity.setGlobalStatus(UserStatus.ACTIVE);
        entity.setCreatedAt(LocalDateTime.now());
        entity.setUpdatedAt(LocalDateTime.now());
        return entity;
    }

    public static User fakeUser(UUID id, String email, String name) {
        User user = new User();
        user.setId(id);
        user.setEmail(Email.of(email));
        user.setName(name);
        user.setGlobalStatus(UserStatus.ACTIVE);
        return user;
    }
}
