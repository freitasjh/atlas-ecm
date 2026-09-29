package br.com.fusionlf.ecm.document.api.events;

import java.time.Instant;
import java.util.UUID;

public record FolderMoved(UUID folderId, UUID companyId, UUID oldParentId, UUID newParentId,
                           String oldPath, String newPath, UUID by, Instant at) {

    public String idempotencyKey() {
        return "folder:" + folderId + ":move:" + at;
    }
}
