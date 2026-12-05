package br.com.fusionlf.ecm.metadata.api.service;

import java.util.UUID;

public interface DocumentTypeUsageProvider {

    /** Documentos ativos (deleted_at IS NULL) do tipo no tenant corrente. */
    long countDocumentsByType(UUID typeId);

    /**
     * Todos os documentos do tipo no tenant corrente, inclusive soft-deletados.
     *
     * <p>Necessario para traduzir a FK residual em 409: um documento excluido logicamente ainda
     * segura {@code documents.document_type_id} (ON DELETE RESTRICT). A contagem de ativos
     * devolveria 0 e mentiria no corpo do erro.</p>
     */
    long countAllDocumentsByType(UUID typeId);
}
