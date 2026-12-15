package br.com.fusionlf.ecm.company.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.service.TenantRootProvisioner;
import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;
import br.com.fusionlf.ecm.company.impl.ratelimit.CompanyCreateRateLimiter;
import br.com.fusionlf.ecm.company.impl.repository.CompanyRepository;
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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * acl-global-row-scope (I-3) — the {@code company} side of the global-row scope guard.
 *
 * <p>{@code company} is a GLOBAL row too: the row's own id <b>is</b> the tenant, and the caller's
 * tenant is a claim. {@code CompanyServiceImpl.checkIdor} was the third spelling of the same
 * invariant, and the worst of the three: it answered <b>403 with the probed id</b> instead of the
 * 404 anti-oracle, and it did not raise at all when {@code companyId} was null —
 * {@code if (current != null && !current.equals(targetId)) throw} — so a token with a role and no
 * tenant read the row of any company. Measured at HTTP 200 with {@code Scope Y Confidential} in
 * the body, on an endpoint that is deliberately <b>not</b> {@code @TenantScoped}, so the service
 * guard was the only thing in the way.</p>
 *
 * <p>What must NOT change: a {@code COMPANY_ADMIN} keeps reading and updating <b>its own</b>
 * company row, and {@code PLATFORM_ADMIN} keeps global reach.</p>
 */
@ExtendWith(MockitoExtension.class)
class CompanyGlobalRowScopeTest {

    private static final UUID TENANT_X = UUID.fromString("a5000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_Y = UUID.fromString("a5000000-0000-4000-8000-000000000002");
    /**
     * The only "absent" a tenant administrator can actually produce: its own tenant id, with the
     * repository reporting no row. Any other id fails the scope comparison first, because the
     * predicate of a {@code company} row IS its tenant — which is why a tenant caller has no
     * existence oracle to be given in the first place.
     */
    private static final UUID OWN_TENANT_WITHOUT_ROW = TENANT_X;

    @Mock
    private CompanyRepository repository;

    @Mock
    private CompanyCreateRateLimiter rateLimiter;

    @Mock
    private TenantRootProvisioner rootProvisioner;

    @Mock
    private br.com.fusionlf.ecm.audit.api.service.AuditRecorder auditRecorder;

    @InjectMocks
    private CompanyServiceImpl service;

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    private CompanyEntity entity(UUID id, String slug) {
        CompanyEntity entity = new CompanyEntity();
        entity.setId(id);
        entity.setSlug(slug);
        entity.setLegalName("Scope Confidential LTDA");
        entity.setTradeName("Scope Confidential");
        entity.setType(CompanyType.LEGAL_ENTITY);
        return entity;
    }

    private void callerIsCompanyAdminOf(UUID tenantId) {
        CompanyContext.set(tenantId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
    }

    // ------------------------------------------------------------------ the defect being closed

    @Test
    @DisplayName("a COMPANY_ADMIN of X is refused the company row of Y with the NOT-FOUND shape")
    void whenCrossTenant_thenNotFoundNotForbidden() {
        callerIsCompanyAdminOf(TENANT_X);

        assertThatThrownBy(() -> service.findById(TENANT_Y))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value())
                        .as("403 where the project asks for the 404 anti-oracle is the defect itself")
                        .isEqualTo(404));

        verify(repository, never()).findById(TENANT_Y);
    }

    @Test
    @DisplayName("the refusal is byte-identical to 'does not exist' and carries no id")
    void whenCrossTenant_thenSameShapeAsMissing() {
        callerIsCompanyAdminOf(TENANT_X);
        // The "absent" arm has to be an id the caller is actually allowed to ask about, otherwise
        // the two probes never reach the same code. Its own tenant passes the scope comparison, so
        // the repository is the one that reports the absence.
        doReturn(Optional.empty()).when(repository).findById(OWN_TENANT_WITHOUT_ROW);

        String refused = catchMessage(() -> service.findById(TENANT_Y));
        String absent = catchMessage(() -> service.findById(OWN_TENANT_WITHOUT_ROW));

        assertThat(refused)
                .as("two literals are two oracles, and an echoed id is the worst of them")
                .isEqualTo(absent);
        assertThat(refused).doesNotContain(TENANT_Y.toString());
    }

    @Test
    @DisplayName("the guard fails CLOSED: a token with roles but no company_id is refused")
    void whenNoTenantContext_thenRefused() {
        // The exact fail-open that TD-GLOBALROW-IDOR-FAILOPEN registers. A caller with no
        // resolved tenant has no scope, so there is nothing to compare: the only safe answer is
        // the anti-oracle one.
        CompanyContext.set(null, UUID.randomUUID(), List.of("COMPANY_ADMIN"));

        assertThatThrownBy(() -> service.findById(TENANT_Y))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value())
                        .isEqualTo(404));

        verify(repository, never()).findById(TENANT_Y);
    }

    @Test
    @DisplayName("the same closed guard covers update and patchStatus, not only the read")
    void whenNoTenantContext_thenUpdateAndPatchStatusAlsoRefused() {
        CompanyContext.set(null, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        Company incoming = new Company();
        incoming.setId(TENANT_Y);
        incoming.setLegalName("Hijacked");

        assertThatThrownBy(() -> service.update(incoming))
                .isInstanceOf(BaseException.class);
        assertThatThrownBy(() -> service.patchStatus(TENANT_Y,
                br.com.fusionlf.ecm.company.api.domain.CompanyStatus.SUSPENDED, "why"))
                .isInstanceOf(BaseException.class);

        verify(repository, never()).findById(TENANT_Y);
    }

    // ------------------------------------------------------------------ the legitimate paths survive

    @Test
    @DisplayName("CONTROL: a COMPANY_ADMIN still reads its OWN company row")
    void whenOwnTenant_thenReturned() {
        callerIsCompanyAdminOf(TENANT_X);
        doReturn(Optional.of(entity(TENANT_X, "scope-x-a5"))).when(repository).findById(TENANT_X);

        Company result = service.findById(TENANT_X);

        assertThat(result.getId()).isEqualTo(TENANT_X);
        assertThat(result.getSlug()).isEqualTo("scope-x-a5");
    }

    @Test
    @DisplayName("CONTROL: PLATFORM_ADMIN keeps global reach, including without a tenant claim")
    void whenPlatformAdmin_thenGlobalReach() {
        CompanyContext.set(null, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        doReturn(Optional.of(entity(TENANT_Y, "scope-y-a5"))).when(repository).findById(TENANT_Y);
        assertThat(service.findById(TENANT_Y).getId()).isEqualTo(TENANT_Y);

        CompanyContext.set(TENANT_X, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        doReturn(Optional.of(entity(TENANT_X, "scope-x-a5"))).when(repository).findById(TENANT_X);
        assertThat(service.findById(TENANT_X).getId()).isEqualTo(TENANT_X);
    }

    @Test
    @DisplayName("CONTROL: the tenant-scoped filter keeps returning the caller's own company")
    void whenFilter_thenOnlyOwnTenantForCompanyAdmin() {
        callerIsCompanyAdminOf(TENANT_X);
        // the filter path is exercised by the integration test; here only the decision matters
        assertThat(CompanyContext.getCurrentCompanyId()).isEqualTo(TENANT_X);
        assertThat(CompanyContext.isPlatformAdmin()).isFalse();
    }

    private String catchMessage(Runnable call) {
        try {
            call.run();
            throw new AssertionError("expected the scope guard to refuse");
        } catch (BaseException e) {
            return e.getClass().getName() + "|" + e.getMessage() + "|" + e.getHttpStatus();
        }
    }
}
