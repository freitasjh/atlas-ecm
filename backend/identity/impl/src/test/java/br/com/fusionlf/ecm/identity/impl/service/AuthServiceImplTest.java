package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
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
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@ExtendWith(OutputCaptureExtension.class)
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

    @Mock
    private AuditRecorder auditRecorder;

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
    void whenLogin_thenReturnToken(CapturedOutput output) {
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

        // T-03: the success path keeps its own line and does not start emitting a failure line,
        // and the issued token never reaches the log.
        assertThat(output.getOut()).contains("Login success userId=" + userId);
        assertThat(output.getOut()).doesNotContain("auth_failure");
        assertThat(output.getOut()).doesNotContain("jwt-token");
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
                .isInstanceOf(InvalidCredentialsException.class)
                .as("the wire message is the fixed literal; no internal text and no input enters it")
                .hasMessage("Invalid email or password")
                .hasMessageNotContaining("Login failed")
                .hasMessageNotContaining("Exception");
        verify(loginAttemptService).recordFailure("u@example.com");
    }

    @Test
    void whenLogin_thenKeepUnexpectedCauseAttachedAndGenericMessageForTheClient() {
        RuntimeException internal = new RuntimeException("SQLSTATE 42P01: relation \"app_user\" does not exist");
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doThrow(internal).when(userRepository).findByEmailLower("u@example.com");

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", UUID.randomUUID(), "1.2.3.4"))
                .isInstanceOf(DomainException.class)
                .as("the client gets a generic sentence, never the infrastructure detail")
                .hasMessage("Authentication failed")
                .hasMessageNotContaining("SQLSTATE")
                .hasMessageNotContaining("app_user")
                .satisfies(ex -> assertThat(ex.getCause())
                        .as("A-06: the cause stays attached to the exception object, so the internal "
                                + "detail is preserved *instead of* being echoed to the client. It is "
                                + "preserved and discarded: no component on this path writes it to a "
                                + "log - GlobalExceptionHandler.handleBase does not log and is the only "
                                + "advice in the backend (declared limit, not fixed in this cycle)")
                        .isSameAs(internal));
    }

    @Test
    void whenCredentialFails_thenUnknownEmailAndWrongPasswordAreIndistinguishable() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked(any());
        doReturn(Optional.empty()).when(userRepository).findByEmailLower("missing@example.com");

        Throwable missing = catchThrowable(
                () -> service.login("missing@example.com", "Secret123", companyId, "1.2.3.4"));

        doReturn(Optional.of(activeUser(userId))).when(userRepository).findByEmailLower("u@example.com");
        doReturn(false).when(authenticationProvider).matches("Secret123", "$2a$10$hash");

        Throwable wrongPassword = catchThrowable(
                () -> service.login("u@example.com", "Secret123", companyId, "1.2.3.4"));

        assertThat(missing.getClass()).isEqualTo(wrongPassword.getClass());
        assertThat(missing.getMessage()).isEqualTo(wrongPassword.getMessage());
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
    void whenLogin_thenErasedReturnsGenericInvalidCredentials401(CapturedOutput output) {
        // C-11 / LG-005 (SPEC-002 §7.3): erased must NEVER be reported as globally blocked
        // (403 would distinguish it from a locked account) and must never reach matches().
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        user.setGlobalStatus(UserStatus.ERASED);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", UUID.randomUUID(), "1.2.3.4"))
                .isInstanceOf(InvalidCredentialsException.class)
                .isNotInstanceOf(GloballyBlockedException.class)
                .hasMessage("Invalid email or password")
                .satisfies(ex -> assertThat(((InvalidCredentialsException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));

        verify(authenticationProvider, never()).matches(any(), any());
        verify(loginAttemptService).recordFailure("u@example.com");
        verify(companyUserRepository, never()).findByCompanyIdAndUserId(any(), any());
        verify(companyUserRepository, never()).findByUserId(any());
        assertThat(output.getOut()).contains("auth_failure reason=INVALID_CREDENTIALS");
        assertThat(output.getOut()).doesNotContain("ERASED");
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
                .isInstanceOf(TenantBlockedException.class)
                .as("the internal membership status enum must never reach the client message")
                .hasMessage("User blocked in this tenant")
                .hasMessageNotContaining("Membership status")
                .hasMessageNotContaining("BLOCKED")
                .satisfies(ex -> assertThat(ex.getCause()).isNull());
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
                .isInstanceOf(TenantAccessDeniedException.class)
                .as("A-03: pinned to the real message. Its only dynamic part is the requested "
                        + "companyId - the caller's own input echoed back, not verified membership - "
                        + "so the value *can* appear here and the assertion *can* fail")
                .hasMessage("No membership in company: " + companyId);
    }

    @Test
    void whenLoginWithoutCompanyId_asPlatformAdmin_thenReturnGlobalToken() {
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
        role.setCode("PLATFORM_ADMIN");
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(List.of(membership)).when(companyUserRepository).findByUserId(userId);
        doReturn(List.of(link)).when(companyUserRoleRepository).findByCompanyUserId(membership.getId());
        doReturn(List.of(role)).when(roleRepository).findByIds(List.of(roleId));
        doReturn("jwt-global").when(jwtProvider).generateToken(any(), any(), any());

        LoginToken result = service.login("u@example.com", "Secret123", null, "1.2.3.4");

        assertThat(result.accessToken()).isEqualTo("jwt-global");
        assertThat(result.companyId()).isNull();
        assertThat(result.roles()).containsExactly("PLATFORM_ADMIN");
        verify(loginAttemptService).reset("u@example.com");
    }

    @Test
    void whenLoginWithoutCompanyId_asPlatformAdminWithTenantRoles_thenOnlyPlatformRoles() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        CompanyUserEntity membership = activeMembership(companyId, userId);
        UUID platformRoleId = UUID.randomUUID();
        UUID companyRoleId = UUID.randomUUID();
        CompanyUserRoleEntity platformLink = new CompanyUserRoleEntity();
        platformLink.setCompanyUserId(membership.getId());
        platformLink.setRoleId(platformRoleId);
        CompanyUserRoleEntity companyLink = new CompanyUserRoleEntity();
        companyLink.setCompanyUserId(membership.getId());
        companyLink.setRoleId(companyRoleId);
        RoleEntity platformRole = new RoleEntity();
        platformRole.setId(platformRoleId);
        platformRole.setCode("PLATFORM_ADMIN");
        RoleEntity companyRole = new RoleEntity();
        companyRole.setId(companyRoleId);
        companyRole.setCode("COMPANY_ADMIN");
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(List.of(membership)).when(companyUserRepository).findByUserId(userId);
        doReturn(List.of(platformLink, companyLink))
                .when(companyUserRoleRepository).findByCompanyUserId(membership.getId());
        doReturn(List.of(platformRole, companyRole)).when(roleRepository)
                .findByIds(List.of(platformRoleId, companyRoleId));
        doReturn("jwt-global").when(jwtProvider).generateToken(any(), any(), any());

        LoginToken result = service.login("u@example.com", "Secret123", null, "1.2.3.4");

        assertThat(result.companyId()).isNull();
        assertThat(result.roles()).containsExactly("PLATFORM_ADMIN");
        assertThat(result.roles()).doesNotContain("COMPANY_ADMIN");
    }

    @Test
    void whenLoginWithoutCompanyId_withSingleActiveMembership_thenReturnDirectToken() {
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
        doReturn(List.of(membership)).when(companyUserRepository).findByUserId(userId);
        doReturn(List.of(link)).when(companyUserRoleRepository).findByCompanyUserId(membership.getId());
        doReturn(List.of(role)).when(roleRepository).findByIds(List.of(roleId));
        doReturn("jwt-direct").when(jwtProvider).generateToken(any(), any(), any());

        LoginToken result = service.login("u@example.com", "Secret123", null, "1.2.3.4");

        assertThat(result.accessToken()).isEqualTo("jwt-direct");
        assertThat(result.companyId()).isEqualTo(companyId);
        assertThat(result.roles()).containsExactly("COMPANY_ADMIN");
        verify(loginAttemptService).reset("u@example.com");
    }

    @Test
    void whenLoginWithoutCompanyId_withTwoActiveMemberships_thenThrowTenantRequiredWithCompanies() {
        UUID userId = UUID.randomUUID();
        UUID companyA = UUID.randomUUID();
        UUID companyB = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        CompanyUserEntity membershipA = activeMembership(companyA, userId);
        CompanyUserEntity membershipB = activeMembership(companyB, userId);
        CompanyUserRoleEntity link = new CompanyUserRoleEntity();
        UUID roleId = UUID.randomUUID();
        link.setCompanyUserId(membershipA.getId());
        link.setRoleId(roleId);
        RoleEntity role = new RoleEntity();
        role.setId(roleId);
        role.setCode("COMPANY_ADMIN");
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(List.of(membershipA, membershipB)).when(companyUserRepository).findByUserId(userId);
        doReturn(List.of(link)).when(companyUserRoleRepository).findByCompanyUserId(membershipA.getId());
        doReturn(List.of()).when(companyUserRoleRepository).findByCompanyUserId(membershipB.getId());
        doReturn(List.of(role)).when(roleRepository).findByIds(List.of(roleId));

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", null, "1.2.3.4"))
                .isInstanceOf(TenantRequiredException.class)
                .satisfies(ex -> {
                    TenantRequiredException tenantRequired = (TenantRequiredException) ex;
                    assertThat(tenantRequired.getCompanies())
                            .extracting(option -> option.getId())
                            .containsExactlyInAnyOrder(companyA, companyB);
                });
    }

    @Test
    void whenLoginWithoutCompanyId_withoutMemberships_thenThrowAccessDenied() {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(List.of()).when(companyUserRepository).findByUserId(userId);

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", null, "1.2.3.4"))
                .isInstanceOf(TenantAccessDeniedException.class);
    }

    @Test
    void whenLoginWithoutCompanyId_withBlockedPlatformMembership_thenThrowAccessDenied() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        CompanyUserEntity membership = activeMembership(companyId, userId);
        membership.setStatus(CompanyUserStatus.BLOCKED);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(List.of(membership)).when(companyUserRepository).findByUserId(userId);

        assertThatThrownBy(() -> service.login("u@example.com", "Secret123", null, "1.2.3.4"))
                .isInstanceOf(TenantAccessDeniedException.class);
    }

    @Test
    void whenLoginWithoutCompanyId_asPlatformAdminWithTwoMemberships_thenReturnGlobalToken() {
        UUID userId = UUID.randomUUID();
        CompanyUserEntity membershipA = activeMembership(UUID.randomUUID(), userId);
        CompanyUserEntity membershipB = activeMembership(UUID.randomUUID(), userId);
        UserEntity user = activeUser(userId);
        CompanyUserRoleEntity link = new CompanyUserRoleEntity();
        UUID roleId = UUID.randomUUID();
        link.setCompanyUserId(membershipA.getId());
        link.setRoleId(roleId);
        RoleEntity role = new RoleEntity();
        role.setId(roleId);
        role.setCode("PLATFORM_ADMIN");
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(user)).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(List.of(membershipA, membershipB)).when(companyUserRepository).findByUserId(userId);
        doReturn(List.of(link)).when(companyUserRoleRepository).findByCompanyUserId(membershipA.getId());
        doReturn(List.of()).when(companyUserRoleRepository).findByCompanyUserId(membershipB.getId());
        doReturn(List.of(role)).when(roleRepository).findByIds(List.of(roleId));
        doReturn("jwt-global").when(jwtProvider).generateToken(any(), any(), any());

        LoginToken result = service.login("u@example.com", "Secret123", null, "1.2.3.4");

        assertThat(result.accessToken()).isEqualTo("jwt-global");
        assertThat(result.companyId()).isNull();
        assertThat(result.roles()).containsExactly("PLATFORM_ADMIN");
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

    // COV-004 named exception: login records 0 global audit events this wave.

    @Test
    void whenLoginAudit_thenRecordsNothing() {
        UUID userId = UUID.randomUUID(); UUID companyId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(activeUser(userId))).when(userRepository).findByEmailLower("u@example.com");
        doReturn(true).when(authenticationProvider).matches("Secret123", "$2a$10$hash");
        doReturn(Optional.of(activeMembership(companyId, userId))).when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(List.of()).when(companyUserRoleRepository).findByCompanyUserId(any());
        doReturn("jwt-token").when(jwtProvider).generateToken(any(), any(), any());

        service.login("u@example.com", "Secret123", companyId, "1.2.3.4");

        verify(auditRecorder, org.mockito.Mockito.never()).record(any(AuditEventDraft.class));
    }

    @Test
    void whenLoginFailsAudit_thenRecordsNothing() {
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked("u@example.com");
        doReturn(Optional.of(activeUser(UUID.randomUUID()))).when(userRepository).findByEmailLower("u@example.com");
        doReturn(false).when(authenticationProvider).matches(any(), any());

        assertThatThrownBy(() -> service.login("u@example.com", "wrong", UUID.randomUUID(), "1.2.3.4"))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(auditRecorder, org.mockito.Mockito.never()).record(any(AuditEventDraft.class));
    }

}
