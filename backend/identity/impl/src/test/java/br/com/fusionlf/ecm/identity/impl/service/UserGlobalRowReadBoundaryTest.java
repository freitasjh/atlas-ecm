package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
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
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * acl-global-row-scope (A-2) — {@code GET /internal/users/{id}} and the possession guard it
 * must share with {@code PUT /internal/users/{id}}.
 *
 * <p>Measured before the fix: {@code findById} resolved a bare {@code repository.findById(id)} on
 * a table with no {@code tenant_id}, so a {@code COMPANY_ADMIN} of tenant X received the domain
 * of an {@code app_user} whose only membership was in tenant Y (HTTP 200, PII in the DTO). The
 * guard that closes the write path already existed for {@code update}; the read path simply did
 * not have it, which is the "three spellings" defect in its purest form: the same invariant, two
 * decisions, one of them missing.</p>
 *
 * <p>What must NOT change: a {@code COMPANY_ADMIN} keeps reading the members of its own tenant;
 * {@code PLATFORM_ADMIN} keeps global reach, including over an {@code app_user} that belongs to no
 * tenant at all.</p>
 */
@ExtendWith(MockitoExtension.class)
class UserGlobalRowReadBoundaryTest {

    private static final UUID TENANT_X = UUID.fromString("a4000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_Y = UUID.fromString("a4000000-0000-4000-8000-000000000002");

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

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    private UserEntity entity(UUID id, String name) {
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

    // ------------------------------------------------------------------ the breach being closed

    @Test
    @DisplayName("A-2: a COMPANY_ADMIN of X does NOT read an app_user that only belongs to Y")
    void whenTargetHasNoMembershipInCallerTenant_thenNotFound() {
        UUID victim = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(entity(victim, "Victim Y"))).when(userRepository).findById(victim);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, victim);

        assertThatThrownBy(() -> service.findById(victim))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    @DisplayName("A-2: the refusal carries no id, so two probes cannot be told apart")
    void whenRefused_thenMessageCarriesNoId() {
        UUID victim = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(entity(victim, "Victim Y"))).when(userRepository).findById(victim);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, victim);

