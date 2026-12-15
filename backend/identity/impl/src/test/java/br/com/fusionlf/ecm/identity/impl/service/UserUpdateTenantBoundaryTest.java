package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.infra.security.RateLimiter;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * acl-user-update-cross-tenant (A-1) — {@code PUT /internal/users/{id}}.
 *
 * <p>{@code app_user} is a GLOBAL row: it carries no {@code tenant_id} and the tenancy lives in
 * {@code company_user}. {@link UserServiceImpl#update} resolved its target with a bare
 * {@code repository.findById(id)}, so a {@code COMPANY_ADMIN} of tenant X renamed an
 * {@code app_user} whose only membership was in tenant Y — measured at HTTP 200 with the row
 * changed in the database.</p>
 *
 * <p>The refusal lives in the <b>service</b>, not in an interceptor, so {@code verify(never())}
 * is the honest proof here: the write is downstream of the guard in the same call, and a Mockito
 * {@code never()} on the repository cannot be satisfied by an interceptor short-circuit.</p>
 *
 * <p>What must NOT change: a {@code COMPANY_ADMIN} keeps updating the members of its own tenant,
 * including a person who also belongs to other tenants; {@code PLATFORM_ADMIN} keeps global reach
 * over {@code app_user}, the capability {@code USER_BLOCK_GLOBAL} already reserved to it.</p>
 */
@ExtendWith(MockitoExtension.class)
class UserUpdateTenantBoundaryTest {

    private static final UUID TENANT_X = UUID.fromString("a1000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_Y = UUID.fromString("a1000000-0000-4000-8000-000000000002");

    @Mock
    private UserRepository userRepository;

    @Mock
    private CompanyUserRepository companyUserRepository;

    @Mock
    private AuthenticationProvider authenticationProvider;

    @Mock
    private RateLimiter rateLimiter;

    @Mock
    private AuditRecorder auditRecorder;

    @Mock
    private br.com.fusionlf.ecm.identity.impl.service.GlobalBlockCascader cascader;

    @InjectMocks
    private UserServiceImpl service;

    private UserEntity existing(UUID id, String name) {
        UserEntity entity = new UserEntity();
        entity.setId(id);
        entity.setEmail("someone@example.invalid");
        entity.setName(name);
        entity.setGlobalStatus(UserStatus.ACTIVE);
        return entity;
    }

    private void callerIsCompanyAdminOf(UUID tenantId) {
        CompanyContext.set(tenantId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
    }

    private void callerIsPlatformAdmin() {
        CompanyContext.set(TENANT_X, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
    }

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    // ------------------------------------------------------------------ the breach, now refused

    @Test
    @DisplayName("COMPANY_ADMIN of X renaming a user of tenant Y is refused and NOTHING is written")
    void whenCompanyAdminRenamesUserOfAnotherTenant_thenDeniedAndNothingWritten() {
        UUID victim = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(existing(victim, "Victim Admin"))).when(userRepository).findById(victim);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, victim);

        assertThatThrownBy(() -> service.update(victim, "HIJACKED", null))
                .isInstanceOf(UserNotFoundException.class);

        verify(userRepository, never()).update(any(UserEntity.class));
    }

    @Test
    @DisplayName("a target with NO membership in the caller's tenant is refused: absent scope is absent rights")
    void whenTargetHasNoMembershipInCallerTenant_thenDenied() {
        UUID orphan = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(existing(orphan, "No Membership Person"))).when(userRepository).findById(orphan);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, orphan);

        assertThatThrownBy(() -> service.update(orphan, "HIJACKED-ORPHAN", null))
                .isInstanceOf(UserNotFoundException.class);

        verify(userRepository, never()).update(any(UserEntity.class));
    }

    @Test
    @DisplayName("a caller with NO resolved tenant is refused -- the guard fails closed, never open")
    void whenCallerHasNoTenantContext_thenDenied() {
        UUID target = UUID.randomUUID();
        CompanyContext.set(null, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(existing(target, "Someone"))).when(userRepository).findById(target);

        assertThatThrownBy(() -> service.update(target, "Renamed", null))
                .isInstanceOf(UserNotFoundException.class);

        verify(companyUserRepository, never()).existsByCompanyIdAndUserId(any(), any());
        verify(userRepository, never()).update(any(UserEntity.class));
    }

    // ------------------------------------------------------------------ anti-oracle

    @Test
    @DisplayName("cross-tenant and 'does not exist' are the SAME exception and the SAME message")
    void whenCrossTenant_thenRefusalIsIndistinguishableFromNotFound() {
        UUID victim = UUID.randomUUID();
        UUID missing = UUID.randomUUID();

        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(existing(victim, "Victim Admin"))).when(userRepository).findById(victim);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, victim);

        Throwable crossTenant = catchThrowable(() -> service.update(victim, "probe", null));

        doReturn(Optional.empty()).when(userRepository).findById(missing);
        Throwable notFound = catchThrowable(() -> service.update(missing, "probe", null));

        assertThat(crossTenant)
                .as("a refused cross-tenant probe must not reveal that the resource exists")
                .isInstanceOf(notFound.getClass())
                .hasMessage(notFound.getMessage());
    }

    // ------------------------------------------------------------------ the legitimate path survives

    @Test
    @DisplayName("COMPANY_ADMIN of X still renames a member of its OWN tenant")
    void whenCompanyAdminRenamesMemberOfOwnTenant_thenSuccess() {
        UUID member = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(existing(member, "Old Name"))).when(userRepository).findById(member);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, member);
        doReturn(existing(member, "New Name")).when(userRepository).update(any(UserEntity.class));

        User result = service.update(member, "New Name", null);

        assertThat(result.getName()).isEqualTo("New Name");
        verify(userRepository).update(any(UserEntity.class));
    }

    @Test
    @DisplayName("a person who belongs to SEVERAL tenants is updatable from ANY of them")
    void whenTargetBelongsToSeveralTenants_thenUpdatableFromEither() {
        UUID shared = UUID.randomUUID();

        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(existing(shared, "Old Name"))).when(userRepository).findById(shared);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, shared);
        doReturn(existing(shared, "By X")).when(userRepository).update(any(UserEntity.class));

        assertThat(service.update(shared, "By X", null).getName()).isEqualTo("By X");

        callerIsCompanyAdminOf(TENANT_Y);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_Y, shared);
        doReturn(existing(shared, "By Y")).when(userRepository).update(any(UserEntity.class));

        assertThat(service.update(shared, "By Y", null).getName()).isEqualTo("By Y");
    }

    @Test
    @DisplayName("PLATFORM_ADMIN keeps global reach over app_user, including a user with no membership")
    void whenPlatformAdminRenamesAnyUser_thenSuccessWithoutConsultingTenant() {
        UUID orphan = UUID.randomUUID();
        callerIsPlatformAdmin();
        UserEntity renamed = existing(orphan, "Fixed By Platform");
        renamed.setUsername("fixed_by_platform");
        doReturn(Optional.of(existing(orphan, "No Membership Person"))).when(userRepository).findById(orphan);
        doReturn(renamed).when(userRepository).update(any(UserEntity.class));

        User result = service.update(orphan, "Fixed By Platform", "fixed_by_platform");

        assertThat(result.getName()).isEqualTo("Fixed By Platform");
        assertThat(result.getUsername()).isEqualTo("fixed_by_platform");
        verify(userRepository).update(any(UserEntity.class));
        verify(companyUserRepository, never()).existsByCompanyIdAndUserId(any(), any());
    }

    @Test
    @DisplayName("a PLATFORM_ADMIN may still rename a user of a tenant other than the one in its token")
    void whenPlatformAdminActsOutsideItsOwnTenant_thenSuccess() {
        UUID victim = UUID.randomUUID();
        callerIsPlatformAdmin();
        doReturn(Optional.of(existing(victim, "Victim Admin"))).when(userRepository).findById(victim);
        doReturn(existing(victim, "Fixed By Platform")).when(userRepository).update(any(UserEntity.class));

        assertThat(service.update(victim, "Fixed By Platform", null).getName()).isEqualTo("Fixed By Platform");
    }

    // ------------------------------------------------------------------ untouched rules

    @Test
    @DisplayName("a missing target is still a plain 404 and never reaches the scope query")
    void whenTargetMissing_thenNotFoundWithoutScopeQuery() {
        UUID missing = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.empty()).when(userRepository).findById(missing);

        assertThatThrownBy(() -> service.update(missing, "Renamed", null))
                .isInstanceOf(UserNotFoundException.class);

        verify(companyUserRepository, never()).existsByCompanyIdAndUserId(any(), any());
        verify(userRepository, never()).update(any(UserEntity.class));
    }

    @Test
    @DisplayName("name validation still runs before the write on an in-tenant target")
    void whenInTenantNameTooShort_thenValidationStillApplies() {
        UUID member = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(existing(member, "Old Name"))).when(userRepository).findById(member);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, member);

        assertThatThrownBy(() -> service.update(member, "A", null))
                .isInstanceOf(br.com.fusionlf.ecm.commons.api.exceptions.DomainException.class);

        verify(userRepository, never()).update(any(UserEntity.class));
    }

    private Throwable catchThrowable(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable) {
        try {
            callable.call();
            throw new AssertionError("expected the call to be refused");
        } catch (Throwable t) {
            return t;
        }
    }
}
