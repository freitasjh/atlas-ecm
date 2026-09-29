package br.com.fusionlf.ecm.document.api.events;

import java.time.Instant;
import java.util.UUID;

public record ContentDownloaded(UUID documentId, int version, String hash, UUID by, Instant at) {

    public String idempotencyKey() {
        return "doc:" + documentId + ":dl:v" + version + ":" + at;
    }
}
