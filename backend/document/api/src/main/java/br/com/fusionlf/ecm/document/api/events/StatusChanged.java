package br.com.fusionlf.ecm.document.api.events;

import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;

import java.time.Instant;
import java.util.UUID;

public record StatusChanged(UUID documentId, DocumentStatus from, DocumentStatus to, int version, UUID by, Instant at) {

    public String idempotencyKey() {
        return "doc:" + documentId + ":status:" + to + ":v" + version;
    }
}
