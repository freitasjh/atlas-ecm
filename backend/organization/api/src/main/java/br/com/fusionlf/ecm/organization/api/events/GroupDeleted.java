package br.com.fusionlf.ecm.organization.api.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a group is deleted (new in E1, D3). Consumers revoke the group
 * grants in bulk ({@code MembershipGrantRevocationListener}, access-control).
 * Payload/idempotencyKey per SPEC §4.8: {@code {groupId}:deleted:v1}.
 */
public class GroupDeleted {

    private final UUID eventId;
    private final int version;
    private final UUID companyId;
    private final UUID groupId;
    private final UUID by;
    private final Instant at;

    public GroupDeleted(UUID companyId, UUID groupId, UUID by) {
        this.eventId = UUID.randomUUID();
        this.version = 1;
        this.companyId = companyId;
        this.groupId = groupId;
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

    public UUID getGroupId() {
        return groupId;
    }

    public UUID getBy() {
        return by;
    }

    public Instant getAt() {
        return at;
    }

    public String idempotencyKey() {
        return groupId + ":deleted:v1";
    }
}
