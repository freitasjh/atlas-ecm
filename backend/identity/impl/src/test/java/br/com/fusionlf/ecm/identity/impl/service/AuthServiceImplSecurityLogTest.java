package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.identity.api.exception.AccountLockedException;
import br.com.fusionlf.ecm.identity.api.exception.GloballyBlockedException;
import br.com.fusionlf.ecm.identity.api.exception.InvalidCredentialsException;
import br.com.fusionlf.ecm.identity.api.exception.TenantBlockedException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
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

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;

/**
 * BUG-01 (D-13) / T-01 + T-02: every login failure emits exactly one security event, with a
 * machine enumerated reason, and never any PII or secret.
 *
 * <p>T-01 asserts the positive half (one line per reason, the reason named); T-02 asserts the
 * negative half (the captured output carries no e-mail, no raw password, no token, no
 * {@code password} word and no {@code Login failed} literal). A security log that becomes the
 * leak is a rejection, not an approval - both halves are required.</p>
 */
@ExtendWith(MockitoExtension.class)
@ExtendWith(OutputCaptureExtension.class)
class AuthServiceImplSecurityLogTest {

    private static final String SECURITY_MARKER = "auth_failure";
    private static final String EMAIL = "leaky.member@example.invalid";
    private static final String EMAIL_LOCAL_PART = "leaky";
    private static final String RAW_PASSWORD = "Sup3rSecret!";
    private static final String TOKEN_SENTINEL = "sentinel-jwt-token";
    private static final String CLIENT_IP = "1.2.3.4";
    private static final String HASH = "$2a$10$hash";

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

    private UserEntity user(UUID id, UserStatus status) {
        UserEntity entity = new UserEntity();
        entity.setId(id);
        entity.setEmail(EMAIL);
        entity.setName("Leaky Member");
        entity.setPasswordHash(HASH);
        entity.setGlobalStatus(status);
        return entity;
    }

    private CompanyUserEntity membership(UUID companyId, UUID userId, CompanyUserStatus status) {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setUserId(userId);
        entity.setStatus(status);
        return entity;
    }

    /** Number of security events emitted, so "exactly one line per reason" is countable. */
    private long securityLines(CapturedOutput output) {
        return output.getOut().lines().filter(line -> line.contains(SECURITY_MARKER)).count();
    }

    @Test
    void whenLoginWithUnknownEmail_thenEmitSingleInvalidCredentialsLine(CapturedOutput output) {
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked(EMAIL);
        doReturn(Optional.empty()).when(userRepository).findByEmailLower(EMAIL);

        assertThatThrownBy(() -> service.login(EMAIL, RAW_PASSWORD, UUID.randomUUID(), CLIENT_IP))
                .isInstanceOf(InvalidCredentialsException.class);

        assertThat(securityLines(output)).isEqualTo(1);
        assertThat(output.getOut()).contains(SECURITY_MARKER + " reason=INVALID_CREDENTIALS");
    }

    @Test
    void whenLoginWithWrongPassword_thenEmitSingleInvalidCredentialsLine(CapturedOutput output) {
        UUID userId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked(EMAIL);
        doReturn(Optional.of(user(userId, UserStatus.ACTIVE))).when(userRepository).findByEmailLower(EMAIL);
        doReturn(false).when(authenticationProvider).matches(RAW_PASSWORD, HASH);

        assertThatThrownBy(() -> service.login(EMAIL, RAW_PASSWORD, UUID.randomUUID(), CLIENT_IP))
                .isInstanceOf(InvalidCredentialsException.class);

        assertThat(securityLines(output)).isEqualTo(1);
        assertThat(output.getOut()).contains(SECURITY_MARKER + " reason=INVALID_CREDENTIALS");
    }

    @Test
    void whenLoginWithLockedAccount_thenEmitSingleAccountLockedLine(CapturedOutput output) {
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(true).when(loginAttemptService).isLocked(EMAIL);

        assertThatThrownBy(() -> service.login(EMAIL, RAW_PASSWORD, UUID.randomUUID(), CLIENT_IP))
                .isInstanceOf(AccountLockedException.class);

        assertThat(securityLines(output)).isEqualTo(1);
        assertThat(output.getOut()).contains(SECURITY_MARKER + " reason=ACCOUNT_LOCKED");
    }

