package br.com.fusionlf.ecm.identity.api.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a membership reaches <b>ACTIVE</b> (ADR-022 rev.3, RF-03).
 *
 * <p>Why the event exists: every active membership owns a materialised personal folder
 * ("Meus Documentos"). The folder is owned by {@code document} and the personal area policy by
 * {@code access-control}; {@code identity} must not know either. So {@code identity} only announces
 * that a membership is now active, and the consumer in {@code document} provisions the folder in the
 * <b>same transaction</b> (never lazily). No ACL decision and no folder shape travel in the
 * payload.</p>
 *
 * <p>Delivery is synchronous, in the caller's transaction: a plain Spring {@code @EventListener}
 * runs on the publishing thread, so the membership is never committed without its personal folder,
 * and a provisioning failure rolls the membership back (fail-closed) instead of leaving an active
 * member without a Drive area (INV-B1-3).</p>
 *
 * <p>Payload is minimal and PII-free (ids only). The idempotency key is deterministic per
 * membership ({@code {companyUserId}:membership-activated:v1}), so a redelivery — or a re-promotion
 * through {@code update} — is a no-op through {@code processed_event} instead of a duplicated
 * folder.</p>
 */
public class TenantMembershipActivated {

    private final UUID eventId;
    private final int version;
    private final UUID companyId;
    private final UUID companyUserId;
    private final UUID by;
    private final Instant at;

    public TenantMembershipActivated(UUID companyId, UUID companyUserId, UUID by) {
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

    /** Actor that activated the membership, or {@code null} when there is no human actor in context. */
    public UUID getBy() {
        return by;
    }

    public Instant getAt() {
        return at;
    }

    public String idempotencyKey() {
        return companyUserId + ":membership-activated:v1";
    }
}
