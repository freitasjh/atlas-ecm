package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked;
import br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved;
import br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned;
import br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated;
import br.com.fusionlf.ecm.identity.api.exception.CompanyUserNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.InviteExpiredException;
import br.com.fusionlf.ecm.identity.api.exception.InviteNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.LastCompanyAdminRequiredException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleId;
import br.com.fusionlf.ecm.identity.impl.entity.RoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.infra.security.CompanyUserInviteService;
import br.com.fusionlf.ecm.identity.impl.infra.security.RateLimiter;
import br.com.fusionlf.ecm.identity.impl.mapper.CompanyUserDomainMapper;
import br.com.fusionlf.ecm.identity.impl.mapper.RoleDomainMapper;
import br.com.fusionlf.ecm.identity.impl.mapper.UserDomainMapper;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.RoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class CompanyUserServiceImpl implements CompanyUserService {

    private static final Logger log = LoggerFactory.getLogger(CompanyUserServiceImpl.class);
    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern HEX64 = Pattern.compile("^[a-f0-9]{64}$");
    static final String DEFAULT_PASSWORD = "Atlas@123";
    private static final String COMPANY_ADMIN_ROLE = "COMPANY_ADMIN";

    private final CompanyUserRepository companyUserRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final CompanyUserRoleRepository companyUserRoleRepository;
    private final AuthenticationProvider authenticationProvider;
    private final CompanyUserInviteService inviteService;
    private final RateLimiter rateLimiter;
    private final CompanyUserDomainMapper mapper;
    private final ApplicationEventPublisher publisher;
    private final AuditRecorder auditRecorder;

    public CompanyUserServiceImpl(CompanyUserRepository companyUserRepository,
                                  UserRepository userRepository,
                                  RoleRepository roleRepository,
                                  CompanyUserRoleRepository companyUserRoleRepository,
                                  AuthenticationProvider authenticationProvider,
                                  CompanyUserInviteService inviteService,
                                  RateLimiter rateLimiter,
                                  ApplicationEventPublisher publisher,
                                 AuditRecorder auditRecorder) {
        this.companyUserRepository = Objects.requireNonNull(companyUserRepository, "companyUserRepository must not be null");
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
        this.roleRepository = Objects.requireNonNull(roleRepository, "roleRepository must not be null");
        this.companyUserRoleRepository = Objects.requireNonNull(companyUserRoleRepository, "companyUserRoleRepository must not be null");
        this.authenticationProvider = Objects.requireNonNull(authenticationProvider, "authenticationProvider must not be null");
        this.inviteService = Objects.requireNonNull(inviteService, "inviteService must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
        this.mapper = CompanyUserDomainMapper.of();
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    /**
     * COV-004: 1 audit event per persisted membership write. Details never carry PII/secrets.
     * Batch 5.1: per-operation idempotency key (nonce) -- the natural action+resource key
     * collided on the second legitimate write to the same membership; suppression flag keeps
     * public registration to its single COMPANY_REGISTERED row (actors stay NULL there).
     * Batch 7.1: the draft carries the persisted membership company as override
     * (looked up from the saved row / method parameter, never from client input):
     * the accept-by-token path runs without a valid CompanyContext, and the
     * platform-admin invite runs under the platform tenant -- both violated
     * fk_audit_event_company (503) when the recorder fell back to the ambient
     * context. Actor enrichment stays ambient (NULL honestly on token paths).
     */
    private void recordAudit(AuditAction action, UUID companyUserId, String details) {
        if (CompanyContext.isAuditSuppressed()) {
            return;
        }
        UUID companyId = resolveAuditCompanyId(companyUserId);
        auditRecorder.record(new AuditEventDraft(
                action, "COMPANY_USER", companyUserId, AuditOutcome.SUCCESS,
                UUID.randomUUID(), action.name().toLowerCase() + ":" + companyUserId + ":" + UUID.randomUUID(),
                action.name() + ":" + companyUserId, details, companyId));
    }

    private UUID resolveAuditCompanyId(UUID companyUserId) {
        if (companyUserId != null) {
            Optional<CompanyUserEntity> row = companyUserRepository.findById(companyUserId);
            if (row.isPresent()) {
                return row.get().getCompanyId();
            }
        }
        return null; // recorder falls back to the ambient context (or fails closed)
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public InviteResult invite(UUID companyId, String email, String name, List<String> roleCodes, UUID invitedBy) throws BaseException {
        try {
            if (companyId == null) {
                throw new DomainException("companyId is required");
            }
            checkInviteAccess(companyId, roleCodes);
            if (email == null || email.isBlank()) {
                throw new DomainException("Email is required");
            }
            String lower = email.trim().toLowerCase();
            Email.of(lower);
            if (name != null && (name.trim().length() < 2 || name.trim().length() > 120)) {
                throw new DomainException("Name size must be 2..120");
            }
            if (companyUserRepository.existsByCompanyIdAndEmail(companyId, lower)) {
                throw new UserAlreadyExistsException(lower, companyId.toString());
            }
            UserEntity userEntity;
            Optional<UserEntity> existing = userRepository.findByEmailLower(lower);
            if (existing.isPresent()) {
                userEntity = existing.get();
                // C-11 / LG-005 (§7.3): defense-in-depth — só dispara no endereço literal do
                // tombstone; o email original erra o lookup e cria nova identidade (D-H).
                if (userEntity.getGlobalStatus() == UserStatus.ERASED) {
                    throw new UserInactiveException();
                }
                if (companyUserRepository.existsByCompanyIdAndUserId(companyId, userEntity.getId())) {
                    throw new UserAlreadyExistsException(lower, companyId.toString());
                }
            } else {
                userEntity = new UserEntity();
                userEntity.setEmail(lower);
                userEntity.setName(name == null ? lower : name.trim());
                userEntity.setGlobalStatus(UserStatus.INVITED);
                userEntity.setCreatedAt(LocalDateTime.now());
                userEntity.setUpdatedAt(LocalDateTime.now());
                userEntity = userRepository.save(userEntity);
            }
            CompanyUserInviteService.InviteToken token = inviteService.generate();
            CompanyUserEntity entity = new CompanyUserEntity();
            entity.setCompanyId(companyId);
            entity.setUserId(userEntity.getId());
            entity.setStatus(CompanyUserStatus.PENDING_INVITE);
            entity.setInviteTokenHash(token.getHash());
            entity.setInviteExpiresAt(token.getExpiresAt());
            entity.setInvitedBy(invitedBy);
            entity.setCreatedAt(LocalDateTime.now());
            entity.setUpdatedAt(LocalDateTime.now());
            CompanyUserEntity saved = companyUserRepository.save(entity);
            List<String> codes = roleCodes == null || roleCodes.isEmpty() ? List.of("COMPANY_MEMBER") : roleCodes;
            for (String code : codes) {
                Optional<RoleEntity> role = roleRepository.findByCode(code);
                if (role.isPresent() && saved.getId() != null) {
                    CompanyUserRoleEntity link = new CompanyUserRoleEntity();
                    link.setCompanyUserId(saved.getId());
                    link.setRoleId(role.get().getId());
                    link.setGrantedAt(LocalDateTime.now());
                    link.setGrantedBy(invitedBy);
                    companyUserRoleRepository.save(link);
                }
            }
            log.info("CompanyUser invited companyId={} userId={}", companyId, userEntity.getId());
            recordAudit(AuditAction.COMPANY_USER_CREATED, saved.getId(), "{}");
            return new InviteResult(mapper.toDomain(saved), token.getRawToken());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to invite user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public CompanyUser accept(String rawToken, String rawPassword) throws BaseException {
        try {
            if (rawToken == null || !HEX64.matcher(rawToken).matches()) {
                throw new InviteNotFoundException("Invalid invite token");
            }
            if (rawPassword == null || rawPassword.length() < 8 || rawPassword.length() > 128) {
                throw new DomainException("Password size must be 8..128");
            }
            String hash = inviteService.hash(rawToken);
            if (!rateLimiter.tryAcquireByToken(hash)) {
                throw new TooManyRequestsException("Too many accept attempts for this token", 60);
            }
            Optional<CompanyUserEntity> opt = companyUserRepository.findByInviteTokenHash(hash);
            if (opt.isEmpty()) {
                throw new InviteNotFoundException();
            }
            CompanyUserEntity entity = opt.get();
            if (entity.getStatus() != CompanyUserStatus.PENDING_INVITE) {
                throw new InviteNotFoundException("Invite already used");
            }
            if (inviteService.isExpired(entity.getInviteExpiresAt())) {
                throw new InviteExpiredException();
            }
            // C-11 / LG-005 (R-03, §7.3): reordenação LOAD → GUARD → ACTIVATE. O load do
            // usuário acontece ANTES de qualquer escrita na membership: um invite pendente
            // pré-erasure NÃO ressuscita. Sem isso, :232 ativava a membership antes de saber
            // que o titular estava ERASED e o rollback da tx era a única defesa.
            Optional<UserEntity> userOpt = userRepository.findById(entity.getUserId());
            if (userOpt.isEmpty()) {
                log.error("Invite accept failed: user not found userId={} companyUserId={}",
                        entity.getUserId(), entity.getId());
                throw new UserNotFoundException("User not found for invite: " + entity.getUserId());
            }
            UserEntity userEntity = userOpt.get();
            if (userEntity.getGlobalStatus() == UserStatus.ERASED) {
                // Mesmo literal de "invite já usado" (404): nenhuma distinção para erased.
                throw new InviteNotFoundException("Invite already used");
            }
            entity.setStatus(CompanyUserStatus.ACTIVE);
            entity.setInviteTokenHash(null);
            entity.setInviteExpiresAt(null);
            CompanyUserEntity saved = companyUserRepository.update(entity);
            userEntity.setPasswordHash(authenticationProvider.hash(rawPassword));
            userEntity.setGlobalStatus(UserStatus.ACTIVE);
            userRepository.update(userEntity);
            log.info("Invite accepted companyUserId={}", saved.getId());
            // the invite wrote the role link at invite time, but only the accept makes the
            // membership ACTIVE - and "active administrator implies usable root" is the invariant
            publishTenantAdminAssignedIfNeeded(saved.getCompanyId(), saved.getId(), saved.getStatus(),
                    resolveRoleCodes(saved.getId()), saved.getInvitedBy());
            publishTenantMembershipActivatedIfNeeded(saved.getCompanyId(), saved.getId(), saved.getStatus(),
                    saved.getInvitedBy());
            recordAudit(AuditAction.COMPANY_USER_UPDATED, saved.getId(), "{}");
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to accept invite: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public CompanyUser createDirect(UUID companyId, UUID userId, List<String> roleCodes, UUID invitedBy) throws BaseException {
        try {
            if (companyId == null) {
                throw new DomainException("companyId is required");
            }
            if (userId == null) {
                throw new DomainException("userId is required");
            }
            checkTenantAccess(companyId);
            List<String> codes = roleCodes == null || roleCodes.isEmpty() ? List.of("COMPANY_MEMBER") : roleCodes;
            for (String code : codes) {
                if (code == null || code.isBlank()) {
                    throw new DomainException("roleCode must not be blank");
                }
                Optional<RoleEntity> role = roleRepository.findByCode(code.trim());
                if (role.isEmpty()) {
                    throw new DomainException("Role not found: " + code);
                }
                if (role.get().getType() == br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM) {
                    throw new DomainException("PLATFORM roles cannot be granted via direct membership: " + code);
                }
            }
            if (companyUserRepository.existsByCompanyIdAndUserId(companyId, userId)) {
                throw new UserAlreadyExistsException(null, companyId.toString());
            }
            Optional<br.com.fusionlf.ecm.identity.impl.entity.UserEntity> userOpt = userRepository.findById(userId);
            if (userOpt.isEmpty()) {
                throw new UserNotFoundException("User not found: " + userId);
            }
            // C-11 / LG-005 (§7.3): guarda real por endereçamento via id — antes da membership.
            if (userOpt.get().getGlobalStatus() == UserStatus.ERASED) {
                throw new UserInactiveException();
            }
            CompanyUserEntity entity = new CompanyUserEntity();
            entity.setCompanyId(companyId);
            entity.setUserId(userId);
            entity.setStatus(CompanyUserStatus.ACTIVE);
            entity.setInvitedBy(invitedBy);
            entity.setCreatedAt(LocalDateTime.now());
            entity.setUpdatedAt(LocalDateTime.now());
            CompanyUserEntity saved;
            try {
                saved = companyUserRepository.save(entity);
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new UserAlreadyExistsException(null, companyId.toString());
            }
            for (String code : codes) {
                Optional<RoleEntity> role = roleRepository.findByCode(code.trim());
                if (role.isPresent() && saved.getId() != null) {
                    CompanyUserRoleEntity link = new CompanyUserRoleEntity();
                    link.setCompanyUserId(saved.getId());
                    link.setRoleId(role.get().getId());
                    link.setGrantedAt(LocalDateTime.now());
                    link.setGrantedBy(invitedBy);
                    companyUserRoleRepository.save(link);
                }
            }
            log.info("CompanyUser created directly companyId={} userId={}", companyId, userId);
            publishTenantAdminAssignedIfNeeded(companyId, saved.getId(), saved.getStatus(), codes, invitedBy);
            publishTenantMembershipActivatedIfNeeded(companyId, saved.getId(), saved.getStatus(), invitedBy);
            recordAudit(AuditAction.COMPANY_USER_CREATED, saved.getId(), "{}");
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to create membership: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public CompanyUser createDirectMember(UUID companyId, String name, String email,
                                          List<String> roleCodes, UUID invitedBy) throws BaseException {
        try {
            if (companyId == null) {
                throw new DomainException("companyId is required");
            }
            checkTenantAccess(companyId);
            if (email == null || email.isBlank()) {
                throw new DomainException("Email is required");
            }
            String lower = email.trim().toLowerCase();
            Email.of(lower);
            if (name == null || name.trim().length() < 2 || name.trim().length() > 120) {
                throw new DomainException("Name size must be 2..120");
            }
            List<String> codes = roleCodes == null || roleCodes.isEmpty() ? List.of("COMPANY_MEMBER") : roleCodes;
            List<RoleEntity> roles = resolveCompanyRoles(codes);
            if (companyUserRepository.existsByCompanyIdAndEmail(companyId, lower)) {
                throw new UserAlreadyExistsException(lower, companyId.toString());
            }
            UserEntity userEntity;
            Optional<UserEntity> existing = userRepository.findByEmailLower(lower);
            if (existing.isPresent()) {
                userEntity = existing.get();
                // C-11 / LG-005 (§7.3): mesma defesa do invite — só o email tombstone literal
                // alcança a linha ERASED (D-H); email original ⇒ nova identidade.
                if (userEntity.getGlobalStatus() == UserStatus.ERASED) {
                    throw new UserInactiveException();
                }
                if (companyUserRepository.existsByCompanyIdAndUserId(companyId, userEntity.getId())) {
                    throw new UserAlreadyExistsException(lower, companyId.toString());
                }
            } else {
                userEntity = new UserEntity();
                userEntity.setEmail(lower);
                userEntity.setName(name.trim());
                userEntity.setPasswordHash(authenticationProvider.hash(DEFAULT_PASSWORD));
                userEntity.setGlobalStatus(UserStatus.ACTIVE);
                userEntity.setCreatedAt(LocalDateTime.now());
                userEntity.setUpdatedAt(LocalDateTime.now());
                userEntity = userRepository.save(userEntity);
            }
            CompanyUserEntity entity = new CompanyUserEntity();
            entity.setCompanyId(companyId);
            entity.setUserId(userEntity.getId());
            entity.setStatus(CompanyUserStatus.ACTIVE);
            entity.setMustChangePassword(true);
            entity.setInvitedBy(invitedBy);
            entity.setCreatedAt(LocalDateTime.now());
            entity.setUpdatedAt(LocalDateTime.now());
            CompanyUserEntity saved;
            try {
                saved = companyUserRepository.save(entity);
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new UserAlreadyExistsException(lower, companyId.toString());
            }
            for (RoleEntity role : roles) {
                if (saved.getId() != null) {
                    CompanyUserRoleEntity link = new CompanyUserRoleEntity();
                    link.setCompanyUserId(saved.getId());
                    link.setRoleId(role.getId());
                    link.setGrantedAt(LocalDateTime.now());
                    link.setGrantedBy(invitedBy);
                    companyUserRoleRepository.save(link);
                }
            }
            log.info("CompanyUser created directly companyId={} userId={}", companyId, userEntity.getId());
            publishTenantAdminAssignedIfNeeded(companyId, saved.getId(), saved.getStatus(),
                    roles.stream().map(RoleEntity::getCode).toList(), invitedBy);
            publishTenantMembershipActivatedIfNeeded(companyId, saved.getId(), saved.getStatus(), invitedBy);
            recordAudit(AuditAction.COMPANY_USER_CREATED, saved.getId(), "{}");
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to create member: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public CompanyUser update(UUID companyUserId, String name, List<String> roleCodes) throws BaseException {
        try {
            CompanyUserEntity entity = loadWithTenantCheck(companyUserId);
            if (entity.getStatus() == CompanyUserStatus.REMOVED) {
                throw new DomainException("Removed membership cannot be updated");
            }
            if (name != null) {
                if (name.trim().length() < 2 || name.trim().length() > 120) {
                    throw new DomainException("Name size must be 2..120");
                }
                Optional<UserEntity> userOpt = userRepository.findById(entity.getUserId());
                if (userOpt.isEmpty()) {
                    throw new UserNotFoundException("User not found: " + entity.getUserId());
                }
                UserEntity userEntity = userOpt.get();
                userEntity.setName(name.trim());
                userRepository.update(userEntity);
            }
            if (roleCodes != null) {
                if (roleCodes.isEmpty()) {
                    throw new DomainException("roleIds must not be empty");
                }
                List<RoleEntity> roles = resolveCompanyRoles(roleCodes);
                // Batch 5.1 (orange-4): snapshot the pre-rewrite role codes; after the link
                // rewrite the diff emits GRANTED/REVOKED rows, so COMPANY_USER_ROLE_REVOKED
                // has a real recording path alongside the UPDATED row below.
                List<String> previousRoleCodes = resolveRoleCodes(entity.getId());
                // union of old and new roles: the membership counts as an administrator when it
                // holds COMPANY_ADMIN before or after the rewrite. The announcement is idempotent
                // per membership, so "already administrator" and "demotion" are no-ops, and a
                // re-promotion needs no regrant (the dormant grant reactivates with the status).
                boolean adminBeforeOrAfter = requireNotLastActiveAdmin(entity, roles);
                companyUserRoleRepository.deleteByCompanyUserId(entity.getId());
                for (RoleEntity role : roles) {
                    CompanyUserRoleEntity link = new CompanyUserRoleEntity();
                    link.setCompanyUserId(entity.getId());
                    link.setRoleId(role.getId());
                    link.setGrantedAt(LocalDateTime.now());
                    link.setGrantedBy(CompanyContext.getCurrentUserId());
                    companyUserRoleRepository.save(link);
                }
                if (adminBeforeOrAfter || roles.stream()
                        .anyMatch(role -> COMPANY_ADMIN_ROLE.equals(role.getCode()))) {
                    // a promotion rewrites the role links, so the tenant's usable root ACL has to be
                    // closed for the administrator, exactly as on first onboarding. Same transaction:
                    // the announcement is synchronous, so a seeding failure rolls the roles back too.
                    publishTenantAdminAssignedIfNeeded(entity.getCompanyId(), entity.getId(),
                            entity.getStatus(), List.of(COMPANY_ADMIN_ROLE),
                            CompanyContext.getCurrentUserId());
                }
                // a role rewrite of an ACTIVE membership is one of the producers of the "active
                // membership" state the personal folder is keyed on; idempotent per membership, so a
                // demotion or an already-provisioned member is a no-op downstream.
                publishTenantMembershipActivatedIfNeeded(entity.getCompanyId(), entity.getId(),
                        entity.getStatus(), CompanyContext.getCurrentUserId());
                List<String> grantedCodes = roles.stream().map(RoleEntity::getCode)
                        .filter(code -> !previousRoleCodes.contains(code)).toList();
                List<String> revokedCodes = previousRoleCodes.stream()
                        .filter(code -> roles.stream().noneMatch(role -> code.equals(role.getCode()))).toList();
                for (String grantedCode : grantedCodes) {
                    recordAudit(AuditAction.COMPANY_USER_ROLE_GRANTED, entity.getId(),
                            "{\"roleCode\":\"" + grantedCode + "\"}");
                }
                for (String revokedCode : revokedCodes) {
                    recordAudit(AuditAction.COMPANY_USER_ROLE_REVOKED, entity.getId(),
                            "{\"roleCode\":\"" + revokedCode + "\"}");
                }
            }
            CompanyUserEntity saved = companyUserRepository.update(entity);
            recordAudit(AuditAction.COMPANY_USER_UPDATED, saved.getId(), "{}");
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to update member: " + e.getMessage(), e);
        }
    }

    /**
     * Last-active-admin rule (a correct business rule, untouched by bug
     * {@code acl-seed-tenant-no-root}) and, in the same read of the same rows, the answer the root
     * ACL needs: does this ACTIVE membership hold {@code COMPANY_ADMIN} before or after the
     * rewrite?
     *
     * <p>Returning the union instead of a bare void is what lets {@link #update} announce a
     * <b>promotion</b> without a second query: the flag is {@code true} when the membership was an
     * administrator before the rewrite, when it still is after it, and {@code false} only when it
     * never was. The call is idempotent per membership downstream, so the "was already an
     * administrator" case costs a no-op and the demotion case costs a no-op too — regranting on
     * reactivation is explicitly not wanted, since the grant row stays dormant and the ACL gate
     * re-reads the membership status.</p>
     *
     * @return {@code true} when the membership is an ACTIVE administrator before or after
     *         {@code newRoles} is applied
     * @throws LastCompanyAdminRequiredException when the rewrite would strip the tenant of its
     *         last active administrator
     */
    private boolean requireNotLastActiveAdmin(CompanyUserEntity entity, List<RoleEntity> newRoles) {
        if (entity.getStatus() != CompanyUserStatus.ACTIVE) {
            return false;
        }
        if (!hasRoleCode(entity.getId(), COMPANY_ADMIN_ROLE)) {
            return false;
        }
        boolean keepsAdmin = newRoles.stream()
                .anyMatch(role -> COMPANY_ADMIN_ROLE.equals(role.getCode()));
        if (keepsAdmin) {
            return true;
        }
        long activeAdmins = companyUserRoleRepository.countActiveByCompanyAndRoleCode(
                entity.getCompanyId(), COMPANY_ADMIN_ROLE, CompanyUserStatus.ACTIVE);
        if (activeAdmins <= 1) {
            throw new LastCompanyAdminRequiredException();
        }
        return true;
    }

    /**
     * The status-changing half of {@link #requireNotLastActiveAdmin}: {@code block} and
     * {@code remove} never grant a role, so a membership that leaves {@code ACTIVE} keeps no
     * {@code COMPANY_ADMIN} either - the very same question the demotion path asks, with the
     * same answer. Delegating instead of re-counting is what keeps this <b>one</b> rule in the
     * class; the empty role list is not a shortcut, it is the accurate answer to "which roles
     * does this membership hold once its status is no longer {@code ACTIVE}".
     */
    private void requireNotLastActiveAdminForStatusChange(CompanyUserEntity entity) {
        requireNotLastActiveAdmin(entity, List.of());
    }

    private boolean hasRoleCode(UUID companyUserId, String code) {
        List<UUID> roleIds = companyUserRoleRepository.findByCompanyUserId(companyUserId).stream()
                .map(CompanyUserRoleEntity::getRoleId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (roleIds.isEmpty()) {
            return false;
        }
        return roleRepository.findByIds(roleIds).stream()
                .anyMatch(role -> code.equals(role.getCode()));
    }

    private List<RoleEntity> resolveCompanyRoles(List<String> codes) {        List<RoleEntity> roles = new ArrayList<>();
        for (String code : codes) {
            if (code == null || code.isBlank()) {
                throw new DomainException("roleCode must not be blank");
            }
            Optional<RoleEntity> role = roleRepository.findByCode(code.trim());
            if (role.isEmpty()) {
                throw new DomainException("Role not found: " + code);
            }
            if (role.get().getType() == br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM) {
                throw new DomainException("PLATFORM roles cannot be granted via direct membership: " + code);
            }
            roles.add(role.get());
        }
        return roles;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void grantPlatformRole(UUID companyUserId, String roleCode, UUID grantedBy) throws BaseException {
        try {
            if (companyUserId == null) {
                throw new DomainException("companyUserId is required");
            }
            if (roleCode == null || roleCode.isBlank()) {
                throw new DomainException("roleCode is required");
            }
            String code = roleCode.trim();
            Optional<CompanyUserEntity> membership = companyUserRepository.findById(companyUserId);
            if (membership.isEmpty()) {
                throw new CompanyUserNotFoundException("CompanyUser not found: " + companyUserId);
            }
            // C-11 / LG-005 (§7.3): papel de plataforma nunca renasce sobre tombstone.
            Optional<UserEntity> owner = userRepository.findById(membership.get().getUserId());
            if (owner.isPresent() && owner.get().getGlobalStatus() == UserStatus.ERASED) {
                throw new UserInactiveException();
            }
            Optional<RoleEntity> role = roleRepository.findByCode(code);
            if (role.isEmpty() || role.get().getId() == null) {
                throw new DomainException("Role not found: " + code);
            }
            if (role.get().getType() != br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM) {
                throw new DomainException("Only PLATFORM roles can be granted via grantPlatformRole: " + code);
            }
            CompanyUserRoleId id = new CompanyUserRoleId(companyUserId, role.get().getId());
            if (companyUserRoleRepository.existsById(id)) {
                return;
            }
            CompanyUserRoleEntity link = new CompanyUserRoleEntity();
            link.setCompanyUserId(companyUserId);
            link.setRoleId(role.get().getId());
            link.setGrantedAt(LocalDateTime.now());
            link.setGrantedBy(grantedBy);
            companyUserRoleRepository.save(link);
            log.warn("PLATFORM role granted code={} companyUserId={} grantedBy={}", code, companyUserId, grantedBy);
            recordAudit(AuditAction.COMPANY_USER_ROLE_GRANTED, companyUserId,
                    "{\"roleCode\":\"" + code + "\"}");
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to grant platform role: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public CompanyUser findById(UUID id) throws BaseException {
        try {
            if (id == null) {
                throw new DomainException("Id is required");
            }
            Optional<CompanyUserEntity> opt = companyUserRepository.findById(id);
            if (opt.isEmpty()) {
                throw new CompanyUserNotFoundException("CompanyUser not found: " + id);
            }
            CompanyUserEntity entity = opt.get();
            checkTenantAccess(entity.getCompanyId());
            return mapper.toDomain(entity);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to find company user: " + e.getMessage(), e);
        }
    }

    /**
     * B8.1-fix (Y-1): tenant-scoped membership lookup, deliberately <strong>without</strong> the
     * {@code try/catch} of {@link #findById(UUID)}. Absence is an empty {@code Optional}, not an
     * exception, so there is no literal to normalize and no ambient-tenant check to trip: the
     * tenant of the lookup is the one the caller names. An infrastructure failure propagates as
     * itself instead of being rewritten as {@code DomainException} (a {@code 400}), because a
     * caller that asks "is this id a member of my tenant?" must be able to tell a broken database
     * from a denied subject - rewriting it would erase the {@code 5xx} signal.
     */
    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<CompanyUser> findByIdAndCompanyId(UUID id, UUID companyId) throws BaseException {
        if (id == null || companyId == null) {
            return Optional.empty();
        }
        return companyUserRepository.findByIdAndCompanyId(id, companyId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<CompanyUser> findByCompanyId(UUID companyId, String search, CompanyUserStatus status, Pageable pageable) throws BaseException {
        try {
            UUID effective = resolveEffectiveCompanyId();
            Pageable capped = capPageable(pageable);
            Page<CompanyUserEntity> page = companyUserRepository.findByCompanyIdWithSearch(effective, search, status, capped);
            List<CompanyUser> content = page.getContent().stream()
                    .map(mapper::toDomain)
                    .toList();
            return new PageImpl<>(content, capped, page.getTotalElements());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to list company users: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public CompanyUser block(UUID companyUserId, String reason) throws BaseException {
        try {
            UUID requester = CompanyContext.getCurrentUserId();
            UUID ctxCompany = CompanyContext.getCurrentCompanyId();
            String key = "block:" + (ctxCompany == null ? "anon" : ctxCompany) + ":" + (requester == null ? "anon" : requester);
            if (!rateLimiter.tryAcquireByIp(key)) {
                throw new TooManyRequestsException("Too many block requests", 60);
            }
            CompanyUserEntity entity = loadWithTenantCheck(companyUserId);
            if (entity.getStatus() == CompanyUserStatus.REMOVED) {
                throw new DomainException("Removed membership cannot be blocked");
            }
            if (entity.getStatus() != CompanyUserStatus.ACTIVE) {
                throw new DomainException("Only ACTIVE can be blocked");
            }
            // acl-last-admin-removable: the last-active-admin rule used to live only on the
            // role-rewrite path, so blocking the tenant's only ACTIVE COMPANY_ADMIN stripped the
            // tenant of every administrator and made every later root seed fail closed. The guard
            // is the FIRST thing that can refuse, i.e. strictly before the first mutation of the
            // entity and before the event - a refusal must never commit a half-blocked membership.
            requireNotLastActiveAdminForStatusChange(entity);
            entity.setStatus(CompanyUserStatus.BLOCKED);
            entity.setBlockedAt(LocalDateTime.now());
            CompanyUserEntity saved = companyUserRepository.update(entity);
            log.warn("CompanyUser blocked id={} reason={}", companyUserId, reason);
            // membership signal only: the event carries no authority and no PII, the request-time
            // ACTIVE check denies the next request and the grant rows stay dormant (SPEC 5.1)
            publisher.publishEvent(new CompanyMembershipBlocked(entity.getCompanyId(), companyUserId,
                    requester));
            recordAudit(AuditAction.COMPANY_USER_BLOCKED, saved.getId(), "{}");
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to block company user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public CompanyUser unblock(UUID companyUserId) throws BaseException {
        try {
            CompanyUserEntity entity = loadWithTenantCheck(companyUserId);
            if (entity.getStatus() != CompanyUserStatus.BLOCKED) {
                throw new DomainException("Only BLOCKED can be unblocked");
            }
            entity.setStatus(CompanyUserStatus.ACTIVE);
            entity.setBlockedAt(null);
            CompanyUserEntity saved = companyUserRepository.update(entity);
            log.info("CompanyUser unblocked id={}", companyUserId);
            publishTenantMembershipActivatedIfNeeded(saved.getCompanyId(), saved.getId(), saved.getStatus(),
                    CompanyContext.getCurrentUserId());
            recordAudit(AuditAction.COMPANY_USER_UNBLOCKED, saved.getId(), "{}");
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to unblock company user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void remove(UUID companyUserId) throws BaseException {
        try {
            CompanyUserEntity entity = loadWithTenantCheck(companyUserId);
            if (entity.getStatus() == CompanyUserStatus.REMOVED) {
                throw new DomainException("Removed membership cannot be removed again");
            }
            // acl-last-admin-removable: same rule as `block`, and here the ordering matters
            // twice over, because `remove` also wipes inviteTokenHash/inviteExpiresAt. Running
            // the guard after those two writes would commit a membership with the invite
            // destroyed and the status still ACTIVE.
            requireNotLastActiveAdminForStatusChange(entity);
            entity.setStatus(CompanyUserStatus.REMOVED);
            // A REMOVED membership is not SUSPENDED, so it must not keep the suspension
            // provenance: the conjunctive CHECK (V20261012001) rejects REMOVED + GLOBAL_BLOCK.
            // Clearing it here is what lets a tenant admin remove a globally-blocked membership
            // instead of the database refusing the update with 23514.
            CompanyUserSuspension.release(entity);
            entity.setInviteTokenHash(null);
            entity.setInviteExpiresAt(null);
            companyUserRepository.update(entity);
            log.warn("CompanyUser removed id={}", companyUserId);
            // membership signal only: dormant grants, no purge, no authority (SPEC 5.1)
            publisher.publishEvent(new CompanyMembershipRemoved(entity.getCompanyId(), companyUserId,
                    CompanyContext.getCurrentUserId()));
            recordAudit(AuditAction.COMPANY_USER_DELETED, entity.getId(), "{}");
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to remove company user: " + e.getMessage(), e);
        }
    }

    private CompanyUserEntity loadWithTenantCheck(UUID id) {
        if (id == null) {
            throw new DomainException("Id is required");
        }
        Optional<CompanyUserEntity> opt = companyUserRepository.findById(id);
        if (opt.isEmpty()) {
            throw new CompanyUserNotFoundException("CompanyUser not found: " + id);
        }
        CompanyUserEntity entity = opt.get();
        checkTenantAccess(entity.getCompanyId());
        return entity;
    }

    /**
     * Announces a new tenant administrator so {@code access-control} can close the root ACL
     * (bug {@code acl-seed-tenant-no-root}). This is the <b>only</b> thing {@code identity} says
     * about ACL: it does not know whether the tenant has a root, does not know the grant table and
     * does not depend on {@code access-control}. Published only when the membership is
     * <b>ACTIVE</b> and the effective role set actually contains {@code COMPANY_ADMIN}, and never
     * for a membership whose role links could not be written (a membership id is required, so a
     * null id means the save did not produce a row).
     *
     * <p><b>All four producers go through this one helper</b>, because the invariant is about the
     * resulting state, not about the entry point: {@code createDirect} and {@code createDirectMember}
     * grant the role at creation, {@code accept} activates a membership whose role link the invite
     * already wrote, and {@code update} rewrites the role links of an existing membership. Any
     * producer added later that leaves a tenant with an ACTIVE administrator and no usable root is
     * a P0, and the cheapest way to prevent the fifth one is to have exactly one announcement
     * helper to find.</p>
     *
     * <p>Synchronous and in-transaction: the consumer's failure propagates and rolls the membership
     * back, so no tenant is ever left with an administrator whose Drive answers 503 forever.
     * Announcing an already-processed membership is a no-op downstream (the idempotency key is
     * per membership), which is what makes the {@code update} union safe.</p>
     */
    private void publishTenantAdminAssignedIfNeeded(UUID companyId, UUID companyUserId,
                                                    CompanyUserStatus status,
                                                    Collection<String> grantedCodes, UUID by) {
        if (companyId == null || companyUserId == null || status == null || grantedCodes == null) {
            return;
        }
        if (status != CompanyUserStatus.ACTIVE) {
            return;
        }
        boolean admin = grantedCodes.stream()
                .anyMatch(code -> COMPANY_ADMIN_ROLE.equals(code == null ? null : code.trim()));
        if (!admin) {
            return;
        }
        publisher.publishEvent(new TenantAdminAssigned(companyId, companyUserId, by));
    }

    /**
     * Announces that a membership reached <b>ACTIVE</b> so {@code document} provisions its personal
     * folder ("Meus Documentos") in the same transaction (ADR-022 rev.3, RF-03). This is the
     * <b>only</b> thing {@code identity} says about the personal area: it does not know the folder
     * table, the owner column or {@code document}. Published only when the status is ACTIVE, and
     * idempotent per membership downstream ({@code processed_event}), which is what makes the
     * {@code update} re-announcement and a re-unblock safe no-ops.
     *
     * <p><b>Six producers announce an ACTIVE membership</b> (F-05 verified — there is no seventh):
     * {@code createDirect}, {@code createDirectMember} and {@code accept} (membership starts/becomes
     * ACTIVE), {@code update} (role rewrite of an ACTIVE membership) and {@code unblock} (BLOCKED
     * back to ACTIVE) funnel through this helper; {@code TenantAdminRecoveryServiceImpl.nominate}
     * creates an ACTIVE membership in a different class and publishes the same event directly,
     * mirroring the existing {@code TenantAdminAssigned} precedent. {@code UserServiceImpl.unblockGlobal}
     * is deliberately NOT a producer: it restores only the global account and leaves memberships
     * SUSPENDED (existing invariant), so it never produces an ACTIVE membership. Any producer that
     * leaves an ACTIVE member without a folder is a P0, and one announcement helper is what keeps the
     * next one from being missed.</p>
     */
    private void publishTenantMembershipActivatedIfNeeded(UUID companyId, UUID companyUserId,
                                                          CompanyUserStatus status, UUID by) {
        if (companyId == null || companyUserId == null || status == null) {
            return;
        }
        if (status != CompanyUserStatus.ACTIVE) {
            return;
        }
        publisher.publishEvent(new TenantMembershipActivated(companyId, companyUserId, by));
    }

    private void checkTenantAccess(UUID companyId) {
        if (companyId == null) {
            throw new TenantResourceNotFoundException("CompanyUser not found");
        }
        UUID current = CompanyContext.getCurrentCompanyId();
        if (current == null || !current.equals(companyId)) {
            throw new TenantResourceNotFoundException("CompanyUser not found");
        }
    }

    /**
     * Onboarding exception (ADR-015): a PLATFORM_ADMIN may invite the FIRST
     * COMPANY_ADMIN of a company that has no active COMPANY_ADMIN yet. Nothing
     * else crosses the tenant boundary — every other cross-tenant invite is 404.
     */
    private void checkInviteAccess(UUID companyId, List<String> roleCodes) {
        UUID current = CompanyContext.getCurrentCompanyId();
        if (companyId != null && current != null && current.equals(companyId)) {
            return;
        }
        if (!CompanyContext.getCurrentRoles().contains("PLATFORM_ADMIN")) {
            throw new TenantResourceNotFoundException("CompanyUser not found");
        }
        boolean firstCompanyAdmin = companyId != null && roleCodes != null && !roleCodes.isEmpty()
                && roleCodes.stream().allMatch(code -> COMPANY_ADMIN_ROLE.equals(code == null ? null : code.trim()));
        if (!firstCompanyAdmin) {
            throw new TenantResourceNotFoundException("CompanyUser not found");
        }
        long activeAdmins = companyUserRoleRepository.countActiveByCompanyAndRoleCode(
                companyId, COMPANY_ADMIN_ROLE, CompanyUserStatus.ACTIVE);
        if (activeAdmins > 0) {
            throw new TenantResourceNotFoundException("CompanyUser not found");
        }
    }

    private UUID resolveEffectiveCompanyId() {
        UUID current = CompanyContext.getCurrentCompanyId();
        if (current == null) {
            throw new TenantResourceNotFoundException("CompanyUser not found");
        }
        return current;
    }

    private Pageable capPageable(Pageable pageable) {
        if (pageable == null) {
            return PageRequest.of(0, 20);
        }
        int size = pageable.getPageSize() > MAX_PAGE_SIZE ? MAX_PAGE_SIZE : pageable.getPageSize();
        return PageRequest.of(pageable.getPageNumber(), size, pageable.getSort());
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Map<UUID, User> resolveUsersByIds(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = userIds.stream().filter(id -> id != null).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, User> result = new HashMap<>();
        for (UserEntity entity : userRepository.findByIds(ids)) {
            result.put(entity.getId(), UserDomainMapper.of().toDomain(entity));
        }
        return result;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<String> resolveRoleCodes(UUID companyUserId) {
        List<UUID> roleIds = companyUserRoleRepository.findByCompanyUserId(companyUserId).stream()
                .map(CompanyUserRoleEntity::getRoleId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return roleRepository.findByIds(roleIds).stream()
                .map(roleEntity -> RoleDomainMapper.of().toDomain(roleEntity).getCode())
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public User resolveUser(UUID userId) {
        Optional<UserEntity> opt = userRepository.findById(userId);
        return opt.map(e -> UserDomainMapper.of().toDomain(e)).orElse(null);
    }
}
