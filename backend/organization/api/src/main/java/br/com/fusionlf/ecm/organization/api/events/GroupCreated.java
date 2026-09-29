package br.com.fusionlf.ecm.organization.api.events;

import java.time.LocalDateTime;
import java.util.UUID;

public class GroupCreated {

    private final UUID eventId;
    private final int version;
    private final UUID companyId;
    private final UUID groupId;
    private final String code;
    private final String type;
    private final UUID by;
    private final LocalDateTime at;

    public GroupCreated(UUID companyId, UUID groupId, String code, String type, UUID by) {
        this.eventId = UUID.randomUUID();
        this.version = 1;
        this.companyId = companyId;
        this.groupId = groupId;
        this.code = code;
        this.type = type;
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

    public String getCode() {
        return code;
    }

    public String getType() {
        return type;
    }

    public UUID getBy() {
        return by;
    }

    public LocalDateTime getAt() {
        return at;
    }

    public String idempotencyKey() {
        return groupId + ":v1";
    }
}
