package br.com.fusionlf.ecm.document.api.port;

import java.util.UUID;

public interface DocumentTypeValidator {

    void validate(UUID documentTypeId, String metadataJson, UUID companyId);
}
