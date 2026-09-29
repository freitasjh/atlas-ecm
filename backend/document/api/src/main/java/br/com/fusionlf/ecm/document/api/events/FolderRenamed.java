package br.com.fusionlf.ecm.document.api.events;

import java.time.Instant;
import java.util.UUID;

public record FolderRenamed(UUID folderId, UUID companyId, String oldName, String newName,
                             UUID by, Instant at) {

    public String idempotencyKey() {
        return "folder:" + folderId + ":rename:" + at;
    }
}
