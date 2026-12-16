package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.exception.LegalHoldException;

import java.util.UUID;

/**
 * Legal-hold write port (C-11/ADR-001, SPEC sections 3 and 5.5): the human
 * brake on the retention purge. Placement and release persist the hold row and
 * its {@code LEGAL_HOLD_PLACED} / {@code LEGAL_HOLD_RELEASED} audit line in the
 * SAME transaction (the recorder is fail-closed and joins the caller tx), so
 * the trail of who/when/why can never diverge from the row.
 *
 * <p>Actor and tenant scoping come from the ambient company context at the
 * impl; authorization is the frozen matrix of SPEC section 3: a tenant-wide
 * hold (3 targets null) is PLATFORM_ADMIN-only, a directed hold belongs to the
 * context tenant (or to any tenant for a platform actor), and a foreign target
 * by a non-platform actor answers the constant anti-oracle 404. Refusals are
 * the typed {@link LegalHoldException} reasons; malformed commands (blank
 * reason, half resource target, missing actor) are domain rejections.
 * {@code RetentionPolicyService} deliberately does not exist (SPEC section
 * 5.5): policy resolution is SQL and policies are born by seed.
 */
public interface LegalHoldService {

    /**
     * Places a hold and records {@code LEGAL_HOLD_PLACED} in the same tx.
     *
     * @return the persisted hold, projected
     * @throws LegalHoldException tenant-wide by non-platform (403), foreign
     *                            company by non-platform (404) or past expiry (422)
     */
    LegalHoldView place(LegalHoldPlaceCommand command) throws LegalHoldException;

    /**
     * Releases a hold (state transition, never DELETE) and records
     * {@code LEGAL_HOLD_RELEASED} in the same tx.
     *
     * @return the released hold, projected
     * @throws LegalHoldException nonexistent or foreign hold (404 anti-oracle),
     *                            tenant-wide hold by non-platform (403) or
     *                            already released (409)
     */
    LegalHoldView release(UUID holdId) throws LegalHoldException;
}