        assertThatThrownBy(() -> service.findById(victim))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageNotContaining(victim.toString());
    }

    @Test
    @DisplayName("A-2: a target with no membership in ANY tenant is refused for a tenant admin")
    void whenTargetHasNoMembershipAtAll_thenNotFound() {
        UUID orphan = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(entity(orphan, "Orphan"))).when(userRepository).findById(orphan);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, orphan);

        assertThatThrownBy(() -> service.findById(orphan))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    @DisplayName("A-2: the refusal is the same exception the 'does not exist' path raises")
    void whenRefused_thenSameShapeAsMissing() {
        UUID victim = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(entity(victim, "Victim Y"))).when(userRepository).findById(victim);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, victim);
        doReturn(Optional.empty()).when(userRepository).findById(missing);

        String refused = catchMessage(() -> service.findById(victim));
        String absent = catchMessage(() -> service.findById(missing));

        assertThat(refused)
                .as("an anti-oracle made of two different literals is still an oracle")
                .isEqualTo(absent);
    }

    // ------------------------------------------------------------------ the fail-closed direction

    @Test
    @DisplayName("the guard fails CLOSED: a tenant admin with no resolved company is refused")
    void whenNoTenantContext_thenNotFound() {
        UUID anyUser = UUID.randomUUID();
        // roles present, company_id null: the exact shape that made checkIdor fail open in company
        CompanyContext.set(null, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        doReturn(Optional.of(entity(anyUser, "Anyone"))).when(userRepository).findById(anyUser);

        assertThatThrownBy(() -> service.findById(anyUser))
                .isInstanceOf(UserNotFoundException.class);
    }

    // ------------------------------------------------------------------ the legitimate paths survive

    @Test
    @DisplayName("CONTROL: a COMPANY_ADMIN of X still reads a member of its OWN tenant")
    void whenTargetIsMemberOfCallerTenant_thenReturned() {
        UUID colleague = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(entity(colleague, "Colleague X"))).when(userRepository).findById(colleague);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, colleague);

        User result = service.findById(colleague);

        assertThat(result.getId()).isEqualTo(colleague);
        assertThat(result.getName()).isEqualTo("Colleague X");
    }

    @Test
    @DisplayName("CONTROL: a person who belongs to SEVERAL tenants is readable from either")
    void whenTargetBelongsToSeveralTenants_thenReadableFromEither() {
        UUID shared = UUID.randomUUID();
        doReturn(Optional.of(entity(shared, "Shared"))).when(userRepository).findById(shared);

        callerIsCompanyAdminOf(TENANT_X);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_X, shared);
        assertThat(service.findById(shared).getId()).isEqualTo(shared);

        callerIsCompanyAdminOf(TENANT_Y);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(TENANT_Y, shared);
        assertThat(service.findById(shared).getId()).isEqualTo(shared);
    }

    @Test
    @DisplayName("CONTROL: PLATFORM_ADMIN keeps global reach, an orphan user included")
    void whenPlatformAdmin_thenGlobalReach() {
        UUID victim = UUID.randomUUID();
        UUID orphan = UUID.randomUUID();
        CompanyContext.set(null, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        doReturn(Optional.of(entity(victim, "Victim Y"))).when(userRepository).findById(victim);
        doReturn(Optional.of(entity(orphan, "Orphan"))).when(userRepository).findById(orphan);

        assertThat(service.findById(victim).getId()).isEqualTo(victim);
        assertThat(service.findById(orphan).getId()).isEqualTo(orphan);
    }

    // ------------------------------------------------------------------ cost of the guard

    @Test
    @DisplayName("a missing id is answered without paying the scope query")
    void whenTargetMissing_thenNotFoundWithoutScopeQuery() {
        UUID missing = UUID.randomUUID();
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.empty()).when(userRepository).findById(missing);

        assertThatThrownBy(() -> service.findById(missing))
                .isInstanceOf(UserNotFoundException.class);
        verify(companyUserRepository, never()).existsByCompanyIdAndUserId(TENANT_X, missing);
    }

    // ------------------------------------------------------------------ the list

    @Test
    @DisplayName("A-2: the list of a tenant admin is scoped to its own tenant, exact total")
    void whenListForTenantAdmin_thenScopedToItsOwnTenant() {
        callerIsCompanyAdminOf(TENANT_X);
        Pageable pageable = PageRequest.of(0, 20);
        doReturn(new PageImpl<>(List.of(entity(UUID.randomUUID(), "Colleague")), pageable, 1))
                .when(userRepository).findInScopeOf(eq(TENANT_X), isNull(), isNull(), any(Pageable.class));

        Page<User> page = service.findAll(null, null, pageable);

        assertThat(page.getTotalElements()).isEqualTo(1);
        verify(userRepository).findInScopeOf(eq(TENANT_X), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("A-2: a tenant admin with no resolved tenant gets a refusal, not the whole table")
    void whenListWithoutTenantContext_thenRefused() {
        CompanyContext.set(null, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        Pageable pageable = PageRequest.of(0, 20);

        assertThatThrownBy(() -> service.findAll(null, null, pageable))
                .isInstanceOf(UserNotFoundException.class);

        verify(userRepository, never()).findInScopeOf(any(), any(), any(), any(Pageable.class));
    }

    @Test
    @DisplayName("A-2 CONTROL: PLATFORM_ADMIN keeps the global list, unnarrowed")
    void whenListForPlatformAdmin_thenGlobal() {
        CompanyContext.set(null, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        Pageable pageable = PageRequest.of(0, 20);
        doReturn(new PageImpl<>(List.of(entity(UUID.randomUUID(), "Anyone")), pageable, 1))
                .when(userRepository).findInScopeOf(isNull(), any(), any(), any(Pageable.class));

        Page<User> page = service.findAll(null, null, pageable);

        assertThat(page.getTotalElements()).isEqualTo(1);
        verify(userRepository).findInScopeOf(isNull(), any(), any(), any(Pageable.class));
    }

    private String catchMessage(Runnable call) {
        try {
            call.run();
            throw new AssertionError("expected a UserNotFoundException");
        } catch (UserNotFoundException e) {
            return e.getClass().getName() + "|" + e.getMessage();
        }
    }
}
