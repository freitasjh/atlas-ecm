package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.CompanyUserNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.InviteExpiredException;
import br.com.fusionlf.ecm.identity.api.exception.InviteNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.infra.security.CompanyUserInviteService;
import br.com.fusionlf.ecm.identity.impl.infra.security.RateLimiter;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.RoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class CompanyUserServiceImplTest {

    @Mock
    private CompanyUserRepository companyUserRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private CompanyUserRoleRepository companyUserRoleRepository;

    @Mock
    private AuthenticationProvider authenticationProvider;

    @Mock
    private CompanyUserInviteService inviteService;

    @Mock
    private RateLimiter rateLimiter;

    @Mock
    private ApplicationEventPublisher publisher;

    @Mock
    private AuditRecorder auditRecorder;

    @InjectMocks
    private CompanyUserServiceImpl service;

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    private CompanyUserEntity pendingEntity(UUID id, String hash) {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(UUID.randomUUID());
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.PENDING_INVITE);
        entity.setInviteTokenHash(hash);
        entity.setInviteExpiresAt(LocalDateTime.now().plusHours(71));
        return entity;
    }

    /** Titular tombstonado (C-11/LG-005): email literal, nome e status congelados, hash nulo. */
    private UserEntity erasedUser(String email, String originalHash) {
        UserEntity entity = new UserEntity();
        entity.setId(UUID.randomUUID());
        entity.setEmail(email);
        entity.setName("[titular removido]");
        entity.setPasswordHash(originalHash);
        entity.setGlobalStatus(UserStatus.ERASED);
        return entity;
    }

    @Test
    void whenInvite_thenReturnPendingWithToken() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(any(), any());
        doReturn(Optional.empty()).when(userRepository).findByEmailLower("g@e.com");
        doReturn(new CompanyUserInviteService.InviteToken("a".repeat(64), "b".repeat(64), LocalDateTime.now().plusHours(72)))
                .when(inviteService).generate();
        UserEntity savedUser = new UserEntity();
        savedUser.setId(UUID.randomUUID());
        doReturn(savedUser).when(userRepository).save(any(UserEntity.class));
        CompanyUserEntity savedCu = pendingEntity(UUID.randomUUID(), "b".repeat(64));
        doReturn(savedCu).when(companyUserRepository).save(any(CompanyUserEntity.class));
        doReturn(Optional.empty()).when(roleRepository).findByCode("COMPANY_MEMBER");

        CompanyUserService.InviteResult result = service.invite(companyId, "G@E.com", "Guest", List.of("COMPANY_MEMBER"), UUID.randomUUID());

        assertThat(result.companyUser().getStatus()).isEqualTo(CompanyUserStatus.PENDING_INVITE);
        assertThat(result.rawToken()).hasSize(64);
    }

    @Test
    void whenInvite_thenThrowWhenDuplicate() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndEmail(any(), any());

        assertThatThrownBy(() -> service.invite(companyId, "g@e.com", "Guest", List.of(), null))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void whenInvite_thenErasedTombstoneEmailReturns403WithoutWrites() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        String tombstoneEmail = "erased+" + UUID.randomUUID() + "@removed.invalid";
        UserEntity erased = erasedUser(tombstoneEmail, null);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(any(), any());
        doReturn(Optional.of(erased)).when(userRepository).findByEmailLower(tombstoneEmail);

        assertThatThrownBy(() -> service.invite(companyId, tombstoneEmail, "Guest", List.of(), UUID.randomUUID()))
                .isInstanceOf(UserInactiveException.class)
                .satisfies(ex -> assertThat(((UserInactiveException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(userRepository, never()).save(any(UserEntity.class));
        verify(companyUserRepository, never()).save(any(CompanyUserEntity.class));
        verify(companyUserRoleRepository, never()).save(any());
        verify(inviteService, never()).generate();
        assertThat(erased.getGlobalStatus()).isEqualTo(UserStatus.ERASED);
        assertThat(erased.getEmail()).isEqualTo(tombstoneEmail);
    }

    @Test
    void whenInvite_thenOriginalEmailOfErasedCreatesNewIdentity() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        String originalEmail = "original@example.com";
        UserEntity tombstone = erasedUser("erased+" + UUID.randomUUID() + "@removed.invalid", null);
        UUID newId = UUID.randomUUID();
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(any(), any());
        // O lookup pelo email original ERRA a linha tombstonada (política D-H).
        doReturn(Optional.empty()).when(userRepository).findByEmailLower(originalEmail);
        doAnswer(invocation -> {
            UserEntity created = invocation.getArgument(0);
            created.setId(newId);
            return created;
        }).when(userRepository).save(any(UserEntity.class));
        doReturn(new CompanyUserInviteService.InviteToken(
                "a".repeat(64), "b".repeat(64), LocalDateTime.now().plusHours(72)))
                .when(inviteService).generate();
        CompanyUserEntity saved = pendingEntity(UUID.randomUUID(), "b".repeat(64));
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));
        doReturn(Optional.empty()).when(roleRepository).findByCode("COMPANY_MEMBER");

        service.invite(companyId, originalEmail, "Guest", List.of(), UUID.randomUUID());

        org.mockito.ArgumentCaptor<UserEntity> captor =
                org.mockito.ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).save(captor.capture());
        UserEntity created = captor.getValue();
        assertThat(created.getId()).isEqualTo(newId).isNotEqualTo(tombstone.getId());
        assertThat(created.getEmail()).isEqualTo(originalEmail);
        assertThat(created.getGlobalStatus()).isEqualTo(UserStatus.INVITED);
        assertThat(tombstone.getGlobalStatus()).isEqualTo(UserStatus.ERASED);
        assertThat(tombstone.getEmail()).isNotEqualTo(originalEmail);
    }

    @Test
    void whenInvite_thenThrowWhenCrossTenant() {
        UUID ownCompanyId = UUID.randomUUID();
        UUID foreignCompanyId = UUID.randomUUID();
        CompanyContext.set(ownCompanyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));

        assertThatThrownBy(() -> service.invite(foreignCompanyId, "g@e.com", "Guest", List.of(), null))
                .isInstanceOf(TenantResourceNotFoundException.class);
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .existsByCompanyIdAndEmail(any(), any());
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .save(any(CompanyUserEntity.class));
        org.mockito.Mockito.verify(userRepository, org.mockito.Mockito.never())
                .save(any(UserEntity.class));
    }

    @Test
    void whenInvitePlatformAdminCrossTenant_then404() {
        UUID foreignCompanyId = UUID.randomUUID();
        CompanyContext.set(UUID.randomUUID(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));

        assertThatThrownBy(() -> service.invite(foreignCompanyId, "g@e.com", "Guest", List.of("COMPANY_MEMBER"), UUID.randomUUID()))
                .isInstanceOf(TenantResourceNotFoundException.class);
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .existsByCompanyIdAndEmail(any(), any());
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .save(any(CompanyUserEntity.class));
    }

    @Test
    void whenInvitePlatformAdminFirstCompanyAdmin_thenAllowed() {
        UUID foreignCompanyId = UUID.randomUUID();
        CompanyContext.set(UUID.randomUUID(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        doReturn(0L).when(companyUserRoleRepository)
                .countActiveByCompanyAndRoleCode(foreignCompanyId, "COMPANY_ADMIN", CompanyUserStatus.ACTIVE);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(any(), any());
        doReturn(Optional.empty()).when(userRepository).findByEmailLower("g@e.com");
        doReturn(new CompanyUserInviteService.InviteToken("a".repeat(64), "b".repeat(64), LocalDateTime.now().plusHours(72)))
                .when(inviteService).generate();
        UserEntity savedUser = new UserEntity();
        savedUser.setId(UUID.randomUUID());
        doReturn(savedUser).when(userRepository).save(any(UserEntity.class));
        CompanyUserEntity savedCu = pendingEntity(UUID.randomUUID(), "b".repeat(64));
        doReturn(savedCu).when(companyUserRepository).save(any(CompanyUserEntity.class));
        doReturn(Optional.empty()).when(roleRepository).findByCode("COMPANY_ADMIN");

        CompanyUserService.InviteResult result = service.invite(
                foreignCompanyId, "g@e.com", "Guest", List.of("COMPANY_ADMIN"), UUID.randomUUID());

        assertThat(result.companyUser().getStatus()).isEqualTo(CompanyUserStatus.PENDING_INVITE);
    }

    @Test
    void whenInvitePlatformAdminSecondCompanyAdmin_then404() {
        UUID foreignCompanyId = UUID.randomUUID();
        CompanyContext.set(UUID.randomUUID(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        doReturn(1L).when(companyUserRoleRepository)
                .countActiveByCompanyAndRoleCode(foreignCompanyId, "COMPANY_ADMIN", CompanyUserStatus.ACTIVE);

        assertThatThrownBy(() -> service.invite(
                foreignCompanyId, "g@e.com", "Guest", List.of("COMPANY_ADMIN"), UUID.randomUUID()))
                .isInstanceOf(TenantResourceNotFoundException.class);
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .save(any(CompanyUserEntity.class));
    }

    @Test
    void whenAccept_thenReturnActive() {
        String raw = "a".repeat(64);
        String hash = "b".repeat(64);
        CompanyUserEntity entity = pendingEntity(UUID.randomUUID(), hash);
        doReturn(hash).when(inviteService).hash(raw);
        doReturn(true).when(rateLimiter).tryAcquireByToken(hash);
        doReturn(Optional.of(entity)).when(companyUserRepository).findByInviteTokenHash(hash);
        doReturn(false).when(inviteService).isExpired(any());
        doReturn(entity).when(companyUserRepository).update(any());
        UserEntity userEntity = new UserEntity();
        userEntity.setId(entity.getUserId());
        userEntity.setGlobalStatus(UserStatus.INVITED);
        doReturn(Optional.of(userEntity)).when(userRepository).findById(entity.getUserId());
        doReturn("$2a$10$hash").when(authenticationProvider).hash("Secret123");
        doReturn(userEntity).when(userRepository).update(any());

        var result = service.accept(raw, "Secret123");

        assertThat(result.getStatus()).isEqualTo(CompanyUserStatus.ACTIVE);
        assertThat(result.getInviteTokenHash()).isNull();
    }

    @Test
    void whenAccept_thenErasedUserReturns404WithoutActivationOrEvents() {
        // C-11 / LG-005 (R-03, D-H): load→guard→activate. O invite pendente pré-erasure
        // NÃO ressuscita: membership permanece PENDING_INVITE e o usuário permanece ERASED.
        String raw = "a".repeat(64);
        String hash = "b".repeat(64);
        CompanyUserEntity entity = pendingEntity(UUID.randomUUID(), hash);
        UserEntity erased = erasedUser("erased+" + UUID.randomUUID() + "@removed.invalid", null);
        erased.setId(entity.getUserId());
        doReturn(hash).when(inviteService).hash(raw);
        doReturn(true).when(rateLimiter).tryAcquireByToken(hash);
        doReturn(Optional.of(entity)).when(companyUserRepository).findByInviteTokenHash(hash);
        doReturn(false).when(inviteService).isExpired(any());
        doReturn(Optional.of(erased)).when(userRepository).findById(entity.getUserId());

        assertThatThrownBy(() -> service.accept(raw, "Secret123"))
                .isInstanceOf(InviteNotFoundException.class)
                .hasMessage("Invite already used")
                .satisfies(ex -> assertThat(((InviteNotFoundException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND));

        assertThat(entity.getStatus()).isEqualTo(CompanyUserStatus.PENDING_INVITE);
        assertThat(entity.getInviteTokenHash()).isEqualTo(hash);
        assertThat(erased.getGlobalStatus()).isEqualTo(UserStatus.ERASED);
        assertThat(erased.getPasswordHash()).isNull();
        verify(companyUserRepository, never()).update(any(CompanyUserEntity.class));
        verify(userRepository, never()).update(any(UserEntity.class));
        verify(authenticationProvider, never()).hash(any());
        verify(publisher, never()).publishEvent(any(Object.class));
        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
    }

    @Test
    void whenAccept_thenThrowWhenExpired() {
        String raw = "a".repeat(64);
        String hash = "b".repeat(64);
        CompanyUserEntity entity = pendingEntity(UUID.randomUUID(), hash);
        doReturn(hash).when(inviteService).hash(raw);
        doReturn(true).when(rateLimiter).tryAcquireByToken(hash);
        doReturn(Optional.of(entity)).when(companyUserRepository).findByInviteTokenHash(hash);
        doReturn(true).when(inviteService).isExpired(any());

        assertThatThrownBy(() -> service.accept(raw, "Secret123"))
                .isInstanceOf(InviteExpiredException.class);
    }

    @Test
    void whenAccept_thenThrowWhenRateLimited() {
        String raw = "a".repeat(64);
        doReturn("b".repeat(64)).when(inviteService).hash(raw);
        doReturn(false).when(rateLimiter).tryAcquireByToken(any());

        assertThatThrownBy(() -> service.accept(raw, "Secret123"))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void whenAccept_thenThrowWhenInvalidToken() {
        assertThatThrownBy(() -> service.accept("not-hex", "Secret123"))
                .isInstanceOf(InviteNotFoundException.class);
    }

    @Test
    void whenFindById_thenThrowWhenCrossTenant() {
        UUID id = UUID.randomUUID();
        CompanyUserEntity entity = pendingEntity(id, "b".repeat(64));
        UUID companyA = entity.getCompanyId();
        UUID companyB = UUID.randomUUID();
        CompanyContext.set(companyB, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(TenantResourceNotFoundException.class);
        assertThat(companyA).isNotEqualTo(companyB);
    }

    @Test
    void whenBlock_thenReturnBlocked() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        var result = service.block(id, "violation");

        assertThat(result.getStatus()).isEqualTo(CompanyUserStatus.BLOCKED);
    }

    @Test
    void whenUnblock_thenThrowWhenNotBlocked() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);

        assertThatThrownBy(() -> service.unblock(id))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenFindById_thenThrowWhenNotFound() {
        CompanyContext.set(UUID.randomUUID(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        doReturn(Optional.empty()).when(companyUserRepository).findById(any());

        assertThatThrownBy(() -> service.findById(UUID.randomUUID()))
                .isInstanceOf(CompanyUserNotFoundException.class);
    }

    @Test
    void whenFilter_thenReturnIsolatedPage() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        Page<CompanyUserEntity> page = new PageImpl<>(List.of(entity));
        doReturn(page).when(companyUserRepository).findByCompanyIdWithSearch(any(), any(), any(), any());

        Page<?> result = service.findByCompanyId(null, null, null, PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
    }

    private br.com.fusionlf.ecm.identity.impl.entity.RoleEntity adminRole() {
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity role =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        role.setId(UUID.randomUUID());
        role.setCode("COMPANY_ADMIN");
        role.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.COMPANY);
        return role;
    }

    // ── acl-last-admin-removable: block/remove must honour the last-active-admin rule ──
    //
    // The rule existed only on the role-rewrite path (`update`). `block` and `remove` change
    // `company_user.status` instead, had no `newRoles` to hand the rule, and so were never
    // routed through it - which let a tenant be left with ZERO active COMPANY_ADMIN and made
    // every later `RootGrantSeeder` call fail closed with
    // "Root seed requires an active company administrator".

    @Test
    void whenBlockingLastActiveAdmin_thenThrow409AndLeaveEntityUntouched() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = activeEntity(id, companyId);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        stubRoleLinksOf(id, adminRole());
        doReturn(1L).when(companyUserRoleRepository)
                .countActiveByCompanyAndRoleCode(companyId, "COMPANY_ADMIN", CompanyUserStatus.ACTIVE);

        assertThatThrownBy(() -> service.block(id, "self block"))
                .isInstanceOf(br.com.fusionlf.ecm.identity.api.exception.LastCompanyAdminRequiredException.class);

        // the guard has to run BEFORE the first write, otherwise the refusal itself
        // commits a half-blocked membership
        assertThat(entity.getStatus()).isEqualTo(CompanyUserStatus.ACTIVE);
        assertThat(entity.getBlockedAt()).isNull();
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never()).update(any());
        org.mockito.Mockito.verifyNoInteractions(publisher);
    }

    @Test
    void whenRemovingLastActiveAdmin_thenThrow409AndLeaveInviteTokenIntact() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = activeEntity(id, companyId);
        String tokenHash = "c".repeat(64);
        entity.setInviteTokenHash(tokenHash);
        LocalDateTime expiresAt = LocalDateTime.now().plusHours(71);
        entity.setInviteExpiresAt(expiresAt);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        stubRoleLinksOf(id, adminRole());
        doReturn(1L).when(companyUserRoleRepository)
                .countActiveByCompanyAndRoleCode(companyId, "COMPANY_ADMIN", CompanyUserStatus.ACTIVE);

        assertThatThrownBy(() -> service.remove(id))
                .isInstanceOf(br.com.fusionlf.ecm.identity.api.exception.LastCompanyAdminRequiredException.class);

        // `remove` clears inviteTokenHash/inviteExpiresAt; a refusal must not leave the
        // membership mutilated (token wiped, status intact)
        assertThat(entity.getStatus()).isEqualTo(CompanyUserStatus.ACTIVE);
        assertThat(entity.getInviteTokenHash()).isEqualTo(tokenHash);
        assertThat(entity.getInviteExpiresAt()).isEqualTo(expiresAt);
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never()).update(any());
        org.mockito.Mockito.verifyNoInteractions(publisher);
    }

    @Test
    void whenBlockingAdminThatIsNotTheLast_thenAllow() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = activeEntity(id, companyId);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());
        stubRoleLinksOf(id, adminRole());
        doReturn(2L).when(companyUserRoleRepository)
                .countActiveByCompanyAndRoleCode(companyId, "COMPANY_ADMIN", CompanyUserStatus.ACTIVE);

        var result = service.block(id, "not the last");

        assertThat(result.getStatus()).isEqualTo(CompanyUserStatus.BLOCKED);
        org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.forClass(Object.class);
        org.mockito.Mockito.verify(publisher).publishEvent(captor.capture());
        assertThat(captor.getValue()).isInstanceOf(
                br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked.class);
    }

    @Test
    void whenRemovingAdminThatIsNotTheLast_thenAllow() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = activeEntity(id, companyId);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());
        stubRoleLinksOf(id, adminRole());
        doReturn(2L).when(companyUserRoleRepository)
                .countActiveByCompanyAndRoleCode(companyId, "COMPANY_ADMIN", CompanyUserStatus.ACTIVE);

        service.remove(id);

        assertThat(entity.getStatus()).isEqualTo(CompanyUserStatus.REMOVED);
        org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.forClass(Object.class);
        org.mockito.Mockito.verify(publisher).publishEvent(captor.capture());
        assertThat(captor.getValue()).isInstanceOf(
                br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved.class);
    }

    @Test
    void whenBlockingNonAdmin_thenSkipAdminRuleEntirely() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = activeEntity(id, companyId);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        var result = service.block(id, "member");

        assertThat(result.getStatus()).isEqualTo(CompanyUserStatus.BLOCKED);
        org.mockito.Mockito.verify(companyUserRoleRepository, org.mockito.Mockito.never())
                .countActiveByCompanyAndRoleCode(any(), any(), any());
    }

    @Test
    void whenRemovingPendingInviteOfCompanyAdmin_thenSkipAdminRuleEntirely() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = pendingEntity(id, "d".repeat(64));
        entity.setCompanyId(companyId);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.remove(id);

        assertThat(entity.getStatus()).isEqualTo(CompanyUserStatus.REMOVED);
        org.mockito.Mockito.verify(companyUserRoleRepository, org.mockito.Mockito.never())
                .countActiveByCompanyAndRoleCode(any(), any(), any());
    }

    @Test
    void whenCreateDirect_thenReturnActiveWithRoleLink() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);
        UserEntity userEntity = new UserEntity();
        userEntity.setId(userId);
        doReturn(Optional.of(userEntity)).when(userRepository).findById(userId);
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(membershipId);
        saved.setCompanyId(companyId);
        saved.setUserId(userId);
        saved.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));

        var result = service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), null);

        assertThat(result.getStatus()).isEqualTo(CompanyUserStatus.ACTIVE);
        assertThat(result.getCompanyId()).isEqualTo(companyId);
        assertThat(result.getUserId()).isEqualTo(userId);
        org.mockito.Mockito.verify(companyUserRoleRepository)
                .save(any(br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity.class));
    }

    @Test
    void whenCreateDirect_thenThrowWhenDuplicateMembership() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);

        assertThatThrownBy(() -> service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), null))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void whenCreateDirect_thenErasedUserByIdReturns403WithoutWrites() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);
        UserEntity erased = erasedUser("erased+" + UUID.randomUUID() + "@removed.invalid", null);
        erased.setId(userId);
        doReturn(Optional.of(erased)).when(userRepository).findById(userId);

        assertThatThrownBy(() -> service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), null))
                .isInstanceOf(UserInactiveException.class)
                .satisfies(ex -> assertThat(((UserInactiveException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(companyUserRepository, never()).save(any(CompanyUserEntity.class));
        verify(companyUserRoleRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any(Object.class));
        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
    }

    @Test
    void whenCreateDirect_thenThrowWhenRoleMissing() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.empty()).when(roleRepository).findByCode("COMPANY_ADMIN");

        assertThatThrownBy(() -> service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenCreateDirect_thenThrowWhenPlatformRole() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity platform =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        platform.setId(UUID.randomUUID());
        platform.setCode("PLATFORM_ADMIN");
        platform.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM);
        doReturn(Optional.of(platform)).when(roleRepository).findByCode("PLATFORM_ADMIN");

        assertThatThrownBy(() -> service.createDirect(companyId, userId, List.of("PLATFORM_ADMIN"), null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenGrantPlatformRole_thenSaveLinkWhenNotGranted() {
        UUID membershipId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        CompanyUserEntity membership = new CompanyUserEntity();
        membership.setId(membershipId);
        doReturn(Optional.of(membership)).when(companyUserRepository).findById(membershipId);
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity platform =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        platform.setId(roleId);
        platform.setCode("PLATFORM_ADMIN");
        platform.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM);
        doReturn(Optional.of(platform)).when(roleRepository).findByCode("PLATFORM_ADMIN");
        doReturn(false).when(companyUserRoleRepository).existsById(any());

        service.grantPlatformRole(membershipId, "PLATFORM_ADMIN", null);

        org.mockito.Mockito.verify(companyUserRoleRepository)
                .save(any(br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity.class));
    }

    @Test
    void whenGrantPlatformRole_thenSkipWhenAlreadyGranted() {
        UUID membershipId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        CompanyUserEntity membership = new CompanyUserEntity();
        membership.setId(membershipId);
        doReturn(Optional.of(membership)).when(companyUserRepository).findById(membershipId);
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity platform =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        platform.setId(roleId);
        platform.setCode("PLATFORM_ADMIN");
        platform.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM);
        doReturn(Optional.of(platform)).when(roleRepository).findByCode("PLATFORM_ADMIN");
        doReturn(true).when(companyUserRoleRepository).existsById(any());

        service.grantPlatformRole(membershipId, "PLATFORM_ADMIN", null);

        org.mockito.Mockito.verify(companyUserRoleRepository, org.mockito.Mockito.never())
                .save(any(br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity.class));
    }

    @Test
    void whenGrantPlatformRole_thenThrowWhenCompanyRole() {
        UUID membershipId = UUID.randomUUID();
        doReturn(Optional.of(new CompanyUserEntity())).when(companyUserRepository).findById(membershipId);
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");

        assertThatThrownBy(() -> service.grantPlatformRole(membershipId, "COMPANY_ADMIN", null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenGrantPlatformRole_thenThrowWhenMembershipMissing() {
        UUID membershipId = UUID.randomUUID();
        doReturn(Optional.empty()).when(companyUserRepository).findById(membershipId);

        assertThatThrownBy(() -> service.grantPlatformRole(membershipId, "PLATFORM_ADMIN", null))
                .isInstanceOf(CompanyUserNotFoundException.class);
    }

    @Test
    void whenGrantPlatformRole_thenErasedUserReturns403WithoutWrites() {
        UUID membershipId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyUserEntity membership = new CompanyUserEntity();
        membership.setId(membershipId);
        membership.setUserId(userId);
        doReturn(Optional.of(membership)).when(companyUserRepository).findById(membershipId);
        UserEntity erased = erasedUser("erased+" + UUID.randomUUID() + "@removed.invalid", null);
        erased.setId(userId);
        doReturn(Optional.of(erased)).when(userRepository).findById(userId);

        assertThatThrownBy(() -> service.grantPlatformRole(membershipId, "PLATFORM_ADMIN", null))
                .isInstanceOf(UserInactiveException.class)
                .satisfies(ex -> assertThat(((UserInactiveException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(companyUserRoleRepository, never()).save(any());
        verify(companyUserRoleRepository, never()).existsById(any());
        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
    }

    @Test
    void whenCreateDirectMember_thenReturnActiveWithFlagAndDefaultPassword() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_MEMBER");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(companyId, "n@e.com");
        doReturn(Optional.empty()).when(userRepository).findByEmailLower("n@e.com");
        doReturn("$2a$10$hash").when(authenticationProvider).hash("Atlas@123");
        UserEntity savedUser = new UserEntity();
        savedUser.setId(UUID.randomUUID());
        doReturn(savedUser).when(userRepository).save(any(UserEntity.class));
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(UUID.randomUUID());
        saved.setCompanyId(companyId);
        saved.setUserId(savedUser.getId());
        saved.setStatus(CompanyUserStatus.ACTIVE);
        saved.setMustChangePassword(true);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));

        var result = service.createDirectMember(companyId, "New Guy", "N@E.com", List.of(), null);

        assertThat(result.getStatus()).isEqualTo(CompanyUserStatus.ACTIVE);
        assertThat(result.isMustChangePassword()).isTrue();
        org.mockito.Mockito.verify(authenticationProvider).hash("Atlas@123");
        org.mockito.Mockito.verify(userRepository).save(any(UserEntity.class));
    }

    @Test
    void whenCreateDirectMember_thenReuseExistingUserWithoutPasswordChange() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_MEMBER");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(companyId, "e@x.com");
        UserEntity existing = new UserEntity();
        existing.setId(userId);
        existing.setPasswordHash("$2a$10$old");
        doReturn(Optional.of(existing)).when(userRepository).findByEmailLower("e@x.com");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(UUID.randomUUID());
        saved.setCompanyId(companyId);
        saved.setUserId(userId);
        saved.setStatus(CompanyUserStatus.ACTIVE);
        saved.setMustChangePassword(true);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));

        var result = service.createDirectMember(companyId, "Name", "e@x.com", null, UUID.randomUUID());

        assertThat(result.getUserId()).isEqualTo(userId);
        assertThat(result.isMustChangePassword()).isTrue();
        org.mockito.Mockito.verify(authenticationProvider, org.mockito.Mockito.never()).hash(any());
        org.mockito.Mockito.verify(userRepository, org.mockito.Mockito.never()).save(any(UserEntity.class));
    }

    @Test
    void whenCreateDirectMember_thenThrowWhenDuplicate() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_MEMBER");
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndEmail(any(), any());

        assertThatThrownBy(() -> service.createDirectMember(companyId, "Name", "e@x.com", List.of("COMPANY_MEMBER"), null))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void whenCreateDirectMember_thenErasedTombstoneEmailReturns403WithoutWrites() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        String tombstoneEmail = "erased+" + UUID.randomUUID() + "@removed.invalid";
        UserEntity erased = erasedUser(tombstoneEmail, null);
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_MEMBER");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(companyId, tombstoneEmail);
        doReturn(Optional.of(erased)).when(userRepository).findByEmailLower(tombstoneEmail);

        assertThatThrownBy(() -> service.createDirectMember(companyId, "Name", tombstoneEmail, List.of(), null))
                .isInstanceOf(UserInactiveException.class)
                .satisfies(ex -> assertThat(((UserInactiveException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(userRepository, never()).save(any(UserEntity.class));
        verify(companyUserRepository, never()).save(any(CompanyUserEntity.class));
        verify(companyUserRoleRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any(Object.class));
        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
        assertThat(erased.getGlobalStatus()).isEqualTo(UserStatus.ERASED);
    }

    @Test
    void whenCreateDirectMember_thenOriginalEmailOfErasedCreatesNewIdentity() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        String originalEmail = "original@example.com";
        UserEntity tombstone = erasedUser("erased+" + UUID.randomUUID() + "@removed.invalid", null);
        UUID newId = UUID.randomUUID();
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_MEMBER");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(companyId, originalEmail);
        doReturn(Optional.empty()).when(userRepository).findByEmailLower(originalEmail);
        doReturn("$2a$10$hash").when(authenticationProvider).hash(CompanyUserServiceImpl.DEFAULT_PASSWORD);
        doAnswer(invocation -> {
            UserEntity created = invocation.getArgument(0);
            created.setId(newId);
            return created;
        }).when(userRepository).save(any(UserEntity.class));
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(UUID.randomUUID());
        saved.setCompanyId(companyId);
        saved.setUserId(newId);
        saved.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));

        service.createDirectMember(companyId, "New Guy", originalEmail, List.of(), null);

        org.mockito.ArgumentCaptor<UserEntity> captor =
                org.mockito.ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).save(captor.capture());
        UserEntity created = captor.getValue();
        assertThat(created.getId()).isEqualTo(newId).isNotEqualTo(tombstone.getId());
        assertThat(created.getEmail()).isEqualTo(originalEmail);
        assertThat(created.getGlobalStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(tombstone.getGlobalStatus()).isEqualTo(UserStatus.ERASED);
        assertThat(tombstone.getEmail()).isNotEqualTo(originalEmail);
    }

    @Test
    void whenCreateDirectMember_thenThrowWhenPlatformRole() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity platform =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        platform.setId(UUID.randomUUID());
        platform.setCode("PLATFORM_ADMIN");
        platform.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM);
        doReturn(Optional.of(platform)).when(roleRepository).findByCode("PLATFORM_ADMIN");

        assertThatThrownBy(() -> service.createDirectMember(companyId, "Name", "e@x.com", List.of("PLATFORM_ADMIN"), null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenCreateDirectMember_thenThrowWhenInvalidEmail() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        assertThatThrownBy(() -> service.createDirectMember(companyId, "Name", "not-an-email", List.of("COMPANY_MEMBER"), null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenCreateDirect_thenThrowWhenCrossTenant() {
        UUID ownCompanyId = UUID.randomUUID();
        UUID foreignCompanyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyContext.set(ownCompanyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));

        assertThatThrownBy(() -> service.createDirect(foreignCompanyId, userId, List.of("COMPANY_ADMIN"), null))
                .isInstanceOf(TenantResourceNotFoundException.class);
        org.mockito.Mockito.verify(roleRepository, org.mockito.Mockito.never()).findByCode(any());
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .existsByCompanyIdAndUserId(any(), any());
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .save(any(CompanyUserEntity.class));
        org.mockito.Mockito.verify(userRepository, org.mockito.Mockito.never()).findById(any());
    }

    @Test
    void whenCreateDirectPlatformAdminCrossTenant_then404() {
        UUID foreignCompanyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyContext.set(UUID.randomUUID(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));

        assertThatThrownBy(() -> service.createDirect(foreignCompanyId, userId, List.of("COMPANY_ADMIN"), null))
                .isInstanceOf(TenantResourceNotFoundException.class);
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .save(any(CompanyUserEntity.class));
    }

    @Test
    void whenCreateDirectMember_thenThrowWhenCrossTenant() {
        UUID ownCompanyId = UUID.randomUUID();
        UUID foreignCompanyId = UUID.randomUUID();
        CompanyContext.set(ownCompanyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));

        assertThatThrownBy(() -> service.createDirectMember(foreignCompanyId, "Name", "e@x.com", List.of("COMPANY_MEMBER"), null))
                .isInstanceOf(TenantResourceNotFoundException.class);
        org.mockito.Mockito.verify(roleRepository, org.mockito.Mockito.never()).findByCode(any());
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .existsByCompanyIdAndEmail(any(), any());
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .save(any(CompanyUserEntity.class));
        org.mockito.Mockito.verify(userRepository, org.mockito.Mockito.never()).findByEmailLower(any());
        org.mockito.Mockito.verify(userRepository, org.mockito.Mockito.never()).save(any(UserEntity.class));
    }

    @Test
    void whenCreateDirectMemberPlatformAdminCrossTenant_then404() {
        UUID foreignCompanyId = UUID.randomUUID();
        CompanyContext.set(UUID.randomUUID(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));

        assertThatThrownBy(() -> service.createDirectMember(foreignCompanyId, "Name", "e@x.com", List.of(), null))
                .isInstanceOf(TenantResourceNotFoundException.class);
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .save(any(CompanyUserEntity.class));
    }

    @Test
    void whenUpdate_thenReplaceNameAndRoles() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setUserId(userId);
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        UserEntity userEntity = new UserEntity();
        userEntity.setId(userId);
        userEntity.setName("Old");
        doReturn(Optional.of(userEntity)).when(userRepository).findById(userId);
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(entity).when(companyUserRepository).update(any());

        var result = service.update(id, "New Name", List.of("COMPANY_ADMIN"));

        assertThat(result.getId()).isEqualTo(id);
        assertThat(userEntity.getName()).isEqualTo("New Name");
        org.mockito.Mockito.verify(companyUserRoleRepository).deleteByCompanyUserId(id);
        org.mockito.Mockito.verify(companyUserRoleRepository)
                .save(any(br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity.class));
    }

    @Test
    void whenUpdate_thenThrowWhenRemoved() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.REMOVED);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);

        assertThatThrownBy(() -> service.update(id, "New", null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenUpdate_thenThrowWhenPlatformRole() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity platform =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        platform.setId(UUID.randomUUID());
        platform.setCode("PLATFORM_ADMIN");
        platform.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM);
        doReturn(Optional.of(platform)).when(roleRepository).findByCode("PLATFORM_ADMIN");

        assertThatThrownBy(() -> service.update(id, null, List.of("PLATFORM_ADMIN")))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenBlock_thenThrowWhenAlreadyBlocked() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.BLOCKED);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);

        assertThatThrownBy(() -> service.block(id, "again"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenBlock_thenThrowWhenRemoved() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.REMOVED);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);

        assertThatThrownBy(() -> service.block(id, "x"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenRemove_thenThrowWhenAlreadyRemoved() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.REMOVED);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);

        assertThatThrownBy(() -> service.remove(id))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenFilter_thenDelegateSearchAndStatusToRepository() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        Page<CompanyUserEntity> page = new PageImpl<>(List.of(entity));
        doReturn(page).when(companyUserRepository)
                .findByCompanyIdWithSearch(any(), any(), any(), any());

        var result = service.findByCompanyId(null, "ana", CompanyUserStatus.ACTIVE, PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        org.mockito.Mockito.verify(companyUserRepository)
                .findByCompanyIdWithSearch(companyId, "ana", CompanyUserStatus.ACTIVE, PageRequest.of(0, 20));
        org.mockito.Mockito.verify(companyUserRepository, org.mockito.Mockito.never())
                .findByCompanyId(any(), any());
    }

    @Test
    void whenUnblock_thenPreserveMustChangePassword() {        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.BLOCKED);
        entity.setMustChangePassword(true);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        var result = service.unblock(id);

        assertThat(result.getStatus()).isEqualTo(CompanyUserStatus.ACTIVE);
        assertThat(result.isMustChangePassword()).isTrue();
    }

    @Test
    void whenRemovingLastActiveAdmin_thenThrow409() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity admin = adminRole();
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity member = memberRole();
        doReturn(Optional.of(member)).when(roleRepository).findByCode("COMPANY_MEMBER");
        br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity link =
                new br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity();
        link.setCompanyUserId(id);
        link.setRoleId(admin.getId());
        doReturn(List.of(link)).when(companyUserRoleRepository).findByCompanyUserId(id);
        doReturn(List.of(admin)).when(roleRepository).findByIds(List.of(admin.getId()));
        doReturn(1L).when(companyUserRoleRepository)
                .countActiveByCompanyAndRoleCode(companyId, "COMPANY_ADMIN", CompanyUserStatus.ACTIVE);

        assertThatThrownBy(() -> service.update(id, null, List.of("COMPANY_MEMBER")))
                .isInstanceOf(br.com.fusionlf.ecm.identity.api.exception.LastCompanyAdminRequiredException.class);
        org.mockito.Mockito.verify(companyUserRoleRepository, org.mockito.Mockito.never())
                .deleteByCompanyUserId(any());
    }

    @Test
    void whenAssigningPlatformRole_thenReject400() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity platform =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        platform.setId(UUID.randomUUID());
        platform.setCode("PLATFORM_ADMIN");
        platform.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM);
        doReturn(Optional.of(platform)).when(roleRepository).findByCode("PLATFORM_ADMIN");

        assertThatThrownBy(() -> service.update(id, null, List.of("PLATFORM_ADMIN")))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("PLATFORM");
    }

    @Test
    void whenOtherAdminExists_thenAllow() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity admin = adminRole();
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity member = memberRole();
        doReturn(Optional.of(member)).when(roleRepository).findByCode("COMPANY_MEMBER");
        br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity link =
                new br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity();
        link.setCompanyUserId(id);
        link.setRoleId(admin.getId());
        doReturn(List.of(link)).when(companyUserRoleRepository).findByCompanyUserId(id);
        doReturn(List.of(admin)).when(roleRepository).findByIds(List.of(admin.getId()));
        doReturn(2L).when(companyUserRoleRepository)
                .countActiveByCompanyAndRoleCode(companyId, "COMPANY_ADMIN", CompanyUserStatus.ACTIVE);
        doReturn(entity).when(companyUserRepository).update(any());

        service.update(id, null, List.of("COMPANY_MEMBER"));

        org.mockito.Mockito.verify(companyUserRoleRepository).deleteByCompanyUserId(id);
    }

    @Test
    void whenRemovingAdminFromInactiveMembership_thenAllow() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.BLOCKED);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity member = memberRole();
        doReturn(Optional.of(member)).when(roleRepository).findByCode("COMPANY_MEMBER");
        doReturn(entity).when(companyUserRepository).update(any());

        service.update(id, null, List.of("COMPANY_MEMBER"));

        org.mockito.Mockito.verify(companyUserRoleRepository,
                        org.mockito.Mockito.never())
                .countActiveByCompanyAndRoleCode(any(), any(), any());
        org.mockito.Mockito.verify(companyUserRoleRepository).deleteByCompanyUserId(id);
    }

    @Test
    void whenBlock_thenPublishCompanyMembershipBlockedWithoutPii() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.block(id, "violation of policy by user");

        org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.forClass(Object.class);
        org.mockito.Mockito.verify(publisher).publishEvent(captor.capture());
        assertThat(captor.getValue()).isInstanceOf(
                br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked.class);
        br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked event =
                (br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked) captor.getValue();
        assertThat(event.getCompanyId()).isEqualTo(companyId);
        assertThat(event.getCompanyUserId()).isEqualTo(id);
        assertThat(event.getBy()).isEqualTo(CompanyContext.getCurrentUserId());
        assertThat(event.idempotencyKey()).isEqualTo(id + ":membership:blocked:v1");
        // the free-text reason must never reach the event payload
        assertThat(event.getClass().getDeclaredFields())
                .allSatisfy(field -> assertThat(field.getType()).isIn(
                        UUID.class, int.class, java.time.Instant.class));
    }

    @Test
    void whenRemove_thenPublishCompanyMembershipRemoved() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.remove(id);

        org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.forClass(Object.class);
        org.mockito.Mockito.verify(publisher).publishEvent(captor.capture());
        assertThat(captor.getValue()).isInstanceOf(
                br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved.class);
        br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved event =
                (br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved) captor.getValue();
        assertThat(event.getCompanyId()).isEqualTo(companyId);
        assertThat(event.getCompanyUserId()).isEqualTo(id);
        assertThat(event.idempotencyKey()).isEqualTo(id + ":membership:removed:v1");
    }

    @Test
    void whenRemoveFails_thenNoEventPublished() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.REMOVED);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);

        assertThatThrownBy(() -> service.remove(id)).isInstanceOf(DomainException.class);

        org.mockito.Mockito.verifyNoInteractions(publisher);
    }

    @Test
    void whenUnblock_thenPublishMembershipActivatedNotBlockedOrRemoved() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setStatus(CompanyUserStatus.BLOCKED);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.unblock(id);

        // ADR-022 rev.3 (RF-03): unblock returns the membership to ACTIVE, so it is one of the six
        // producers of the personal-folder state. It is NOT a CompanyMembership* signal.
        org.mockito.Mockito.verify(publisher, org.mockito.Mockito.never()).publishEvent(
                org.mockito.ArgumentMatchers.isA(
                        br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked.class));
        org.mockito.Mockito.verify(publisher, org.mockito.Mockito.never()).publishEvent(
                org.mockito.ArgumentMatchers.isA(
                        br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved.class));
        br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated activated = captureMembershipActivated();
        assertThat(activated.getCompanyId()).isEqualTo(companyId);
        assertThat(activated.getCompanyUserId()).isEqualTo(id);
    }

    // ── TenantAdminAssigned (bug acl-seed-tenant-no-root, class (c) 2nd half) ──

    @Test
    void whenCreateDirectWithCompanyAdmin_thenPublishTenantAdminAssigned() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        CompanyContext.set(companyId, actor, List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);
        UserEntity userEntity = new UserEntity();
        userEntity.setId(userId);
        doReturn(Optional.of(userEntity)).when(userRepository).findById(userId);
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(membershipId);
        saved.setCompanyId(companyId);
        saved.setUserId(userId);
        saved.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));

        service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), actor);

        br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned event = captureTenantAdminAssigned();
        assertThat(event.getCompanyId()).isEqualTo(companyId);
        assertThat(event.getCompanyUserId()).isEqualTo(membershipId);
        assertThat(event.getBy()).isEqualTo(actor);
    }

    @Test
    void whenCreateDirectWithoutCompanyAdmin_thenNoTenantAdminAssignedPublished() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(memberRole())).when(roleRepository).findByCode("COMPANY_MEMBER");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);
        UserEntity userEntity = new UserEntity();
        userEntity.setId(userId);
        doReturn(Optional.of(userEntity)).when(userRepository).findById(userId);
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(UUID.randomUUID());
        saved.setCompanyId(companyId);
        saved.setUserId(userId);
        saved.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));

        service.createDirect(companyId, userId, List.of("COMPANY_MEMBER"), null);

        // no COMPANY_ADMIN -> no root announcement, but the ACTIVE membership still announces its
        // activation so the personal folder can be provisioned (ADR-022 rev.3)
        org.mockito.Mockito.verify(publisher, org.mockito.Mockito.never()).publishEvent(
                org.mockito.ArgumentMatchers.isA(
                        br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned.class));
        assertThat(captureMembershipActivated().getCompanyUserId()).isNotNull();
    }

    @Test
    void whenCreateDirectMemberWithCompanyAdmin_thenPublishTenantAdminAssigned() {
        UUID companyId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        CompanyContext.set(companyId, actor, List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(companyId, "a@e.com");
        doReturn(Optional.empty()).when(userRepository).findByEmailLower("a@e.com");
        doReturn("$2a$10$hash").when(authenticationProvider).hash("Atlas@123");
        UserEntity savedUser = new UserEntity();
        savedUser.setId(UUID.randomUUID());
        doReturn(savedUser).when(userRepository).save(any(UserEntity.class));
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(membershipId);
        saved.setCompanyId(companyId);
        saved.setUserId(savedUser.getId());
        saved.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));

        service.createDirectMember(companyId, "Tenant Admin", "a@e.com",
                List.of("COMPANY_ADMIN"), actor);

        br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned event = captureTenantAdminAssigned();
        assertThat(event.getCompanyId()).isEqualTo(companyId);
        assertThat(event.getCompanyUserId()).isEqualTo(membershipId);
        assertThat(event.getBy()).isEqualTo(actor);
    }

    @Test
    void whenCreateDirectMemberWithoutCompanyAdmin_thenNoTenantAdminAssignedPublished() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(memberRole())).when(roleRepository).findByCode("COMPANY_MEMBER");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(companyId, "m@e.com");
        doReturn(Optional.empty()).when(userRepository).findByEmailLower("m@e.com");
        doReturn("$2a$10$hash").when(authenticationProvider).hash("Atlas@123");
        UserEntity savedUser = new UserEntity();
        savedUser.setId(UUID.randomUUID());
        doReturn(savedUser).when(userRepository).save(any(UserEntity.class));
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(UUID.randomUUID());
        saved.setCompanyId(companyId);
        saved.setUserId(savedUser.getId());
        saved.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));

        service.createDirectMember(companyId, "Plain Member", "m@e.com", List.of("COMPANY_MEMBER"), null);

        org.mockito.Mockito.verify(publisher, org.mockito.Mockito.never()).publishEvent(
                org.mockito.ArgumentMatchers.isA(
                        br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned.class));
        assertThat(captureMembershipActivated().getCompanyUserId()).isNotNull();
    }

    @Test
    void whenCreateDirectFails_thenNoTenantAdminAssignedPublished() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);

        assertThatThrownBy(() -> service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), null))
                .isInstanceOf(UserAlreadyExistsException.class);

        org.mockito.Mockito.verifyNoInteractions(publisher);
    }

    // ── Round 3: the two remaining producers of an ACTIVE COMPANY_ADMIN ──────
    //
    // `accept` and `update` also put a membership into COMPANY_ADMIN + ACTIVE and both are
    // reachable over HTTP. They used to announce nothing, so a tenant onboarded through
    // `invite`+`accept` or promoted through `PUT /internal/company-users/{id}` kept a root with
    // no usable ACL and answered 503 noValidManage forever - the same P0 symptom, one step later.

    @Test
    void whenAcceptInviteOfCompanyAdmin_thenPublishTenantAdminAssigned() {
        String raw = "a".repeat(64);
        String hash = "b".repeat(64);
        UUID membershipId = UUID.randomUUID();
        UUID inviter = UUID.randomUUID();
        CompanyUserEntity entity = pendingEntity(membershipId, hash);
        entity.setInvitedBy(inviter);
        stubAccept(raw, hash, entity);
        stubRoleLinksOf(membershipId, adminRole());

        service.accept(raw, "Secret123");

        br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned event = captureTenantAdminAssigned();
        assertThat(event.getCompanyId()).isEqualTo(entity.getCompanyId());
        assertThat(event.getCompanyUserId()).isEqualTo(membershipId);
        assertThat(event.getBy()).isEqualTo(inviter);
    }

    @Test
    void whenAcceptInviteWithoutCompanyAdmin_thenNoTenantAdminAssignedPublished() {
        String raw = "a".repeat(64);
        String hash = "b".repeat(64);
        UUID membershipId = UUID.randomUUID();
        CompanyUserEntity entity = pendingEntity(membershipId, hash);
        stubAccept(raw, hash, entity);
        stubRoleLinksOf(membershipId, memberRole());

        service.accept(raw, "Secret123");

        org.mockito.Mockito.verify(publisher, org.mockito.Mockito.never()).publishEvent(
                org.mockito.ArgumentMatchers.isA(
                        br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned.class));
        br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated activated = captureMembershipActivated();
        assertThat(activated.getCompanyId()).isEqualTo(entity.getCompanyId());
        assertThat(activated.getCompanyUserId()).isEqualTo(membershipId);
    }

    @Test
    void whenAcceptInviteFails_thenNoTenantAdminAssignedPublished() {
        String raw = "a".repeat(64);
        String hash = "b".repeat(64);
        CompanyUserEntity entity = pendingEntity(UUID.randomUUID(), hash);
        // Load→guard→activate: o load do usuário falha ANTES da escrita na membership,
        // então o update da membership não é mais chamado neste caminho (D-H / R-03).
        doReturn(hash).when(inviteService).hash(raw);
        doReturn(true).when(rateLimiter).tryAcquireByToken(hash);
        doReturn(Optional.of(entity)).when(companyUserRepository).findByInviteTokenHash(hash);
        doReturn(false).when(inviteService).isExpired(any());
        doReturn(Optional.empty()).when(userRepository).findById(entity.getUserId());

        assertThatThrownBy(() -> service.accept(raw, "Secret123"))
                .isInstanceOf(UserNotFoundException.class);

        org.mockito.Mockito.verifyNoInteractions(publisher);
    }

    @Test
    void whenUpdatePromotesToCompanyAdmin_thenPublishTenantAdminAssigned() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        CompanyUserEntity entity = activeEntity(id, companyId);
        CompanyContext.set(companyId, actor, List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(List.of()).when(companyUserRoleRepository).findByCompanyUserId(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.update(id, null, List.of("COMPANY_ADMIN"));

        br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned event = captureTenantAdminAssigned();
        assertThat(event.getCompanyId()).isEqualTo(companyId);
        assertThat(event.getCompanyUserId()).isEqualTo(id);
        assertThat(event.getBy()).isEqualTo(actor);
    }

    @Test
    void whenUpdateKeepsNonAdminRoles_thenNoTenantAdminAssignedPublished() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = activeEntity(id, companyId);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(Optional.of(memberRole())).when(roleRepository).findByCode("COMPANY_MEMBER");
        doReturn(List.of()).when(companyUserRoleRepository).findByCompanyUserId(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.update(id, null, List.of("COMPANY_MEMBER"));

        org.mockito.Mockito.verify(publisher, org.mockito.Mockito.never()).publishEvent(
                org.mockito.ArgumentMatchers.isA(
                        br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned.class));
        assertThat(captureMembershipActivated().getCompanyUserId()).isEqualTo(id);
    }

    @Test
    void whenUpdateRenamesAnExistingAdminWithoutTouchingRoles_thenNoTenantAdminAssignedPublished() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyUserEntity entity = activeEntity(id, companyId);
        entity.setUserId(userId);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        UserEntity userEntity = new UserEntity();
        userEntity.setId(userId);
        doReturn(Optional.of(userEntity)).when(userRepository).findById(userId);
        doReturn(entity).when(companyUserRepository).update(any());

        service.update(id, "Renamed Admin", null);

        org.mockito.Mockito.verifyNoInteractions(publisher);
        org.mockito.Mockito.verify(companyUserRoleRepository, org.mockito.Mockito.never())
                .deleteByCompanyUserId(any());
    }

    private void stubAccept(String raw, String hash, CompanyUserEntity entity) {
        stubAcceptLookup(raw, hash, entity);
        stubAcceptUser(entity);
    }

    private void stubAcceptLookup(String raw, String hash, CompanyUserEntity entity) {
        doReturn(hash).when(inviteService).hash(raw);
        doReturn(true).when(rateLimiter).tryAcquireByToken(hash);
        doReturn(Optional.of(entity)).when(companyUserRepository).findByInviteTokenHash(hash);
        doReturn(false).when(inviteService).isExpired(any());
        doReturn(entity).when(companyUserRepository).update(any());
    }

    private void stubAcceptUser(CompanyUserEntity entity) {
        UserEntity userEntity = new UserEntity();
        userEntity.setId(entity.getUserId());
        doReturn(Optional.of(userEntity)).when(userRepository).findById(entity.getUserId());
        doReturn("$2a$10$hash").when(authenticationProvider).hash("Secret123");
        doReturn(userEntity).when(userRepository).update(any());
    }

    private void stubRoleLinksOf(UUID membershipId,
                                br.com.fusionlf.ecm.identity.impl.entity.RoleEntity role) {
        br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity link =
                new br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity();
        link.setCompanyUserId(membershipId);
        link.setRoleId(role.getId());
        doReturn(List.of(link)).when(companyUserRoleRepository).findByCompanyUserId(membershipId);
        doReturn(List.of(role)).when(roleRepository).findByIds(List.of(role.getId()));
    }

    private CompanyUserEntity activeEntity(UUID id, UUID companyId) {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id);
        entity.setCompanyId(companyId);
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        return entity;
    }

    private br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned captureTenantAdminAssigned() {
        org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.forClass(Object.class);
        org.mockito.Mockito.verify(publisher, org.mockito.Mockito.atLeastOnce()).publishEvent(captor.capture());
        return captor.getAllValues().stream()
                .filter(br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned.class::isInstance)
                .map(br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("TenantAdminAssigned was not published"));
    }

    private br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated captureMembershipActivated() {
        org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.forClass(Object.class);
        org.mockito.Mockito.verify(publisher, org.mockito.Mockito.atLeastOnce()).publishEvent(captor.capture());
        return captor.getAllValues().stream()
                .filter(br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated.class::isInstance)
                .map(br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("TenantMembershipActivated was not published"));
    }

    private br.com.fusionlf.ecm.identity.impl.entity.RoleEntity memberRole() {
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity role =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        role.setId(UUID.randomUUID());
        role.setCode("COMPANY_MEMBER");
        role.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.COMPANY);
        return role;
    }

    // COV-004: 1 audit record per persisted membership write; details carry no PII.

    private AuditEventDraft capturedAuditDraft() {
        org.mockito.ArgumentCaptor<AuditEventDraft> captor =
                org.mockito.ArgumentCaptor.forClass(AuditEventDraft.class);
        org.mockito.Mockito.verify(auditRecorder).record(captor.capture());
        return captor.getValue();
    }

    @Test
    void whenCreateDirectAudit_thenRecordsCreatedOnce() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);
        UserEntity ue = new UserEntity(); ue.setId(userId);
        doReturn(Optional.of(ue)).when(userRepository).findById(userId);
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(membershipId); saved.setCompanyId(companyId); saved.setUserId(userId);
        saved.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));

        service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), null);

        AuditEventDraft draft = capturedAuditDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.COMPANY_USER_CREATED);
        assertThat(draft.resourceType()).isEqualTo("COMPANY_USER");
        assertThat(draft.resourceId()).isEqualTo(membershipId);
        // valid tenant context present: the recorder resolves companyId from it, no override
        assertThat(draft.companyId()).isNull();
        assertThat(draft.details()).doesNotContain("password").doesNotContain("@");
    }

    @Test
    void whenBlockAudit_thenRecordsBlockedOnce() {
        UUID id = UUID.randomUUID(); UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id); entity.setCompanyId(companyId); entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.block(id, null);

        AuditEventDraft draft = capturedAuditDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.COMPANY_USER_BLOCKED);
        assertThat(draft.resourceId()).isEqualTo(id);
        assertThat(draft.details()).doesNotContain("violation");
    }

    @Test
    void whenUnblockAudit_thenRecordsUnblockedOnce() {
        UUID id = UUID.randomUUID(); UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id); entity.setCompanyId(companyId); entity.setStatus(CompanyUserStatus.BLOCKED);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.unblock(id);

        assertThat(capturedAuditDraft().action()).isEqualTo(AuditAction.COMPANY_USER_UNBLOCKED);
    }

    @Test
    void whenRemoveAudit_thenRecordsDeletedOnce() {
        UUID id = UUID.randomUUID(); UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id); entity.setCompanyId(companyId); entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.remove(id);

        assertThat(capturedAuditDraft().action()).isEqualTo(AuditAction.COMPANY_USER_DELETED);
    }

    @Test
    void whenGrantPlatformRoleAudit_thenRecordsGrantedWithResultCompany() {
        UUID membershipId = UUID.randomUUID(); UUID companyId = UUID.randomUUID(); UUID roleId = UUID.randomUUID();
        CompanyUserEntity membership = new CompanyUserEntity();
        membership.setId(membershipId); membership.setCompanyId(companyId);
        doReturn(Optional.of(membership)).when(companyUserRepository).findById(membershipId);
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity platform =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        platform.setId(roleId); platform.setCode("PLATFORM_ADMIN");
        platform.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM);
        doReturn(Optional.of(platform)).when(roleRepository).findByCode("PLATFORM_ADMIN");
        doReturn(false).when(companyUserRoleRepository).existsById(any());

        service.grantPlatformRole(membershipId, "PLATFORM_ADMIN", null);

        AuditEventDraft draft = capturedAuditDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.COMPANY_USER_ROLE_GRANTED);
        assertThat(draft.resourceId()).isEqualTo(membershipId);
        // Batch 7.1: the draft carries the persisted membership company (result
        // row), so the FK holds under any ambient scope; see recordAudit.
        assertThat(draft.companyId()).isEqualTo(companyId);
        assertThat(draft.details()).contains("PLATFORM_ADMIN");
    }

    @Test
    void whenGrantPlatformRoleAlreadyGrantedAudit_thenRecordsNothing() {
        UUID membershipId = UUID.randomUUID(); UUID roleId = UUID.randomUUID();
        CompanyUserEntity membership = new CompanyUserEntity();
        membership.setId(membershipId);
        doReturn(Optional.of(membership)).when(companyUserRepository).findById(membershipId);
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity platform =
                new br.com.fusionlf.ecm.identity.impl.entity.RoleEntity();
        platform.setId(roleId); platform.setCode("PLATFORM_ADMIN");
        platform.setType(br.com.fusionlf.ecm.identity.api.domain.RoleType.PLATFORM);
        doReturn(Optional.of(platform)).when(roleRepository).findByCode("PLATFORM_ADMIN");
        doReturn(true).when(companyUserRoleRepository).existsById(any());

        service.grantPlatformRole(membershipId, "PLATFORM_ADMIN", null);

        org.mockito.Mockito.verify(auditRecorder, org.mockito.Mockito.never())
                .record(any(AuditEventDraft.class));
    }

    @Test
    void whenCreateDirectRecorderFails_thenPropagates() {
        UUID companyId = UUID.randomUUID(); UUID userId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);
        UserEntity ue = new UserEntity(); ue.setId(userId);
        doReturn(Optional.of(ue)).when(userRepository).findById(userId);
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(UUID.randomUUID()); saved.setCompanyId(companyId); saved.setUserId(userId);
        saved.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));
        org.mockito.Mockito.doThrow(new AuditUnavailableException("audit unavailable"))
                .when(auditRecorder).record(any(AuditEventDraft.class));

        assertThatThrownBy(() -> service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), null))
                .isInstanceOf(AuditUnavailableException.class);
    }

    @Test
    void whenInviteAudit_thenRecordsCreatedWithResultCompany() {
        UUID companyId = UUID.randomUUID();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndEmail(any(), any());
        doReturn(Optional.empty()).when(userRepository).findByEmailLower("g@e.com");
        doReturn(new CompanyUserInviteService.InviteToken("a".repeat(64), "b".repeat(64), LocalDateTime.now().plusHours(72)))
                .when(inviteService).generate();
        UserEntity savedUser = new UserEntity(); savedUser.setId(UUID.randomUUID());
        doReturn(savedUser).when(userRepository).save(any(UserEntity.class));
        CompanyUserEntity savedCu = pendingEntity(UUID.randomUUID(), "b".repeat(64));
        savedCu.setCompanyId(companyId);
        doReturn(savedCu).when(companyUserRepository).save(any(CompanyUserEntity.class));
        doReturn(Optional.empty()).when(roleRepository).findByCode("COMPANY_MEMBER");

        service.invite(companyId, "G@E.com", "Guest", List.of("COMPANY_MEMBER"), UUID.randomUUID());

        AuditEventDraft draft = capturedAuditDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.COMPANY_USER_CREATED);
        assertThat(draft.companyId()).isNull();
        assertThat(draft.details()).doesNotContain("@").doesNotContain("password");
    }

    @Test
    void whenAcceptAudit_thenRecordsUpdatedWithResultCompany() {
        String raw = "a".repeat(64); String hash = "b".repeat(64);
        CompanyUserEntity entity = pendingEntity(UUID.randomUUID(), hash);
        UUID companyId = entity.getCompanyId();
        doReturn(hash).when(inviteService).hash(raw);
        doReturn(true).when(rateLimiter).tryAcquireByToken(hash);
        doReturn(Optional.of(entity)).when(companyUserRepository).findByInviteTokenHash(hash);
        doReturn(false).when(inviteService).isExpired(any());
        doReturn(entity).when(companyUserRepository).update(any());
        UserEntity userEntity = new UserEntity();
        userEntity.setId(entity.getUserId()); userEntity.setGlobalStatus(UserStatus.INVITED);
        doReturn(Optional.of(userEntity)).when(userRepository).findById(entity.getUserId());
        doReturn("$2a$10$hash").when(authenticationProvider).hash("Secret123");
        doReturn(userEntity).when(userRepository).update(any());

        service.accept(raw, "Secret123");

        AuditEventDraft draft = capturedAuditDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.COMPANY_USER_UPDATED);
        // Batch 5.1 (yellow-5): accept is not registration -- recorder resolves the tenant.
        assertThat(draft.companyId()).isNull();
        assertThat(draft.details()).doesNotContain("password").doesNotContain("Secret123");
    }

    // Batch 5.1 (red-2): two sequential writes to the same membership produce 2 rows with
    // distinct per-operation keys -- the natural key collided on the 2nd write.

    @Test
    void whenBlockTwiceAudit_thenTwoRowsWithDistinctKeys() {
        UUID id = UUID.randomUUID(); UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id); entity.setCompanyId(companyId); entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        doReturn(entity).when(companyUserRepository).update(any());

        service.block(id, null);
        entity.setStatus(CompanyUserStatus.ACTIVE);
        service.block(id, null);

        org.mockito.ArgumentCaptor<AuditEventDraft> captor =
                org.mockito.ArgumentCaptor.forClass(AuditEventDraft.class);
        org.mockito.Mockito.verify(auditRecorder, org.mockito.Mockito.times(2)).record(captor.capture());
        assertThat(captor.getAllValues()).hasSize(2)
                .allSatisfy(draft -> assertThat(draft.action())
                        .isEqualTo(AuditAction.COMPANY_USER_BLOCKED));
        assertThat(captor.getAllValues().get(0).idempotencyKey())
                .isNotEqualTo(captor.getAllValues().get(1).idempotencyKey());
    }

    // Batch 5.1 (orange-4): role rewrite emits GRANTED/REVOKED for the link diff.

    @Test
    void whenUpdateRewritesRolesAudit_thenGrantsAndRevokesDiff() {
        UUID id = UUID.randomUUID(); UUID companyId = UUID.randomUUID();
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(id); entity.setCompanyId(companyId); entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity)).when(companyUserRepository).findById(id);
        br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity oldLink =
                new br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity();
        br.com.fusionlf.ecm.identity.impl.entity.RoleEntity member = memberRole();
        oldLink.setCompanyUserId(id); oldLink.setRoleId(member.getId());
        doReturn(List.of(oldLink)).when(companyUserRoleRepository).findByCompanyUserId(id);
        doReturn(List.of(member)).when(roleRepository).findByIds(List.of(member.getId()));
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(entity).when(companyUserRepository).update(any());

        service.update(id, null, List.of("COMPANY_ADMIN"));

        org.mockito.ArgumentCaptor<AuditEventDraft> captor =
                org.mockito.ArgumentCaptor.forClass(AuditEventDraft.class);
        org.mockito.Mockito.verify(auditRecorder, org.mockito.Mockito.times(3)).record(captor.capture());
        java.util.List<AuditAction> actions = captor.getAllValues().stream()
                .map(AuditEventDraft::action).toList();
        assertThat(actions).contains(AuditAction.COMPANY_USER_ROLE_GRANTED,
                AuditAction.COMPANY_USER_ROLE_REVOKED, AuditAction.COMPANY_USER_UPDATED);
        assertThat(captor.getAllValues()).filteredOn(d -> d.action()
                        == AuditAction.COMPANY_USER_ROLE_GRANTED)
                .singleElement().satisfies(d -> assertThat(d.details()).contains("COMPANY_ADMIN"));
        assertThat(captor.getAllValues()).filteredOn(d -> d.action()
                        == AuditAction.COMPANY_USER_ROLE_REVOKED)
                .singleElement().satisfies(d -> assertThat(d.details()).contains("COMPANY_MEMBER"));
    }
}
