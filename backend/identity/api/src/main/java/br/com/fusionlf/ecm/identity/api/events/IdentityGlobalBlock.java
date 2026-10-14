package br.com.fusionlf.ecm.identity.api.events;

import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockOrigin;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a tenant membership is suspended by a <b>global</b> block decision
 * (SPEC B, audit {@code IDENTITY_GLOBAL_BLOCK}).
 *
 * <p>One event per effectively transitioned membership, carrying the tenant ({@code companyId})
 * and the producer ({@code origin}) so an auditor can tell a live platform decision from the
 * historical backfill. Like the other membership signals this event carries no authority and
 * no PII: the next request is denied because the membership row (and the {@code app_user} row)
 * no longer read {@code ACTIVE}, not because this delivery arrived. Payload is ids only; the
 * free-text block reason is deliberately not part of it.</p>
 */
public class IdentityGlobalBlock {

    private final UUID eventId;
    private final int version;
    private final UUID userId;
    private final UUID companyId;
    private final UUID companyUserId;
    private final GlobalBlockOrigin origin;
    private final UUID by;
    private final Instant at;

    public IdentityGlobalBlock(UUID userId, UUID companyId, UUID companyUserId,
                               GlobalBlockOrigin origin, UUID by) {
        this.eventId = UUID.randomUUID();
        this.version = 1;
        this.userId = userId;
        this.companyId = companyId;
        this.companyUserId = companyUserId;
        this.origin = origin;
        this.by = by;
        this.at = Instant.now();
    }

    public UUID getEventId() {
        return eventId;
    }

    public int getVersion() {
        return version;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public UUID getCompanyUserId() {
        return companyUserId;
    }

    public GlobalBlockOrigin getOrigin() {
        return origin;
    }

    public UUID getBy() {
        return by;
    }

    public Instant getAt() {
        return at;
    }

    public String idempotencyKey() {
        return companyUserId + ":global-block:v1";
    }
}
