package br.com.fusionlf.ecm.metadata.api.service;

import java.util.UUID;

public interface DocumentTypeUsageProvider {

    long countDocumentsByType(UUID typeId);
}
