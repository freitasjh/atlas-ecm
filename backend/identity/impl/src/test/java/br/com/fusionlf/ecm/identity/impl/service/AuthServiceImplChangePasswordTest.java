package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.CurrentUser;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.InvalidCredentialsException;
import br.com.fusionlf.ecm.identity.api.exception.TenantAccessDeniedException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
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
import org.mockito.ArgumentCaptor;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplChangePasswordTest {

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

    private UserEntity user(UUID id) {
        UserEntity entity = new UserEntity();
        entity.setId(id);
        entity.setEmail("u@example.com");
        entity.setName("User");
        entity.setPasswordHash("$2a$10$oldhash");
        entity.setGlobalStatus(UserStatus.ACTIVE);
        return entity;
    }

    private CompanyUserEntity membership(UUID companyId, UUID userId, CompanyUserStatus status, boolean mcp) {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setUserId(userId);
        entity.setStatus(status);
        entity.setMustChangePassword(mcp);
        return entity;
    }

    private RoleEntity roleEntity(UUID id, String code) {
        RoleEntity entity = new RoleEntity();
        entity.setId(id);
        entity.setCode(code);
        return entity;
    }

    @Test
    void whenChangePassword_thenReturnNewTokenAndClearFlag() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserEntity userEntity = user(userId);
        CompanyUserEntity membership = membership(companyId, userId, CompanyUserStatus.ACTIVE, true);
        doReturn(true).when(rateLimiter).tryAcquireByToken(any());
        doReturn(Optional.of(userEntity)).when(userRepository).findById(userId);
        doReturn(Optional.of(membership)).when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(true).when(authenticationProvider).matches("Atlas@123", "$2a$10$oldhash");
        doReturn(false).when(authenticationProvider).matches("N3w@Pass9", "$2a$10$oldhash");
        doReturn("newhash").when(authenticationProvider).hash("N3w@Pass9");
        doReturn(membership).when(companyUserRepository).update(any(CompanyUserEntity.class));
        doReturn(userEntity).when(userRepository).update(any(UserEntity.class));
        doReturn(List.of()).when(companyUserRoleRepository).findByCompanyUserId(any());
        doReturn("new-jwt").when(jwtProvider).generateToken(any(), any(), any());

        LoginToken result = service.changePassword(userId, companyId, "Atlas@123", "N3w@Pass9", "N3w@Pass9", "old-raw", "1.2.3.4");

        assertThat(result.accessToken()).isEqualTo("new-jwt");
        ArgumentCaptor<UserEntity> userCaptor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).update(userCaptor.capture());
        assertThat(userCaptor.getValue().getPasswordHash()).isEqualTo("newhash");
        ArgumentCaptor<CompanyUserEntity> membershipCaptor = ArgumentCaptor.forClass(CompanyUserEntity.class);
        verify(companyUserRepository).update(membershipCaptor.capture());
        assertThat(membershipCaptor.getValue().isMustChangePassword()).isFalse();
        verify(jwtProvider).revokeToken("old-raw");
    }

    @Test
    void whenChangePassword_thenThrowWhenOldWrong() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByToken(any());
        doReturn(Optional.of(user(userId))).when(userRepository).findById(userId);
        doReturn(Optional.of(membership(companyId, userId, CompanyUserStatus.ACTIVE, true)))
                .when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(false).when(authenticationProvider).matches("wrong", "$2a$10$oldhash");

        assertThatThrownBy(() -> service.changePassword(userId, companyId, "wrong", "N3w@Pass9", "N3w@Pass9", "old-raw", "1.2.3.4"))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(userRepository, never()).update(any());
        verify(companyUserRepository, never()).update(any());
    }

    @Test
    void whenChangePassword_thenThrowWhenWeak() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByToken(any());
        doReturn(Optional.of(user(userId))).when(userRepository).findById(userId);
        doReturn(Optional.of(membership(companyId, userId, CompanyUserStatus.ACTIVE, true)))
                .when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(true).when(authenticationProvider).matches("Atlas@123", "$2a$10$oldhash");

        assertThatThrownBy(() -> service.changePassword(userId, companyId, "Atlas@123", "weak", "weak", "old-raw", "1.2.3.4"))
                .isInstanceOf(DomainException.class);
        verify(userRepository, never()).update(any());
    }

    @Test
    void whenChangePassword_thenThrowWhenConfirmMismatch() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByToken(any());
        doReturn(Optional.of(user(userId))).when(userRepository).findById(userId);
        doReturn(Optional.of(membership(companyId, userId, CompanyUserStatus.ACTIVE, true)))
                .when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(true).when(authenticationProvider).matches("Atlas@123", "$2a$10$oldhash");

        assertThatThrownBy(() -> service.changePassword(userId, companyId, "Atlas@123", "N3w@Pass9", "Other@123", "old-raw", "1.2.3.4"))
                .isInstanceOf(DomainException.class);
        verify(userRepository, never()).update(any());
    }

    @Test
    void whenChangePassword_thenThrowWhenInactive() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByToken(any());
        doReturn(Optional.of(user(userId))).when(userRepository).findById(userId);
        doReturn(Optional.of(membership(companyId, userId, CompanyUserStatus.BLOCKED, true)))
                .when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);

        assertThatThrownBy(() -> service.changePassword(userId, companyId, "Atlas@123", "N3w@Pass9", "N3w@Pass9", "old-raw", "1.2.3.4"))
                .isInstanceOf(UserInactiveException.class);
        verify(userRepository, never()).update(any());
    }

    @Test
    void whenChangePassword_thenThrowWhenRateLimited() {
        doReturn(false).when(rateLimiter).tryAcquireByToken(any());

        assertThatThrownBy(() -> service.changePassword(UUID.randomUUID(), UUID.randomUUID(), "a", "b", "b", null, "9.9.9.9"))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void whenChangePasswordGlobalAdmin_thenOkWithoutMembership() {
        UUID userId = UUID.randomUUID();
        UserEntity userEntity = user(userId);
        doReturn(true).when(rateLimiter).tryAcquireByToken(any());
        doReturn(Optional.of(userEntity)).when(userRepository).findById(userId);
        doReturn(true).when(authenticationProvider).matches("Atlas@123", "$2a$10$oldhash");
        doReturn(false).when(authenticationProvider).matches("N3w@Pass9", "$2a$10$oldhash");
        doReturn("newhash").when(authenticationProvider).hash("N3w@Pass9");
        doReturn(userEntity).when(userRepository).update(any(UserEntity.class));
        doReturn(List.of()).when(companyUserRepository).findByUserId(userId);
        doReturn("new-jwt").when(jwtProvider).generateToken(any(), any(), any());

        LoginToken result = service.changePassword(userId, null, "Atlas@123", "N3w@Pass9", null, "old-raw", "1.2.3.4");

        assertThat(result.accessToken()).isEqualTo("new-jwt");
        assertThat(result.companyId()).isNull();
        verify(companyUserRepository, never()).update(any());
    }

    @Test
    void whenMe_thenReturnProjection() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity membership = membership(companyId, userId, CompanyUserStatus.ACTIVE, true);
        UUID roleId = UUID.randomUUID();
        CompanyUserRoleEntity link = new CompanyUserRoleEntity(membership.getId(), roleId, null, null);
        doReturn(Optional.of(user(userId))).when(userRepository).findById(userId);
        doReturn(Optional.of(membership)).when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(List.of(link)).when(companyUserRoleRepository).findByCompanyUserId(membership.getId());
        doReturn(List.of(roleEntity(roleId, "COMPANY_ADMIN"))).when(roleRepository).findByIds(List.of(roleId));

        CurrentUser result = service.me(userId, companyId);

        assertThat(result.id()).isEqualTo(userId);
        assertThat(result.email()).isEqualTo("u@example.com");
        assertThat(result.companyId()).isEqualTo(companyId);
        assertThat(result.mustChangePassword()).isTrue();
        assertThat(result.roles()).containsExactly("COMPANY_ADMIN");
    }

    @Test
    void whenMe_thenThrowWhenNoMembership() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(Optional.of(user(userId))).when(userRepository).findById(userId);
        doReturn(Optional.empty()).when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);

        assertThatThrownBy(() -> service.me(userId, companyId))
                .isInstanceOf(TenantAccessDeniedException.class);
    }

    @Test
    void whenMeGlobalAdmin_thenReturnWithoutFlag() {
        UUID userId = UUID.randomUUID();
        doReturn(Optional.of(user(userId))).when(userRepository).findById(userId);
        doReturn(List.of()).when(companyUserRepository).findByUserId(userId);

        CurrentUser result = service.me(userId, null);

        assertThat(result.id()).isEqualTo(userId);
        assertThat(result.companyId()).isNull();
        assertThat(result.mustChangePassword()).isFalse();
        assertThat(result.roles()).isEmpty();
    }

    // COV-004: change-password records PASSWORD_CHANGED without any secret in details.

    @Test
    void whenChangePasswordAudit_thenRecordsPasswordChangedWithoutSecrets() {
        UUID userId = UUID.randomUUID(); UUID companyId = UUID.randomUUID();
        UserEntity userEntity = user(userId);
        CompanyUserEntity membership = membership(companyId, userId, CompanyUserStatus.ACTIVE, true);
        doReturn(true).when(rateLimiter).tryAcquireByToken(any());
        doReturn(Optional.of(userEntity)).when(userRepository).findById(userId);
        doReturn(Optional.of(membership)).when(companyUserRepository).findByCompanyIdAndUserId(companyId, userId);
        doReturn(true).when(authenticationProvider).matches("Atlas@123", "$2a$10$oldhash");
        doReturn(false).when(authenticationProvider).matches("N3w@Pass9", "$2a$10$oldhash");
        doReturn("newhash").when(authenticationProvider).hash("N3w@Pass9");
        doReturn(membership).when(companyUserRepository).update(any(CompanyUserEntity.class));
        doReturn(userEntity).when(userRepository).update(any(UserEntity.class));
        doReturn(List.of()).when(companyUserRoleRepository).findByCompanyUserId(any());
        doReturn("new-jwt").when(jwtProvider).generateToken(any(), any(), any());

        service.changePassword(userId, companyId, "Atlas@123", "N3w@Pass9", "N3w@Pass9", "old-raw", "1.2.3.4");

        ArgumentCaptor<AuditEventDraft> captor = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(captor.capture());
        AuditEventDraft draft = captor.getValue();
        assertThat(draft.action()).isEqualTo(AuditAction.PASSWORD_CHANGED);
        assertThat(draft.resourceType()).isEqualTo("USER");
        assertThat(draft.resourceId()).isEqualTo(userId);
        // Batch 5.1 (yellow-5): no companyId override outside registration/onboarding.
        assertThat(draft.companyId()).isNull();
        assertThat(draft.details()).doesNotContain("password", "Atlas@123", "N3w@Pass9", "old-raw");
        assertThat(draft.requestPayload()).doesNotContain("Atlas@123", "N3w@Pass9");
    }

}
