package br.com.fusionlf.ecm.commons.impl.scope;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The <b>single</b> scope guard for rows that carry no {@code tenant_id} of their own — the
 * <i>global rows</i> of this system: {@code app_user} (tenancy lives in {@code company_user}) and
 * {@code company} (the row's own id <b>is</b> the tenant, and the caller's tenant is a claim).
 *
 * <p><b>Why one class.</b> Before it there were three ways to answer "may this caller touch this
 * row?", and they disagreed:</p>
 * <ol>
 *   <li>a narrowed code in the catalog ({@code USER_BLOCK_GLOBAL} → platform only) — which denies
 *       the <i>whole operation</i>, and is the right answer only when the operation is global by
 *       nature. It is a <b>different axis</b> and it stays: this class never replaces it;</li>
 *   <li>a possession check inside the service ({@code UserServiceImpl}, closed, {@code 404}
 *       without the id);</li>
 *   <li>an IDOR check inside the service ({@code CompanyServiceImpl}, <b>open</b> when the tenant
 *       context was null, and answering {@code 403} <b>with</b> the probed id).</li>
 * </ol>
 * <p>Two of the three decided the same invariant with opposite senses, and nothing in the code
 * said which one a new endpoint was supposed to use. Mechanism 2 and mechanism 3 now both come
 * from here, so a new endpoint has exactly one thing to learn: <b>a global row is in scope for a
 * tenant caller when the probe says so, and out of scope is answered as "absent"</b>.</p>
 *
 * <p><b>What this class decides</b>, and nothing else:</p>
 * <ul>
 *   <li>{@code PLATFORM_ADMIN} keeps global reach. It is the operator of a global row: a user who
 *       belongs to no tenant at all is reachable only from there, and {@code USER_BLOCK_GLOBAL}
 *       already reserved global reach to the platform.</li>
 *   <li>A caller with <b>no resolved tenant fails CLOSED</b>. There is no scope to compare
 *       against, so there is nothing to allow; the alternative — comparing {@code null} and
 *       letting the request through — is the fail-open this class exists to remove. The product
 *       never mints a non-platform token without {@code company_id} today, which is exactly why
 *       the fail-open survived every review.</li>
 *   <li>Out of scope raises the caller's <b>own</b> "absent" answer, so the pair "exists in
 *       another tenant" / "does not exist" is byte-identical by construction instead of by
 *       convention. The supplier is the mechanism: a caller cannot pass a different exception for
 *       the two paths, and no id is ever interpolated (an echoed id is what lets a tenant compare
 *       two probes and learn which one exists).</li>
 * </ul>
 *
 * <p>Not this class's business: which <i>operation</i> a role may invoke (the catalog), and what a
 * tenant may <i>list</i> (a filter has no single row to refuse, so a list is scoped by its
 * query — through {@link #requireResolvedCallerTenant} for the fail-closed part).</p>
 */
public final class GlobalRowScope {

    private GlobalRowScope() {
    }

    /**
     * Whether the caller holds the platform's global reach. A caller that is not the platform is a
     * tenant actor, and a tenant actor only ever reaches a global row through its own tenant.
     */
    public static boolean isPlatformScope() {
        return CompanyContext.isPlatformAdmin();
    }

    /**
     * Fails closed when the caller's tenant is unresolved. Used by the paths that have no single
     * target row to refuse — a scoped <i>list</i>, for instance — where the absence of a scope
     * must still deny rather than widen.
     */
    public static void requireResolvedCallerTenant(Supplier<? extends BaseException> outOfScope) {
        Objects.requireNonNull(outOfScope, "outOfScope must not be null");
        if (CompanyContext.getCurrentCompanyId() == null) {
            throw outOfScope.get();
        }
    }

    /**
     * Requires the target global row to be inside the caller's tenant scope, or raises the
     * caller's own "absent" answer.
     *
     * @param targetId  the global row the caller named; {@code null} is out of scope, never in scope
     * @param probe     how <b>this</b> resource type expresses "belongs to the caller's tenant":
     *                  a {@code company_user} membership for {@code app_user}, the row's own id for
     *                  {@code company}. The probe is the only thing a caller supplies, so the
     *                  decision (platform reach, fail-closed, refusal) cannot diverge per service.
     * @param outOfScope the <b>same</b> answer the service raises when the row simply does not
     *                   exist. Passing one supplier for both is what makes the anti-oracle
     *                   structural instead of a convention a future edit can break.
     */
    public static void requireWithinCallerTenant(UUID targetId,
                                                ScopeProbe probe,
                                                Supplier<? extends BaseException> outOfScope) {
        Objects.requireNonNull(probe, "probe must not be null");
        Objects.requireNonNull(outOfScope, "outOfScope must not be null");
        if (isPlatformScope()) {
            return;
        }
        UUID callerCompanyId = CompanyContext.getCurrentCompanyId();
        if (callerCompanyId == null) {
            throw outOfScope.get();
        }
        if (targetId == null || !probe.isWithinCallerTenant(callerCompanyId, targetId)) {
            throw outOfScope.get();
        }
    }

    /** How a resource type says "this row belongs to that tenant". Never receives {@code null}. */
    @FunctionalInterface
    public interface ScopeProbe {
        boolean isWithinCallerTenant(UUID callerCompanyId, UUID targetId);
    }
}
