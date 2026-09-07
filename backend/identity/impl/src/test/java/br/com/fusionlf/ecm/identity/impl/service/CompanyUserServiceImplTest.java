package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.CompanyUserNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.InviteExpiredException;
import br.com.fusionlf.ecm.identity.api.exception.InviteNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.TenantAccessDeniedException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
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
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;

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

    @Test
    void whenInvite_thenReturnPendingWithToken() {
        UUID companyId = UUID.randomUUID();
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
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndEmail(any(), any());

        assertThatThrownBy(() -> service.invite(companyId, "g@e.com", "Guest", List.of(), null))
                .isInstanceOf(UserAlreadyExistsException.class);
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
                .isInstanceOf(TenantAccessDeniedException.class);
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
        doReturn(page).when(companyUserRepository).findByCompanyId(any(), any());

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

    @Test
    void whenCreateDirect_thenReturnActiveWithRoleLink() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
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
        doReturn(Optional.of(adminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, userId);

        assertThatThrownBy(() -> service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), null))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void whenCreateDirect_thenThrowWhenRoleMissing() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        doReturn(Optional.empty()).when(roleRepository).findByCode("COMPANY_ADMIN");

        assertThatThrownBy(() -> service.createDirect(companyId, userId, List.of("COMPANY_ADMIN"), null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenCreateDirect_thenThrowWhenPlatformRole() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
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
}
