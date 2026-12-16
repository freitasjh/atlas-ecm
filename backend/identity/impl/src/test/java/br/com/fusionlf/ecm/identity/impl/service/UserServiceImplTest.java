package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.infra.security.RateLimiter;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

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
class UserServiceImplTest {

    @Mock
    private UserRepository repository;

    @Mock
    private AuthenticationProvider authenticationProvider;

    @Mock
    private RateLimiter rateLimiter;

    /**
     * acl-user-update-cross-tenant: {@code update} now proves the target is inside the caller's
     * tenant before writing, so the constructor grew this collaborator.
     */
    @Mock
    private CompanyUserRepository companyUserRepository;

    /**
     * SPEC B: {@code blockGlobal} cascades through this collaborator. The account-only test
     * below stubs an empty debt, so the cascade is a no-op and the account write stands alone.
     */
    @Mock
    private GlobalBlockCascader cascader;

    @Mock
    private AuditRecorder auditRecorder;

    @InjectMocks
    private UserServiceImpl service;

    private User fakeUser() {
        User user = new User();
        user.setEmail(Email.of("new@example.com"));
        user.setName("Foo Bar");
        user.setUsername("foobar");
        return user;
    }

    private UserEntity fakeEntity(UUID id) {
        UserEntity entity = new UserEntity();
        entity.setId(id);
        entity.setEmail("new@example.com");
        entity.setName("Foo Bar");
        entity.setUsername("foobar");
        entity.setPasswordHash("$2a$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ012");
        entity.setGlobalStatus(UserStatus.ACTIVE);
        return entity;
    }

    private UserEntity erasedEntity(UUID id) {
        UserEntity entity = fakeEntity(id);
        entity.setEmail("erased+" + UUID.randomUUID() + "@removed.invalid");
        entity.setName("[titular removido]");
        entity.setPasswordHash(null);
        entity.setGlobalStatus(UserStatus.ERASED);
        return entity;
    }

    @Test
    void whenCreate_thenReturnSuccess() {
        doReturn(false).when(repository).existsByEmailLower("new@example.com");
        doReturn("$2a$10$hash").when(authenticationProvider).hash("Secret123");
        doReturn(fakeEntity(UUID.randomUUID())).when(repository).save(any(UserEntity.class));

        User result = service.create(fakeUser(), "Secret123");

        assertThat(result).isNotNull();
        assertThat(result.getGlobalStatus()).isEqualTo(UserStatus.ACTIVE);
        verify(repository).save(any(UserEntity.class));
    }

