package br.com.fusionlf.ecm.document.api.events;

import java.time.Instant;
import java.util.UUID;

public record DocumentCreated(UUID documentId, UUID companyId, UUID typeId, int version, UUID by, Instant at) {

    public String idempotencyKey() {
        return "doc:" + documentId + ":v1";
    }
}
