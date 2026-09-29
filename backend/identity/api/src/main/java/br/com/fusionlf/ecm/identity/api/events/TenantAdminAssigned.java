package br.com.fusionlf.ecm.identity.api.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a membership is created <b>with the tenant administrator role</b>
 * (bug {@code acl-seed-tenant-no-root}, class (c) second half).
 *
 * <p>Why the event exists: onboarding the first administrator of a tenant created through
 * {@code POST /internal/companies} left the tenant with a physical root but with no usable root
 * ACL, so every content route answered {@code 503 ROOT_REPAIR_REQUIRED} ({@code noValidManage})
 * forever. The root ACL is owned by {@code access-control}, and {@code identity} must not depend
 * on it — so {@code identity} only announces that a new active administrator exists, and the
 * consumer in {@code access-control} calls the {@code RootGrantSeeder} (the single owner of the
 * root grant, backed by the single {@code RootFolderWriter}). No ACL decision travels in the
 * payload.</p>
 *
 * <p>Delivery is synchronous, in the caller's transaction: a plain Spring
 * {@code @EventListener} runs on the publishing thread, so the membership is never committed
 * without its root ACL, and a seeding failure rolls the membership back (fail-closed) instead of
 * leaving a Drive permanently broken.</p>
 *
 * <p>Payload is minimal and PII-free (ids only). The idempotency key is deterministic per
 * membership ({@code {companyUserId}:tenant-admin:v1}), so a redelivery is a no-op through
 * {@code processed_event} instead of a duplicated grant.</p>
 */
public class TenantAdminAssigned {

    private final UUID eventId;
    private final int version;
    private final UUID companyId;
    private final UUID companyUserId;
    private final UUID by;
    private final Instant at;

    public TenantAdminAssigned(UUID companyId, UUID companyUserId, UUID by) {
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

    /** Actor that granted the role, or {@code null} when there is no human actor in context. */
    public UUID getBy() {
        return by;
    }

    public Instant getAt() {
        return at;
    }

    public String idempotencyKey() {
        return companyUserId + ":tenant-admin:v1";
    }
}
