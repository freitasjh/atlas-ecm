package br.com.fusionlf.ecm.identity.api.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a tenant membership is <b>blocked</b> (SPEC §5.1, RF-SEC-16).
 *
 * <p>This event is a maintenance signal, <b>never an authorization authority</b>:
 * the next request is denied because {@code AclMembershipStatusProvider} reads
 * {@code company_user.status = 'ACTIVE'} on every request, not because the event
 * was delivered. Grant rows are kept <b>dormant</b>; this delivery performs no
 * purge. Reactivation is re-evaluated from the existing rows and grants nothing
 * implicitly.</p>
 *
 * <p>Payload is minimal and PII-free: the free-text block reason is deliberately
 * <b>not</b> part of the event. Idempotency key is deterministic
 * ({@code {companyUserId}:membership:blocked:v1}).</p>
 */
public class CompanyMembershipBlocked {

    private final UUID eventId;
    private final int version;
    private final UUID companyId;
    private final UUID companyUserId;
    private final UUID by;
    private final Instant at;

    public CompanyMembershipBlocked(UUID companyId, UUID companyUserId, UUID by) {
        this.eventId = UUID.randomUUID();
        this.version = 1;
        this.companyId = companyId;
        this.companyUserId = companyUserId;
        this.by = by;
        this.at = Instant.now();
    }

    public UUID getEventId() {
        return eventId;
    }

    public int getVersion() {
        return version;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public UUID getCompanyUserId() {
        return companyUserId;
    }

    public UUID getBy() {
        return by;
    }

    public Instant getAt() {
        return at;
    }

    public String idempotencyKey() {
        return companyUserId + ":membership:blocked:v1";
    }
}
