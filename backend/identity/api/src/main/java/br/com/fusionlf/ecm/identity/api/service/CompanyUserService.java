package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface CompanyUserService {

    InviteResult invite(UUID companyId, String email, String name, List<String> roleCodes, UUID invitedBy) throws BaseException;

    CompanyUser accept(String rawToken, String rawPassword) throws BaseException;

    CompanyUser createDirect(UUID companyId, UUID userId, List<String> roleCodes, UUID invitedBy) throws BaseException;

    CompanyUser createDirectMember(UUID companyId, String name, String email, List<String> roleCodes, UUID invitedBy) throws BaseException;

    CompanyUser update(UUID companyUserId, String name, List<String> roleCodes) throws BaseException;

    Map<UUID, User> resolveUsersByIds(Collection<UUID> userIds);

    User resolveUser(UUID userId);

    void grantPlatformRole(UUID companyUserId, String roleCode, UUID grantedBy) throws BaseException;

    CompanyUser findById(UUID id) throws BaseException;

    /**
     * B8.1-fix (Y-1): tenant-scoped membership lookup used by the ACL anti-oracle. It answers only
     * "is this id a member of {@code companyId}?", never "does this id exist?", and an absence is an
     * empty {@code Optional} - not an exception. It therefore depends on no ambient tenant context
     * (so a caller without a company context cannot provoke {@code TenantRequiredException}) and
     * cannot leak the probed id back through a literal. An infrastructure failure propagates
     * unchanged, so a caller can tell a broken database from a denied subject.
     */
    Optional<CompanyUser> findByIdAndCompanyId(UUID id, UUID companyId) throws BaseException;

    Page<CompanyUser> findByCompanyId(UUID companyId, String search, CompanyUserStatus status, Pageable pageable) throws BaseException;

    CompanyUser block(UUID companyUserId, String reason) throws BaseException;

    CompanyUser unblock(UUID companyUserId) throws BaseException;

    void remove(UUID companyUserId) throws BaseException;

    record InviteResult(CompanyUser companyUser, String rawToken) {
    }
}
