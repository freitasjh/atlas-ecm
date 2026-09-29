package br.com.fusionlf.ecm.document.api.events;

import java.time.Instant;
import java.util.UUID;

public record FolderCreated(UUID folderId, UUID companyId, UUID parentId, String name, String path, int depth,
                             UUID by, Instant at) {

    public String idempotencyKey() {
        return "folder:" + folderId + ":created";
    }
}
