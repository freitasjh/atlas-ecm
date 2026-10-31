package br.com.fusionlf.ecm.metadata.api.events;

import java.time.LocalDateTime;
import java.util.UUID;

public class TypeChanged {

    private final UUID eventId;
    private final int version;
    private final UUID companyId;
    private final UUID typeId;
    private final String code;
    private final int schemaVersion;
    private final String schemaHash;
    private final UUID by;
    private final LocalDateTime at;

    public TypeChanged(UUID companyId, UUID typeId, String code, int schemaVersion, String schemaHash, UUID by) {
        this.eventId = UUID.randomUUID();
        this.version = 1;
        this.companyId = companyId;
        this.typeId = typeId;
        this.code = code;
        this.schemaVersion = schemaVersion;
        this.schemaHash = schemaHash;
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

    public UUID getTypeId() {
        return typeId;
    }

    public String getCode() {
        return code;
    }

    public String getSchemaHash() {
        return schemaHash;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public UUID getBy() {
        return by;
    }

    public LocalDateTime getAt() {
        return at;
    }

    public String idempotencyKey() {
        return "type:" + typeId + ":schema:v" + schemaVersion;
    }
}
