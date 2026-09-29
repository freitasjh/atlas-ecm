package br.com.fusionlf.ecm.document.api.port;

import java.io.InputStream;
import java.util.UUID;

public interface ContentStorage {

    StoredContent store(InputStream content, UUID companyId, String filename, String mimeType);

    InputStream load(UUID companyId, String storageKey);

    boolean exists(UUID companyId, String storageKey);

    void delete(UUID companyId, String storageKey);

    record StoredContent(String storageKey, String contentHash, long sizeBytes, String mimeType) {
    }
}
