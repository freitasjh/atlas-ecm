package br.com.fusionlf.ecm.organization.api.events;

import java.time.LocalDateTime;
import java.util.UUID;

public class MemberAdded {

    private final UUID eventId;
    private final int version;
    private final UUID companyId;
    private final UUID groupId;
    private final UUID companyUserId;
    private final UUID by;
    private final LocalDateTime at;

    public MemberAdded(UUID companyId, UUID groupId, UUID companyUserId, UUID by) {
        this.eventId = UUID.randomUUID();
        this.version = 1;
        this.companyId = companyId;
        this.groupId = groupId;
        this.companyUserId = companyUserId;
        this.by = by;
        this.at = LocalDateTime.now();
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

    public UUID getCompanyUserId() {
        return companyUserId;
    }

    public UUID getBy() {
        return by;
    }

    public LocalDateTime getAt() {
        return at;
    }

    public String idempotencyKey() {
        return groupId + ":" + companyUserId + ":added:v1";
    }
}
