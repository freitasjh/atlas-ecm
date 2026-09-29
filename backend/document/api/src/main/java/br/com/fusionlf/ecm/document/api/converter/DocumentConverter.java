package br.com.fusionlf.ecm.document.api.converter;

import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;

public final class DocumentConverter {

    private DocumentConverter() {
    }

    public static DocumentConverter of() {
        return new DocumentConverter();
    }

    public Document copy(Document source) {
        if (source == null) {
            return null;
        }
        Document target = new Document();
        target.setId(source.getId());
        target.setCompanyId(source.getCompanyId());
        target.setDocumentTypeId(source.getDocumentTypeId());
        target.setParentFolderId(source.getParentFolderId());
        target.setTitle(source.getTitle());
        target.setDescription(source.getDescription());
        target.setStatus(source.getStatus());
        target.setCurrentVersionId(source.getCurrentVersionId());
        target.setCurrentVersionNumber(source.getCurrentVersionNumber());
        target.setDeletedAt(source.getDeletedAt());
        target.setCreatedBy(source.getCreatedBy());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }

    public DocumentVersion copy(DocumentVersion source) {
        if (source == null) {
            return null;
        }
        DocumentVersion target = new DocumentVersion();
        target.setId(source.getId());
        target.setDocumentId(source.getDocumentId());
        target.setVersionNumber(source.getVersionNumber());
        target.setContentHash(source.getContentHash());
        target.setSizeBytes(source.getSizeBytes());
        target.setMimeType(source.getMimeType());
        target.setStorageKey(source.getStorageKey());
        target.setMetadataJson(source.getMetadataJson());
        target.setCreatedBy(source.getCreatedBy());
        target.setCreatedAt(source.getCreatedAt());
        target.setDeduped(source.isDeduped());
        return target;
    }
}
