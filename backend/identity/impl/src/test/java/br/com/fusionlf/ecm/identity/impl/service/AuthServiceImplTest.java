package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.AccountLockedException;
import br.com.fusionlf.ecm.identity.api.exception.GloballyBlockedException;
import br.com.fusionlf.ecm.identity.api.exception.InvalidCredentialsException;
import br.com.fusionlf.ecm.identity.api.exception.TenantAccessDeniedException;
import br.com.fusionlf.ecm.identity.api.exception.TenantBlockedException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.RoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.infra.jwt.JwtProvider;
import br.com.fusionlf.ecm.identity.impl.infra.security.LoginAttemptService;
import br.com.fusionlf.ecm.identity.impl.infra.security.RateLimiter;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.RoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CompanyUserRepository companyUserRepository;

    @Mock
    private CompanyUserRoleRepository companyUserRoleRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private AuthenticationProvider authenticationProvider;

    @Mock
    private JwtProvider jwtProvider;

    @Mock
    private LoginAttemptService loginAttemptService;

    @Mock
    private RateLimiter rateLimiter;

    @InjectMocks
    private AuthServiceImpl service;

    private UserEntity activeUser(UUID id) {
        UserEntity entity = new UserEntity();
        entity.setId(id);
        entity.setEmail("u@example.com");
        entity.setName("User");
        entity.setPasswordHash("$2a$10$hash");
        entity.setGlobalStatus(UserStatus.ACTIVE);
        return entity;
    }

    private CompanyUserEntity activeMembership(UUID companyId, UUID userId) {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setUserId(userId);
        entity.setStatus(CompanyUserStatus.ACTIVE);
        return entity;
    }

    @Test
    void whenLogin_thenReturnToken() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        CompanyUserEntity membership = activeMembership(companyId, userId);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(Optional.of(membership)).when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(List.of()).when(companyUserRoleRepository).findByCompanyUserId(any());
        doReturn("jwt-token").when(jwtProvider).generateToken(any(), any(), any());

        LoginToken result = service.login("U@Example.com", "Secret123", companyId, "1.2.3.4");

        assertThat(result.accessToken()).isEqualTo("jwt-token");
        assertThat(result.tokenType()).isEqualTo("Bearer");
        assertThat(result.companyId()).isEqualTo(companyId);
        verify(loginAttemptService).reset("u@example.com");
    }

    @Test
    void whenLogin_thenThrowWhenWrongPassword() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(false).when(authenticationProvider).matches("wrong", "$2a$10$hash");

        assertThatThrownBy(() -> service.login("u@example.com", "wrong", companyId, "1.2.3.4"))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(loginAttemptService).recordFailure("u@example.com");
    }

    @Test
    void whenLogin_thenThrowWhenLocked() {
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(true).when(loginAttemptService).isLocked("u@example.com");

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", UUID.randomUUID(), "1.2.3.4"))
                .isInstanceOf(AccountLockedException.class);
    }

    @Test
    void whenLogin_thenThrowWhenRateLimited() {
        doReturn(false).when(rateLimiter).tryAcquireByIp(any());

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", UUID.randomUUID(), "1.2.3.4"))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void whenLogin_thenThrowWhenGloballyBlocked() {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        user.setGlobalStatus(UserStatus.BLOCKED_GLOBAL);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", UUID.randomUUID(), "1.2.3.4"))
                .isInstanceOf(GloballyBlockedException.class);
    }

    @Test
    void whenLogin_thenThrowWhenTenantBlocked() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        CompanyUserEntity membership = activeMembership(companyId, userId);
        membership.setStatus(CompanyUserStatus.BLOCKED);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(Optional.of(membership)).when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", companyId, "1.2.3.4"))
                .isInstanceOf(TenantBlockedException.class);
    }

    @Test
    void whenLogin_thenThrowWhenNoMembership() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(Optional.empty()).when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", companyId, "1.2.3.4"))
                .isInstanceOf(TenantAccessDeniedException.class);
    }

    @Test
    void whenLogin_thenIncludeRoles() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        CompanyUserEntity membership = activeMembership(companyId, userId);
        CompanyUserRoleEntity link = new CompanyUserRoleEntity();
        UUID roleId = UUID.randomUUID();
        link.setCompanyUserId(membership.getId());
        link.setRoleId(roleId);
        RoleEntity role = new RoleEntity();
        role.setId(roleId);
        role.setCode("COMPANY_ADMIN");
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(Optional.of(membership)).when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(List.of(link)).when(companyUserRoleRepository).findByCompanyUserId(membership.getId());
        doReturn(List.of(role)).when(roleRepository).findByIds(List.of(roleId));
        doReturn("jwt").when(jwtProvider).generateToken(any(), any(), any());

        LoginToken result = service.login("u@example.com", "Secret123", companyId, "1.2.3.4");

        assertThat(result.roles()).containsExactly("COMPANY_ADMIN");
    }
}
