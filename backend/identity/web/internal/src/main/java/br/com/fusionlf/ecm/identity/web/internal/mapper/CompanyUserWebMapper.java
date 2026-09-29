package br.com.fusionlf.ecm.identity.web.internal.mapper;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.web.internal.dto.CompanyUserResponseDTO;

public final class CompanyUserWebMapper {

    private CompanyUserWebMapper() {
    }

    public static CompanyUserWebMapper of() {
        return new CompanyUserWebMapper();
    }

    public CompanyUserResponseDTO toResponseDTO(CompanyUser domain) {
        return toResponseDTO(domain, null, null);
    }

    public CompanyUserResponseDTO toResponseDTO(CompanyUser domain, String name, String email) {
        if (domain == null) {
            return null;
        }
        CompanyUserResponseDTO dto = new CompanyUserResponseDTO();
        dto.setId(domain.getId());
        dto.setCompanyId(domain.getCompanyId());
        dto.setUserId(domain.getUserId());
        dto.setStatus(domain.getStatus());
        dto.setMustChangePassword(domain.isMustChangePassword());
        dto.setName(name);
        dto.setEmail(email);
        dto.setInviteExpiresAt(domain.getInviteExpiresAt());
        dto.setCreatedAt(domain.getCreatedAt());
        return dto;
    }
}