    @Test
    void whenCreate_thenThrowWhenDuplicate() {
        doReturn(true).when(repository).existsByEmailLower("new@example.com");

        assertThatThrownBy(() -> service.create(fakeUser(), "Secret123"))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void whenCreate_thenThrowWhenNameTooShort() {
        User user = fakeUser();
        user.setName("A");

        assertThatThrownBy(() -> service.create(user, "Secret123"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenCreate_thenThrowWhenPasswordTooShort() {
        assertThatThrownBy(() -> service.create(fakeUser(), "short"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenFindById_thenReturnSuccess() {
        UUID id = UUID.randomUUID();
        UUID tenant = UUID.randomUUID();
        // acl-global-row-scope (A-2): reading a GLOBAL row now needs a caller whose scope says
        // so. A test with no context at all is the fail-closed case, and it has its own row in
        // UserGlobalRowReadBoundaryTest; this one is the ordinary tenant-admin read.
        CompanyContext.set(tenant, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(fakeEntity(id))).when(repository).findById(id);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(tenant, id);

        User result = service.findById(id);

        assertThat(result.getId()).isEqualTo(id);
    }

    @Test
    void whenFindById_thenThrowWhenNotFound() {
        UUID id = UUID.randomUUID();
        doReturn(Optional.empty()).when(repository).findById(id);

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void whenUpdate_thenReturnSuccess() {
        UUID id = UUID.randomUUID();
        UUID tenant = UUID.randomUUID();
        // the caller is a COMPANY_ADMIN of `tenant` and the target belongs to it
        CompanyContext.set(tenant, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(fakeEntity(id))).when(repository).findById(id);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(tenant, id);
        doReturn(fakeEntity(id)).when(repository).update(any(UserEntity.class));

        User result = service.update(id, "New Name", "newuser");

        assertThat(result).isNotNull();
        verify(repository).update(any(UserEntity.class));
    }

    @Test
    void whenUpdate_thenErasedUserReturns403WithoutWrites() {
        UUID id = UUID.randomUUID();
        UUID tenant = UUID.randomUUID();
        CompanyContext.set(tenant, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        UserEntity erased = erasedEntity(id);
        doReturn(Optional.of(erased)).when(repository).findById(id);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(tenant, id);

        assertThatThrownBy(() -> service.update(id, "New Name", "newuser"))
                .isInstanceOf(UserInactiveException.class)
                .satisfies(ex -> assertThat(((UserInactiveException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(repository, never()).update(any(UserEntity.class));
        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
        assertThat(erased.getName()).isEqualTo("[titular removido]");
        assertThat(erased.getGlobalStatus()).isEqualTo(UserStatus.ERASED);
    }

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    @Test
    void whenBlockGlobal_thenUpdateStatus() {
        UUID id = UUID.randomUUID();
        UserEntity entity = fakeEntity(id);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(repository).findById(id);

        service.blockGlobal(id, "spam");

        assertThat(entity.getGlobalStatus()).isEqualTo(UserStatus.BLOCKED_GLOBAL);
        verify(repository).update(entity);
    }

    @Test
    void whenBlockGlobal_thenErasedUserReturns403WithoutWrites() {
        UUID id = UUID.randomUUID();
        UserEntity erased = erasedEntity(id);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(erased)).when(repository).findById(id);

        assertThatThrownBy(() -> service.blockGlobal(id, "spam"))
                .isInstanceOf(UserInactiveException.class)
                .satisfies(ex -> assertThat(((UserInactiveException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(repository, never()).update(any(UserEntity.class));
        verify(companyUserRepository, never()).findActiveByUserId(any());
        verify(cascader, never()).cascade(any(), any(), any());
        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
        assertThat(erased.getGlobalStatus()).isEqualTo(UserStatus.ERASED);
    }

    @Test
    void whenUnblockGlobal_thenUpdateStatus() {
        UUID id = UUID.randomUUID();
        UserEntity entity = fakeEntity(id);
        entity.setGlobalStatus(UserStatus.BLOCKED_GLOBAL);
        doReturn(Optional.of(entity)).when(repository).findById(id);

        service.unblockGlobal(id);

        assertThat(entity.getGlobalStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void whenUnblockGlobal_thenErasedUserReturns403WithoutResurrection() {
        // C-11 / LG-005: unblockGlobal sets ACTIVE unconditionally today — the real
        // ERASED → ACTIVE resurrection path. The guard must run before that setter.
        UUID id = UUID.randomUUID();
        UserEntity erased = erasedEntity(id);
        doReturn(Optional.of(erased)).when(repository).findById(id);

        assertThatThrownBy(() -> service.unblockGlobal(id))
                .isInstanceOf(UserInactiveException.class)
                .satisfies(ex -> assertThat(((UserInactiveException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(repository, never()).update(any(UserEntity.class));
        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
        assertThat(erased.getGlobalStatus()).isEqualTo(UserStatus.ERASED);
    }

    // COV-004 audit coverage for global user writes.

    private AuditEventDraft capturedUserDraft() {
        org.mockito.ArgumentCaptor<AuditEventDraft> captor =
                org.mockito.ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(captor.capture());
        return captor.getValue();
    }

    @Test
    void whenCreateAudit_thenRecordsUserCreated() {
        UUID savedId = UUID.randomUUID();
        doReturn(false).when(repository).existsByEmailLower("new@example.com");
        doReturn("$2a$10$hash").when(authenticationProvider).hash("Secret123");
        doReturn(fakeEntity(savedId)).when(repository).save(any(UserEntity.class));

        service.create(fakeUser(), "Secret123");

        AuditEventDraft draft = capturedUserDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.USER_CREATED);
        assertThat(draft.resourceType()).isEqualTo("USER");
        assertThat(draft.resourceId()).isEqualTo(savedId);
        assertThat(draft.details()).doesNotContain("password").doesNotContain("@");
    }

    @Test
    void whenUpdateAudit_thenRecordsUserUpdated() {
        UUID id = UUID.randomUUID(); UUID tenant = UUID.randomUUID();
        CompanyContext.set(tenant, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(fakeEntity(id))).when(repository).findById(id);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(tenant, id);
        doReturn(fakeEntity(id)).when(repository).update(any(UserEntity.class));

        service.update(id, "New Name", "newuser");

        AuditEventDraft draft = capturedUserDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.USER_UPDATED);
        assertThat(draft.resourceId()).isEqualTo(id);
        // valid tenant context present: override stays null, recorder resolves from context
        assertThat(draft.companyId()).isNull();
    }

    @Test
    void whenBlockGlobalAudit_thenRecordsUserBlocked() {
        UUID id = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(fakeEntity(id))).when(repository).findById(id);

        service.blockGlobal(id, "spam");

        AuditEventDraft draft = capturedUserDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.USER_UPDATED);
        assertThat(draft.details()).contains("BLOCKED_GLOBAL");
        assertThat(draft.details()).doesNotContain("spam");
    }

    @Test
    void whenUnblockGlobalAudit_thenRecordsUserUpdated() {
        UUID id = UUID.randomUUID();
        UserEntity entity = fakeEntity(id); entity.setGlobalStatus(UserStatus.BLOCKED_GLOBAL);
        doReturn(Optional.of(entity)).when(repository).findById(id);

        service.unblockGlobal(id);

        AuditEventDraft draft = capturedUserDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.USER_UPDATED);
        assertThat(draft.details()).contains("ACTIVE");
    }

    // Batch 5.1 (red-2): 2nd password-style write on the same user keys distinctly.

    @Test
    void whenBlockUnblockGlobalAudit_thenTwoRowsWithDistinctKeys() {
        UUID id = UUID.randomUUID();
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        UserEntity entity = fakeEntity(id); entity.setGlobalStatus(UserStatus.BLOCKED_GLOBAL);
        doReturn(Optional.of(entity)).when(repository).findById(id);

        service.blockGlobal(id, "spam");
        service.unblockGlobal(id);

        org.mockito.ArgumentCaptor<AuditEventDraft> captor =
                org.mockito.ArgumentCaptor.forClass(AuditEventDraft.class);
        org.mockito.Mockito.verify(auditRecorder, org.mockito.Mockito.times(2)).record(captor.capture());
        assertThat(captor.getAllValues()).hasSize(2);
        assertThat(captor.getAllValues().get(0).idempotencyKey())
                .isNotEqualTo(captor.getAllValues().get(1).idempotencyKey());
    }

}