    @Test
    void whenLoginIsRateLimited_thenEmitSingleRateLimitedLine(CapturedOutput output) {
        doReturn(false).when(rateLimiter).tryAcquireByIp(any());

        assertThatThrownBy(() -> service.login(EMAIL, RAW_PASSWORD, UUID.randomUUID(), CLIENT_IP))
                .isInstanceOf(TooManyRequestsException.class);

        assertThat(securityLines(output)).isEqualTo(1);
        assertThat(output.getOut()).contains(SECURITY_MARKER + " reason=RATE_LIMITED");
    }

    @Test
    void whenMembershipIsNotActive_thenEmitSingleMembershipNotActiveLine(CapturedOutput output) {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked(EMAIL);
        doReturn(Optional.of(user(userId, UserStatus.ACTIVE))).when(userRepository).findByEmailLower(EMAIL);
        doReturn(true).when(authenticationProvider).matches(RAW_PASSWORD, HASH);
        doReturn(Optional.of(membership(companyId, userId, CompanyUserStatus.BLOCKED)))
                .when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);

        assertThatThrownBy(() -> service.login(EMAIL, RAW_PASSWORD, companyId, CLIENT_IP))
                .isInstanceOf(TenantBlockedException.class);

        assertThat(securityLines(output)).isEqualTo(1);
        assertThat(output.getOut()).contains(SECURITY_MARKER + " reason=MEMBERSHIP_NOT_ACTIVE");
    }

    @Test
    void whenUserIsGloballyBlocked_thenEmitSingleBlockedGlobalLine(CapturedOutput output) {
        UUID userId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked(EMAIL);
        doReturn(Optional.of(user(userId, UserStatus.BLOCKED_GLOBAL)))
                .when(userRepository).findByEmailLower(EMAIL);

        assertThatThrownBy(() -> service.login(EMAIL, RAW_PASSWORD, UUID.randomUUID(), CLIENT_IP))
                .isInstanceOf(GloballyBlockedException.class);

        assertThat(securityLines(output)).isEqualTo(1);
        assertThat(output.getOut()).contains(SECURITY_MARKER + " reason=BLOCKED_GLOBAL");
    }

    @Test
    void whenLoginFailsAndSucceeds_thenSecurityLogCarriesNoPiiAndNoSecret(CapturedOutput output) throws Exception {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(false).when(loginAttemptService).isLocked(EMAIL);
        doReturn(Optional.of(user(userId, UserStatus.ACTIVE))).when(userRepository).findByEmailLower(EMAIL);
        // First `matches` call is the failing login (false); the second is the successful login
        // (true) that issues TOKEN_SENTINEL - see below.
        doReturn(false, true).when(authenticationProvider).matches(RAW_PASSWORD, HASH);

        assertThatThrownBy(() -> service.login(EMAIL, RAW_PASSWORD, UUID.randomUUID(), CLIENT_IP))
                .isInstanceOf(InvalidCredentialsException.class);

        assertThat(securityLines(output)).isEqualTo(1);

        // S-02 fix: the sentinel must exist *at runtime* for the negative assertion below to be
        // falsifiable. This successful login really hands TOKEN_SENTINEL out, so any log line that
        // echoed the issued token would turn `doesNotContain(TOKEN_SENTINEL)` red. (Asserting the
        // absence of a token the failure path never generates could not fail - that was the
        // tautology this replaces.)
        doReturn(Optional.of(membership(companyId, userId, CompanyUserStatus.ACTIVE)))
                .when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(TOKEN_SENTINEL).when(jwtProvider).generateToken(any(), any(), any());

        LoginToken issued = service.login(EMAIL, RAW_PASSWORD, companyId, CLIENT_IP);

        assertThat(issued.accessToken()).isEqualTo(TOKEN_SENTINEL);
        assertThat(securityLines(output)).isEqualTo(1);

        assertThat(output.getOut())
                .as("the captured output must never carry the input identity, the secret or the "
                        + "issued token - including the success line, which does hold the token")
                .doesNotContain(EMAIL)
                .doesNotContain(EMAIL_LOCAL_PART)
                .doesNotContain(RAW_PASSWORD)
                .doesNotContain(TOKEN_SENTINEL)
                .doesNotContainIgnoringCase("password")
                .doesNotContainIgnoringCase("login failed");
    }
}
