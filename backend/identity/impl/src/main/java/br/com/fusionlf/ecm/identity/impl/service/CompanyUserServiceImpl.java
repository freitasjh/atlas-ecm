package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.CompanyUserNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.InviteExpiredException;
import br.com.fusionlf.ecm.identity.api.exception.InviteNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.TenantAccessDeniedException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class CompanyUserServiceImpl implements CompanyUserService {

    private static final Logger log = LoggerFactory.getLogger(CompanyUserServiceImpl.class);
    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern HEX64 = Pattern.compile("^[a-f0-9]{64}$");

    private final CompanyUserRepository companyUserRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final CompanyUserRoleRepository companyUserRoleRepository;
    private final AuthenticationProvider authenticationProvider;
    private final CompanyUserInviteService inviteService;
    private final RateLimiter rateLimiter;
    private final CompanyUserDomainMapper mapper;

    public CompanyUserServiceImpl(CompanyUserRepository companyUserRepository,
                                  UserRepository userRepository,
                                  RoleRepository roleRepository,
                                  CompanyUserRoleRepository companyUserRoleRepository,
                                  AuthenticationProvider authenticationProvider,
                                  CompanyUserInviteService inviteService,
                                  RateLimiter rateLimiter) {
        this.companyUserRepository = companyUserRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.companyUserRoleRepository = companyUserRoleRepository;
        this.authenticationProvider = authenticationProvider;
        this.inviteService = inviteService;
        this.rateLimiter = rateLimiter;
        this.mapper = CompanyUserDomainMapper.of();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public InviteResult invite(UUID companyId, String email, String name, List<String> roleCodes, UUID invitedBy) throws BaseException {
        try {
            if (companyId == null) {
                throw new DomainException("companyId is required");
            }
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
            entity.setStatus(CompanyUserStatus.ACTIVE);
            entity.setInviteTokenHash(null);
            entity.setInviteExpiresAt(null);
            CompanyUserEntity saved = companyUserRepository.update(entity);
            Optional<UserEntity> userOpt = userRepository.findById(saved.getUserId());
            if (userOpt.isEmpty()) {
                log.error("Invite accept failed: user not found userId={} companyUserId={}",
                        saved.getUserId(), saved.getId());
                throw new UserNotFoundException("User not found for invite: " + saved.getUserId());
            }
            UserEntity userEntity = userOpt.get();
            userEntity.setPasswordHash(authenticationProvider.hash(rawPassword));
            userEntity.setGlobalStatus(UserStatus.ACTIVE);
            userRepository.update(userEntity);
            log.info("Invite accepted companyUserId={}", saved.getId());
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
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to create membership: " + e.getMessage(), e);
        }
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

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<CompanyUser> findByCompanyId(UUID companyId, String search, CompanyUserStatus status, Pageable pageable) throws BaseException {
        try {
            UUID effective = resolveEffectiveCompanyId(companyId);
            if (effective == null) {
                throw new DomainException("companyId is required");
            }
            Pageable capped = capPageable(pageable);
            Page<CompanyUserEntity> page = companyUserRepository.findByCompanyId(effective, capped);
            String lowered = search == null ? null : search.trim().toLowerCase();
            List<CompanyUser> filtered = page.getContent().stream()
                    .map(mapper::toDomain)
                    .filter(cu -> status == null || cu.getStatus() == status)
                    .filter(cu -> lowered == null || lowered.isBlank()
                            || (cu.getUserId() != null && cu.getUserId().toString().contains(lowered)))
                    .toList();
            return new PageImpl<>(filtered, capped, page.getTotalElements());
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
            if (entity.getStatus() != CompanyUserStatus.ACTIVE && entity.getStatus() != CompanyUserStatus.PENDING_INVITE) {
                throw new DomainException("Only ACTIVE or PENDING_INVITE can be blocked");
            }
            entity.setStatus(CompanyUserStatus.BLOCKED);
            entity.setBlockedAt(LocalDateTime.now());
            CompanyUserEntity saved = companyUserRepository.update(entity);
            log.warn("CompanyUser blocked id={} reason={}", companyUserId, reason);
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
            entity.setStatus(CompanyUserStatus.REMOVED);
            entity.setInviteTokenHash(null);
            entity.setInviteExpiresAt(null);
            companyUserRepository.update(entity);
            log.warn("CompanyUser removed id={}", companyUserId);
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

    private void checkTenantAccess(UUID companyId) {
        if (CompanyContext.isPlatformAdmin()) {
            return;
        }
        UUID current = CompanyContext.getCurrentCompanyId();
        if (current == null || !current.equals(companyId)) {
            throw new TenantAccessDeniedException("Cross-tenant access denied");
        }
    }

    private UUID resolveEffectiveCompanyId(UUID requested) {
        if (CompanyContext.isPlatformAdmin()) {
            return requested;
        }
        UUID current = CompanyContext.getCurrentCompanyId();
        if (current != null) {
            return current;
        }
        return requested;
    }

    private Pageable capPageable(Pageable pageable) {
        if (pageable == null) {
            return PageRequest.of(0, 20);
        }
        int size = pageable.getPageSize() > MAX_PAGE_SIZE ? MAX_PAGE_SIZE : pageable.getPageSize();
        return PageRequest.of(pageable.getPageNumber(), size, pageable.getSort());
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

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public User resolveUser(UUID userId) {
        Optional<UserEntity> opt = userRepository.findById(userId);
        return opt.map(e -> UserDomainMapper.of().toDomain(e)).orElse(null);
    }
}
