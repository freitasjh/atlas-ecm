package br.com.fusionlf.ecm.document.api.events;

import java.time.Instant;
import java.util.UUID;

public record FolderDeleted(UUID folderId, UUID companyId, String path, boolean force,
                             UUID by, Instant at) {

    public String idempotencyKey() {
        return "folder:" + folderId + ":deleted";
    }
}
