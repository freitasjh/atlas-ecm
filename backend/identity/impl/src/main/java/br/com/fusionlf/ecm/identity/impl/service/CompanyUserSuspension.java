package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.SuspensionSource;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;

/**
 * The <b>single choke point</b> for every write of {@code SUSPENDED} with provenance
 * (SPEC B).
 *
 * <p>Rules, all enforced here and nowhere else:</p>
 * <ul>
 *   <li>only an effective transition {@code ACTIVE → SUSPENDED} writes
 *       {@code GLOBAL_BLOCK}; anything else returns {@code false} and touches nothing;</li>
 *   <li>a row that is already {@code SUSPENDED} is never remarked — its provenance stays
 *       whatever it was (including unknown), so the backfill cannot fabricate history;</li>
 *   <li>the target is always {@code SUSPENDED}, never {@code BLOCKED} and never
 *       {@code REMOVED} — the tenant-scoped {@code block}/{@code remove} paths keep their own
 *       statuses and never pass through here.</li>
 * </ul>
 *
 * <p>To verify the choke point holds, search for {@code SUSPENDED} assignments: every one
 * must be the {@code setStatus} call below. A second writer is a defect, not a variant.</p>
 */
public final class CompanyUserSuspension {

    private CompanyUserSuspension() {
    }

    /**
     * Suspends the membership for a global block when — and only when — it is currently
     * {@code ACTIVE}.
     *
     * @return {@code true} when the transition was applied, {@code false} when the row was
     *         left untouched (already suspended, blocked, removed or pending an invite)
     */
    public static boolean applyGlobalBlock(CompanyUserEntity entity) {
        if (entity == null) {
            return false;
        }
        if (entity.getStatus() != CompanyUserStatus.ACTIVE) {
            return false;
        }
        entity.setStatus(CompanyUserStatus.SUSPENDED);
        entity.setSuspensionSource(SuspensionSource.GLOBAL_BLOCK);
        return true;
    }

    /**
     * Clears the provenance when a membership leaves {@code SUSPENDED} for a status that must not
     * carry it. The conjunctive CHECK (V20261012001) forbids a non-{@code SUSPENDED} row with a
     * non-null source, so every exit from {@code SUSPENDED} — today only the tenant-scoped
     * {@code remove}, which moves it to {@code REMOVED} — routes through here rather than dropping
     * the column by hand and letting the database refuse the update with 23514.
     */
    public static void release(CompanyUserEntity entity) {
        if (entity != null) {
            entity.setSuspensionSource(null);
        }
    }
}
