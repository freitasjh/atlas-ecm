package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyOption;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.CurrentUser;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.domain.Role;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.AccountLockedException;
import br.com.fusionlf.ecm.identity.api.exception.GloballyBlockedException;
import br.com.fusionlf.ecm.identity.api.exception.InvalidCredentialsException;
import br.com.fusionlf.ecm.identity.api.exception.TenantAccessDeniedException;
import br.com.fusionlf.ecm.identity.api.exception.TenantBlockedException;
import br.com.fusionlf.ecm.identity.api.exception.TenantRequiredException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.infra.jwt.JwtProvider;
import br.com.fusionlf.ecm.identity.impl.infra.security.LoginAttemptService;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthServiceImpl implements AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthServiceImpl.class);
    private static final long LOCK_RETRY_AFTER_SECONDS = 900L;

    private final UserRepository userRepository;
    private final CompanyUserRepository companyUserRepository;
    private final CompanyUserRoleRepository companyUserRoleRepository;
    private final RoleRepository roleRepository;
    private final AuthenticationProvider authenticationProvider;
    private final JwtProvider jwtProvider;
    private final LoginAttemptService loginAttemptService;
    private final RateLimiter rateLimiter;
    private final AuditRecorder auditRecorder;

    public AuthServiceImpl(UserRepository userRepository,
                           CompanyUserRepository companyUserRepository,
                           CompanyUserRoleRepository companyUserRoleRepository,
                           RoleRepository roleRepository,
                           AuthenticationProvider authenticationProvider,
                           JwtProvider jwtProvider,
                           LoginAttemptService loginAttemptService,
                           RateLimiter rateLimiter,
                           AuditRecorder auditRecorder) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
        this.companyUserRepository = Objects.requireNonNull(companyUserRepository, "companyUserRepository must not be null");
        this.companyUserRoleRepository = Objects.requireNonNull(companyUserRoleRepository, "companyUserRoleRepository must not be null");
        this.roleRepository = Objects.requireNonNull(roleRepository, "roleRepository must not be null");
        this.authenticationProvider = Objects.requireNonNull(authenticationProvider, "authenticationProvider must not be null");
        this.jwtProvider = Objects.requireNonNull(jwtProvider, "jwtProvider must not be null");
        this.loginAttemptService = Objects.requireNonNull(loginAttemptService, "loginAttemptService must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    @Override
    @Transactional(readOnly = true)
    public LoginToken login(String email, String rawPassword, UUID companyId, String clientIp) throws BaseException {
        try {
            if (email == null || email.isBlank()) {
                throw new DomainException("Email is required");
            }
            if (rawPassword == null || rawPassword.isBlank()) {
                throw new DomainException("Password is required");
            }
            String normalized = email.trim().toLowerCase();
            String ipKey = "login:" + (clientIp == null || clientIp.isBlank() ? "unknown" : clientIp);
            if (!rateLimiter.tryAcquireByIp(ipKey)) {
                logAuthFailure(LoginFailureReason.RATE_LIMITED, companyId);
                throw new TooManyRequestsException("Too many login attempts", 60);
            }
            if (loginAttemptService.isLocked(normalized)) {
                logAuthFailure(LoginFailureReason.ACCOUNT_LOCKED, companyId);
                throw new AccountLockedException(LOCK_RETRY_AFTER_SECONDS);
            }
            Optional<UserEntity> userOpt = userRepository.findByEmailLower(normalized);
            if (userOpt.isEmpty()) {
                loginAttemptService.recordFailure(normalized);
                logAuthFailure(LoginFailureReason.INVALID_CREDENTIALS, companyId);
                throw new InvalidCredentialsException();
            }
            UserEntity userEntity = userOpt.get();
            User user = UserDomainMapper.of().toDomain(userEntity);
            if (user.getGlobalStatus() == UserStatus.BLOCKED_GLOBAL) {
                logAuthFailure(LoginFailureReason.BLOCKED_GLOBAL, companyId);
                throw new GloballyBlockedException();
            }
            // C-11 / LG-005 (SPEC-002 §7.3, anti-oráculo): ERASED ⇒ 401 genérico, IDÊNTICO ao de
            // senha errada. Nunca reusar GloballyBlockedException (403 distinguiria erased de
            // bloqueado). Nenhum literal novo em LoginFailureReason: a falha é registrada como
            // INVALID_CREDENTIALS, exatamente como a credencial inválida.
            if (user.getGlobalStatus() == UserStatus.ERASED) {
                // Mesmos efeitos da credencial inválida (inclusive o contador de falhas):
                // nenhum oráculo por lockout ao sondar repetidamente um titular erased.
                loginAttemptService.recordFailure(normalized);
                logAuthFailure(LoginFailureReason.INVALID_CREDENTIALS, companyId);
                throw new InvalidCredentialsException();
            }
            if (!authenticationProvider.matches(rawPassword, userEntity.getPasswordHash())) {
                loginAttemptService.recordFailure(normalized);
                logAuthFailure(LoginFailureReason.INVALID_CREDENTIALS, companyId);
                throw new InvalidCredentialsException();
            }
            CompanyUser companyUser = null;
            List<Role> roles;
            if (companyId != null) {
                CompanyUser resolved = resolveCompanyUser(userEntity.getId(), companyId);
                if (resolved.getStatus() != CompanyUserStatus.ACTIVE) {
                    logAuthFailure(LoginFailureReason.MEMBERSHIP_NOT_ACTIVE, companyId);
                    throw new TenantBlockedException();
                }
                companyUser = resolved;
                roles = loadRoles(companyUser.getId());
            } else {
                GlobalLoginResolution resolution = resolveLoginWithoutCompany(userEntity.getId());
                companyUser = resolution.companyUser();
                roles = resolution.roles();
            }
            loginAttemptService.reset(normalized);
            String token = jwtProvider.generateToken(user, companyUser, roles);
            List<String> roleCodes = roles.stream().map(Role::getCode).toList();
            UUID tokenCompanyId = companyUser != null ? companyUser.getCompanyId() : null;
            log.info("Login success userId={} companyId={}", user.getId(), tokenCompanyId);
            return new LoginToken(token, "Bearer", 900L, user.getId(), tokenCompanyId, roleCodes);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Authentication failed", e);
        }
    }

    /**
     * Emits exactly one security event per rejected login, in the same class that already emits the
     * success line - single source. Only the enumerated reason and the already-resolved
     * {@code companyId} are disclosed: never the e-mail (nor its local part), the raw password, the
     * hash, the token, a user id or any unsanitized input, so the audit trail cannot become the
     * leak (anti log-injection, {@code security-standard.md} §3.1.16).
     */
    private void logAuthFailure(LoginFailureReason reason, UUID companyId) {
        log.warn("auth_failure reason={} companyId={}", reason, companyId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public LoginToken changePassword(UUID userId, UUID companyId, String oldPassword, String newPassword,
                                     String confirmPassword, String currentRawToken, String clientIp) throws BaseException {
        try {
            if (userId == null) {
                throw new DomainException("Authentication required");
            }
            String rateKey = "change-password:" + userId;
            if (!rateLimiter.tryAcquireByToken(rateKey)) {
                throw new TooManyRequestsException("Too many password change attempts", 60);
            }
            UserEntity userEntity = userRepository.findById(userId)
                    .orElseThrow(() -> new UserNotFoundException("User not found"));
            CompanyUserEntity membershipEntity = null;
            if (companyId != null) {
                membershipEntity = companyUserRepository.findByCompanyIdAndUserId(companyId, userId)
                        .orElseThrow(() -> new TenantAccessDeniedException("No membership in company"));
                if (membershipEntity.getStatus() != CompanyUserStatus.ACTIVE) {
                    throw new UserInactiveException();
                }
            }
            if (oldPassword == null || oldPassword.isBlank()) {
                throw new DomainException("Current password is required");
            }
            if (!authenticationProvider.matches(oldPassword, userEntity.getPasswordHash())) {
                throw new InvalidCredentialsException("Current password is incorrect");
            }
            if (confirmPassword != null && !newPassword.equals(confirmPassword)) {
                throw new DomainException("Password confirmation does not match");
            }
            PasswordPolicy.requireCompliant(newPassword);
            if (authenticationProvider.matches(newPassword, userEntity.getPasswordHash())) {
                throw new DomainException("New password must differ from current password");
            }
            userEntity.setPasswordHash(authenticationProvider.hash(newPassword));
            userRepository.update(userEntity);
            CompanyUser companyUser = null;
            if (membershipEntity != null) {
                membershipEntity.setMustChangePassword(false);
                companyUserRepository.update(membershipEntity);
                companyUser = CompanyUserDomainMapper.of().toDomain(membershipEntity);
            }
            if (currentRawToken != null && !currentRawToken.isBlank()) {
                try {
                    jwtProvider.revokeToken(currentRawToken);
                } catch (Exception e) {
                    log.debug("Failed to revoke previous token: {}", e.getMessage());
                }
            }
            // COV-004: only change-password is audited; login/logout record nothing (named
            // exceptions of ADR-002 section 3.2). No password/token ever enters the draft.
            // Batch 5.1: per-operation nonce (2nd password change on the same user must not
            // collide) and NO companyId override -- change-password is not registration/
            // onboarding, so the recorder resolves companyId from CompanyContext.
            auditRecorder.record(new AuditEventDraft(
                    AuditAction.PASSWORD_CHANGED, "USER", userId, AuditOutcome.SUCCESS,
                    UUID.randomUUID(), "password-changed:" + userId + ":" + UUID.randomUUID(),
                    "password-changed", "{}", null));
            List<Role> roles = companyUser != null
                    ? loadRoles(companyUser.getId())
                    : loadAggregatedRoles(companyUserRepository.findByUserId(userId));
            User user = UserDomainMapper.of().toDomain(userEntity);
            String token = jwtProvider.generateToken(user, companyUser, roles);
            List<String> roleCodes = roles.stream().map(Role::getCode).toList();
            log.info("Password changed userId={} companyId={}", userId, companyId);
            return new LoginToken(token, "Bearer", 900L, userId, companyId, roleCodes);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Password change failed: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public CurrentUser me(UUID userId, UUID companyId) throws BaseException {
        try {
            if (userId == null) {
                throw new DomainException("Authentication required");
            }
            UserEntity userEntity = userRepository.findById(userId)
                    .orElseThrow(() -> new UserNotFoundException("User not found"));
            if (companyId == null) {
                List<Role> roles = loadAggregatedRoles(companyUserRepository.findByUserId(userId));
                List<String> roleCodes = roles.stream().map(Role::getCode).toList();
                return new CurrentUser(userEntity.getId(), userEntity.getEmail(), userEntity.getName(),
                        null, false, roleCodes);
            }
            CompanyUserEntity membershipEntity = companyUserRepository.findByCompanyIdAndUserId(companyId, userId)
                    .orElseThrow(() -> new TenantAccessDeniedException("No membership in company"));
            List<Role> roles = loadRoles(membershipEntity.getId());
            List<String> roleCodes = roles.stream().map(Role::getCode).toList();
            return new CurrentUser(userEntity.getId(), userEntity.getEmail(), userEntity.getName(),
                    companyId, membershipEntity.isMustChangePassword(), roleCodes);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to load current user: " + e.getMessage(), e);
        }
    }

    private CompanyUser resolveCompanyUser(UUID userId, UUID companyId) {        if (companyId != null) {
            Optional<CompanyUserEntity> opt = companyUserRepository.findByCompanyIdAndUserId(companyId, userId);
            if (opt.isEmpty()) {
                throw new TenantAccessDeniedException("No membership in company: " + companyId);
            }
            return CompanyUserDomainMapper.of().toDomain(opt.get());
        }
        throw new TenantRequiredException();
    }

    private List<Role> loadRoles(UUID companyUserId) {
        List<UUID> roleIds = companyUserRoleRepository.findByCompanyUserId(companyUserId).stream()
                .map(link -> link.getRoleId())
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return roleRepository.findByIds(roleIds).stream()
                .map(roleEntity -> RoleDomainMapper.of().toDomain(roleEntity))
                .toList();
    }

    /**
     * Login without companyId. Branch by ACTIVE membership count, AFTER password check:
     * - PLATFORM_ADMIN in any ACTIVE membership → global 200 (companyUser null), preserved.
     * - exactly 1 ACTIVE membership → direct 200 with tenant JWT.
     * - N &gt; 1 ACTIVE → 300 TenantRequiredException carrying own CompanyOption list.
     * - 0 ACTIVE → generic 403 (same message for none vs only-inactive, anti-enumeration).
     */
    private record GlobalLoginResolution(CompanyUser companyUser, List<Role> roles) {
    }

    private GlobalLoginResolution resolveLoginWithoutCompany(UUID userId) {
        List<CompanyUserEntity> memberships = companyUserRepository.findByUserId(userId);
        List<CompanyUserEntity> active = memberships.stream()
                .filter(membership -> membership.getStatus() == CompanyUserStatus.ACTIVE)
                .toList();
        List<Role> aggregated = loadAggregatedRoles(active);
        List<Role> platformRoles = aggregated.stream()
                .filter(role -> role.getCode() != null && role.getCode().startsWith("PLATFORM_"))
                .toList();
        boolean platformAdmin = platformRoles.stream().anyMatch(role -> "PLATFORM_ADMIN".equals(role.getCode()));
        if (platformAdmin) {
            return new GlobalLoginResolution(null, platformRoles);
        }
        if (active.size() == 1) {
            CompanyUser single = CompanyUserDomainMapper.of().toDomain(active.get(0));
            return new GlobalLoginResolution(single, loadRoles(single.getId()));
        }
        if (active.size() > 1) {
            List<CompanyOption> options = active.stream()
                    .map(membership -> CompanyOption.of(membership.getCompanyId(), membership.getStatus()))
                    .toList();
            throw new TenantRequiredException(options);
        }
        throw new TenantAccessDeniedException("No active membership for user");
    }

    private List<Role> loadAggregatedRoles(List<CompanyUserEntity> memberships) {
        List<UUID> roleIds = new ArrayList<>();
        for (CompanyUserEntity membership : memberships) {
            for (UUID roleId : companyUserRoleRepository.findByCompanyUserId(membership.getId()).stream()
                    .map(link -> link.getRoleId())
                    .filter(id -> id != null)
                    .distinct()
                    .toList()) {
                if (!roleIds.contains(roleId)) {
                    roleIds.add(roleId);
                }
            }
        }
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return roleRepository.findByIds(roleIds).stream()
                .map(roleEntity -> RoleDomainMapper.of().toDomain(roleEntity))
                .toList();
    }
}
