package br.com.fusionlf.ecm.identity.api.domain;

import java.util.UUID;

/**
 * Outcome of one {@code applyNextChunk} call of the global-block backfill.
 *
 * <p>{@code nextCursor} is the last company processed, to be passed back as the
 * {@code afterCompanyId} of the next call; {@code done} is true when the chunk came back
 * short, i.e. no company is left behind the cursor. A chunk failure throws instead of
 * returning a partial result, so the cursor the caller holds always points at the last
 * fully committed company — resume is replaying from there.</p>
 */
public record GlobalBlockBackfillResult(
        int processedCompanies,
        int suspendedMemberships,
        UUID nextCursor,
        boolean done
) {
}
