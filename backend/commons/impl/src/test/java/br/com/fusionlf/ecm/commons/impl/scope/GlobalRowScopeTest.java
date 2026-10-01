package br.com.fusionlf.ecm.commons.impl.scope;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link GlobalRowScope} — the one decision behind "may this caller touch this global row?".
 *
 * <p>It is a final class with a private constructor and no superclass, so nothing here needs a
 * mock: the probe and the refusal are plain collaborators passed in, and the state under test is
 * the {@link CompanyContext} ThreadLocal, set and cleared explicitly.</p>
 */
class GlobalRowScopeTest {

    private static final UUID TENANT_X = UUID.fromString("c4000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_Y = UUID.fromString("c4000000-0000-4000-8000-000000000002");
    private static final UUID TARGET = UUID.fromString("c4000000-0000-4000-8000-000000000011");

    private final Supplier<BaseException> outOfScope =
            () -> new TenantResourceNotFoundException("Resource not found");

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    private void tenantAdminOfX() {
        CompanyContext.set(TENANT_X, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
    }

    // ------------------------------------------------------------------ the platform keeps global reach

    @Test
    @DisplayName("PLATFORM_ADMIN is in scope for any global row, tenant claim or not")
    void whenPlatformAdmin_thenInScope() {
        CompanyContext.set(null, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        assertThatCode(() -> GlobalRowScope.requireWithinCallerTenant(
                TARGET, (caller, target) -> false, outOfScope)).doesNotThrowAnyException();

        CompanyContext.set(TENANT_Y, UUID.randomUUID(), List.of("PLATFORM_ADMIN", "COMPANY_ADMIN"));
        assertThatCode(() -> GlobalRowScope.requireWithinCallerTenant(
                TARGET, (caller, target) -> false, outOfScope)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("PLATFORM_ADMIN does not pay for the probe it does not need")
    void whenPlatformAdmin_thenProbeNotCalled() {
        AtomicInteger calls = new AtomicInteger();
        CompanyContext.set(TENANT_X, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));

        GlobalRowScope.requireWithinCallerTenant(TARGET, (caller, target) -> {
            calls.incrementAndGet();
            return true;
        }, outOfScope);

        assertThat(calls).as("a query per call on the platform path would be a real regression")
                .hasValue(0);
    }

    // ------------------------------------------------------------------ who is the platform

    /**
     * PLATFORM_SUPPORT is <b>not</b> the platform operator of a global row.
     *
     * <p>It holds {@code USER_READ} through the catalog's {@code read} set, so it reaches
     * {@code GET /internal/users/{id}} and {@code GET /internal/users/filter}; but
     * {@code isPlatformScope()} is true only for {@code PLATFORM_ADMIN}, so it is decided by
     * <b>possession</b> like any tenant actor. This narrowing was real but undeclared for a whole
     * cycle, and this is the cheap pin on the predicate itself: widening {@code isPlatformScope()}
     * to accept {@code PLATFORM_SUPPORT} — one {@code ||} in {@code GlobalRowScope} — turns these
     * two rows red before the question ever reaches an endpoint.</p>
     */
    @Test
    @DisplayName("PLATFORM_SUPPORT is NOT platform scope: possession decides for it")
    void whenPlatformSupport_thenNotPlatformScopeAndPossessionDecides() {
        CompanyContext.set(TENANT_X, UUID.randomUUID(), List.of("PLATFORM_SUPPORT"));
        assertThat(GlobalRowScope.isPlatformScope())
                .as("widening this to PLATFORM_SUPPORT would hand every support operator the whole "
                        + "global app_user table, which is the hole A-2 closed")
                .isFalse();

        assertThatThrownBy(() -> GlobalRowScope.requireWithinCallerTenant(
                TARGET, (caller, target) -> false, outOfScope))
                .as("out of scope -> refused, even for a role the catalog calls 'platform'")
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    @Test
    @DisplayName("PLATFORM_SUPPORT keeps what it could do: it reads the rows of ITS OWN tenant")
    void whenPlatformSupport_thenOwnTenantRowsStillInScope() {
        CompanyContext.set(TENANT_X, UUID.randomUUID(), List.of("PLATFORM_SUPPORT"));

        assertThatCode(() -> GlobalRowScope.requireWithinCallerTenant(
                TARGET, (caller, target) -> caller.equals(TENANT_X) && target.equals(TARGET), outOfScope))
                .as("the narrowing must remove reach over OTHER tenants, not the caller's own")
                .doesNotThrowAnyException();
    }

    // ------------------------------------------------------------------ fail closed

    @Test
    @DisplayName("a caller with roles but no tenant is REFUSED -- never in scope by default")
    void whenNoTenantContext_thenRefused() {
        CompanyContext.set(null, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> GlobalRowScope.requireWithinCallerTenant(TARGET, (caller, target) -> {
            calls.incrementAndGet();
            return true;                      // even a probe that says YES must not be consulted
        }, outOfScope))
                .isInstanceOf(TenantResourceNotFoundException.class);

        assertThat(calls)
                .as("with no scope there is nothing to compare; asking the probe would be the fail-open")
                .hasValue(0);
    }

    @Test
    @DisplayName("no context at all (no roles, no tenant) is refused too")
    void whenEmptyContext_thenRefused() {
        assertThatThrownBy(() -> GlobalRowScope.requireWithinCallerTenant(
                TARGET, (caller, target) -> true, outOfScope))
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    @Test
    @DisplayName("requireResolvedCallerTenant also fails closed, for paths with no single row")
    void whenNoTenantContextOnListPath_thenRefused() {
        CompanyContext.set(null, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        assertThatThrownBy(() -> GlobalRowScope.requireResolvedCallerTenant(outOfScope))
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    @Test
    @DisplayName("requireResolvedCallerTenant is a no-op for a caller that HAS a tenant")
    void whenTenantResolvedOnListPath_thenNoOp() {
        tenantAdminOfX();
        assertThatCode(() -> GlobalRowScope.requireResolvedCallerTenant(outOfScope))
                .doesNotThrowAnyException();
    }

    // ------------------------------------------------------------------ the probe decides the row

    @Test
    @DisplayName("in scope: the probe says the row belongs to the caller's tenant")
    void whenProbeSaysInside_thenAllowed() {
        tenantAdminOfX();
        assertThatCode(() -> GlobalRowScope.requireWithinCallerTenant(
                TARGET, (caller, target) -> caller.equals(TENANT_X) && target.equals(TARGET), outOfScope))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("out of scope: the probe says no")
    void whenProbeSaysOutside_thenRefused() {
        tenantAdminOfX();
        assertThatThrownBy(() -> GlobalRowScope.requireWithinCallerTenant(
                TARGET, (caller, target) -> false, outOfScope))
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    @Test
    @DisplayName("the probe receives the CALLER's tenant, never null")
    void whenProbeCalled_thenReceivesCallerTenant() {
        tenantAdminOfX();
        AtomicInteger calls = new AtomicInteger();

        GlobalRowScope.requireWithinCallerTenant(TARGET, (caller, target) -> {
            calls.incrementAndGet();
            assertThat(caller).isEqualTo(TENANT_X);
            assertThat(target).isEqualTo(TARGET);
            return true;
        }, outOfScope);

        assertThat(calls).hasValue(1);
    }

    @Test
    @DisplayName("a null target is out of scope, never a NullPointerException at the caller")
    void whenTargetIsNull_thenRefused() {
        tenantAdminOfX();
        assertThatThrownBy(() -> GlobalRowScope.requireWithinCallerTenant(
                null, (caller, target) -> true, outOfScope))
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    // ------------------------------------------------------------------ the refusal contract

    @Test
    @DisplayName("the refusal is exactly the exception the caller supplied, id never echoed")
    void whenRefused_thenTheCallersOwnException() {
        tenantAdminOfX();
        UUID probed = UUID.randomUUID();

        assertThatThrownBy(() -> GlobalRowScope.requireWithinCallerTenant(
                probed, (caller, target) -> false, outOfScope))
                .isInstanceOf(BaseException.class)
                .hasMessageNotContaining(probed.toString());
    }

    @Test
    @DisplayName("a missing probe or refusal supplier is a programming error, not a silent allow")
    void whenCollaboratorMissing_thenFailsLoud() {
        tenantAdminOfX();
        assertThatThrownBy(() -> GlobalRowScope.requireWithinCallerTenant(TARGET, null, outOfScope))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> GlobalRowScope.requireWithinCallerTenant(
                TARGET, (caller, target) -> true, null))
                .isInstanceOf(NullPointerException.class);
    }
}
