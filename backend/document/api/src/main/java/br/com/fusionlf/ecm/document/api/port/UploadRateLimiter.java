package br.com.fusionlf.ecm.document.api.port;

import java.util.UUID;

public interface UploadRateLimiter {

    void check(UUID userId, UUID companyId);
}
