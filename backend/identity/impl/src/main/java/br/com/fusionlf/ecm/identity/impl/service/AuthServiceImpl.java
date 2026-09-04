package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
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

import java.util.List;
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

    public AuthServiceImpl(UserRepository userRepository,
                           CompanyUserRepository companyUserRepository,
                           CompanyUserRoleRepository companyUserRoleRepository,
                           RoleRepository roleRepository,
                           AuthenticationProvider authenticationProvider,
                           JwtProvider jwtProvider,
                           LoginAttemptService loginAttemptService,
                           RateLimiter rateLimiter) {
        this.userRepository = userRepository;
        this.companyUserRepository = companyUserRepository;
        this.companyUserRoleRepository = companyUserRoleRepository;
        this.roleRepository = roleRepository;
        this.authenticationProvider = authenticationProvider;
        this.jwtProvider = jwtProvider;
        this.loginAttemptService = loginAttemptService;
        this.rateLimiter = rateLimiter;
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
                throw new TooManyRequestsException("Too many login attempts", 60);
            }
            if (loginAttemptService.isLocked(normalized)) {
                throw new AccountLockedException(LOCK_RETRY_AFTER_SECONDS);
            }
            Optional<UserEntity> userOpt = userRepository.findByEmailLower(normalized);
            if (userOpt.isEmpty()) {
                loginAttemptService.recordFailure(normalized);
                throw new InvalidCredentialsException();
            }
            UserEntity userEntity = userOpt.get();
            User user = UserDomainMapper.of().toDomain(userEntity);
            if (user.getGlobalStatus() == UserStatus.BLOCKED_GLOBAL) {
                throw new GloballyBlockedException();
            }
            if (!authenticationProvider.matches(rawPassword, userEntity.getPasswordHash())) {
                loginAttemptService.recordFailure(normalized);
                throw new InvalidCredentialsException();
            }
            CompanyUser companyUser = resolveCompanyUser(userEntity.getId(), companyId);
            if (companyUser.getStatus() != CompanyUserStatus.ACTIVE) {
                throw new TenantBlockedException("Membership status: " + companyUser.getStatus());
            }
            List<UUID> roleIds = companyUserRoleRepository.findByCompanyUserId(companyUser.getId()).stream()
                    .map(link -> link.getRoleId())
                    .filter(id -> id != null)
                    .distinct()
                    .toList();
            List<Role> roles = roleIds.isEmpty() ? List.of()
                    : roleRepository.findByIds(roleIds).stream()
                    .map(roleEntity -> RoleDomainMapper.of().toDomain(roleEntity))
                    .toList();
            loginAttemptService.reset(normalized);
            String token = jwtProvider.generateToken(user, companyUser, roles);
            List<String> roleCodes = roles.stream().map(Role::getCode).toList();
            log.info("Login success userId={} companyId={}", user.getId(), companyUser.getCompanyId());
            return new LoginToken(token, "Bearer", 900L, user.getId(), companyUser.getCompanyId(), roleCodes);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Login failed: " + e.getMessage(), e);
        }
    }

    private CompanyUser resolveCompanyUser(UUID userId, UUID companyId) {
        if (companyId != null) {
            Optional<CompanyUserEntity> opt = companyUserRepository.findByCompanyIdAndUserId(companyId, userId);
            if (opt.isEmpty()) {
                throw new TenantAccessDeniedException("No membership in company: " + companyId);
            }
            return CompanyUserDomainMapper.of().toDomain(opt.get());
        }
        throw new TenantRequiredException();
    }
}
