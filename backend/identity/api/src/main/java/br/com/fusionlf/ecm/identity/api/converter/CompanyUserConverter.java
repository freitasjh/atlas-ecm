package br.com.fusionlf.ecm.identity.api.converter;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.SuspensionSource;

/**
 * Manual converter CompanyUser domain ↔ persistence/filter DTOs.
 * Entity mapping (CompanyUserEntity) lives in impl/mapper.
 */
public final class CompanyUserConverter {

    private CompanyUserConverter() {
    }

    public static CompanyUserConverter of() {
        return new CompanyUserConverter();
    }

    public CompanyUser copy(CompanyUser source) {
        if (source == null) {
            return null;
        }
        CompanyUser target = new CompanyUser();
        target.setId(source.getId());
        target.setCompanyId(source.getCompanyId());
        target.setUserId(source.getUserId());
        target.setStatus(source.getStatus());
        target.setSuspensionSource(source.getSuspensionSource());
        target.setMustChangePassword(source.isMustChangePassword());
        target.setInviteTokenHash(source.getInviteTokenHash());
        target.setInviteExpiresAt(source.getInviteExpiresAt());
        target.setBlockedAt(source.getBlockedAt());
        target.setInvitedBy(source.getInvitedBy());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }

    public CompanyUserStatus parseStatus(String status) {
        if (status == null) {
            return null;
        }
        return CompanyUserStatus.valueOf(status);
    }

    public SuspensionSource parseSuspensionSource(String source) {
        if (source == null) {
            return null;
        }
        return SuspensionSource.valueOf(source);
    }
}
