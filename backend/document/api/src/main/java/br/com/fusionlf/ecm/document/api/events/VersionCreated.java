package br.com.fusionlf.ecm.document.api.events;

import java.time.Instant;
import java.util.UUID;

public record VersionCreated(UUID documentId, int version, String hash, String mime, long size, UUID by, Instant at) {

    public String idempotencyKey() {
        return "doc:" + documentId + ":v" + version;
    }
}
