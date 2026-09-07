package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface CompanyUserService {

    InviteResult invite(UUID companyId, String email, String name, List<String> roleCodes, UUID invitedBy) throws BaseException;

    CompanyUser accept(String rawToken, String rawPassword) throws BaseException;

    CompanyUser createDirect(UUID companyId, UUID userId, List<String> roleCodes, UUID invitedBy) throws BaseException;

    void grantPlatformRole(UUID companyUserId, String roleCode, UUID grantedBy) throws BaseException;

    CompanyUser findById(UUID id) throws BaseException;

    Page<CompanyUser> findByCompanyId(UUID companyId, String search, CompanyUserStatus status, Pageable pageable) throws BaseException;

    CompanyUser block(UUID companyUserId, String reason) throws BaseException;

    CompanyUser unblock(UUID companyUserId) throws BaseException;

    void remove(UUID companyUserId) throws BaseException;

    record InviteResult(CompanyUser companyUser, String rawToken) {
    }
}
