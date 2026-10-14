package br.com.fusionlf.ecm.identity.impl.mapper;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;

public final class CompanyUserDomainMapper {

    private CompanyUserDomainMapper() {
    }

    public static CompanyUserDomainMapper of() {
        return new CompanyUserDomainMapper();
    }

    public CompanyUser toDomain(CompanyUserEntity entity) {
        if (entity == null) {
            return null;
        }
        CompanyUser domain = new CompanyUser();
        domain.setId(entity.getId());
        domain.setCompanyId(entity.getCompanyId());
        domain.setUserId(entity.getUserId());
        domain.setStatus(entity.getStatus());
        domain.setSuspensionSource(entity.getSuspensionSource());
        domain.setMustChangePassword(entity.isMustChangePassword());
        domain.setInviteTokenHash(entity.getInviteTokenHash());
        domain.setInviteExpiresAt(entity.getInviteExpiresAt());
        domain.setBlockedAt(entity.getBlockedAt());
        domain.setInvitedBy(entity.getInvitedBy());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public CompanyUserEntity toEntity(CompanyUser domain) {
        if (domain == null) {
            return null;
        }
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(domain.getId());
        entity.setCompanyId(domain.getCompanyId());
        entity.setUserId(domain.getUserId());
        entity.setStatus(domain.getStatus());
        entity.setSuspensionSource(domain.getSuspensionSource());
        entity.setMustChangePassword(domain.isMustChangePassword());
        entity.setInviteTokenHash(domain.getInviteTokenHash());
        entity.setInviteExpiresAt(domain.getInviteExpiresAt());
        entity.setBlockedAt(domain.getBlockedAt());
        entity.setInvitedBy(domain.getInvitedBy());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public void updateEntity(CompanyUser domain, CompanyUserEntity entity) {
        if (domain == null || entity == null) {
            return;
        }
        entity.setStatus(domain.getStatus());
        entity.setSuspensionSource(domain.getSuspensionSource());
        entity.setMustChangePassword(domain.isMustChangePassword());
        entity.setInviteTokenHash(domain.getInviteTokenHash());
        entity.setInviteExpiresAt(domain.getInviteExpiresAt());
        entity.setBlockedAt(domain.getBlockedAt());
    }
}
