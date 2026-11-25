package br.com.fusionlf.ecm.document.impl.mapper;

import br.com.fusionlf.ecm.document.api.domain.ContentInfo;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.impl.entity.ContentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentVersionEntity;

public final class DocumentDomainMapper {

    private DocumentDomainMapper() {
    }

    public static DocumentDomainMapper of() {
        return new DocumentDomainMapper();
    }

    public Document toDomain(DocumentEntity entity) {
        if (entity == null) {
            return null;
        }
        Document doc = new Document();
        doc.setId(entity.getId());
        doc.setCompanyId(entity.getCompanyId());
        doc.setDocumentTypeId(entity.getDocumentTypeId());
        doc.setParentFolderId(entity.getParentFolderId());
        doc.setTitle(entity.getTitle());
        doc.setDescription(entity.getDescription());
        doc.setStatus(entity.getStatus());
        doc.setCurrentVersionId(entity.getCurrentVersionId());
        doc.setDeletedAt(entity.getDeletedAt());
        doc.setCreatedBy(entity.getCreatedBy());
        doc.setCreatedAt(entity.getCreatedAt());
        doc.setUpdatedAt(entity.getUpdatedAt());
        return doc;
    }

    public void copyToEntity(Document domain, DocumentEntity entity) {
        entity.setCompanyId(domain.getCompanyId());
        entity.setDocumentTypeId(domain.getDocumentTypeId());
        entity.setParentFolderId(domain.getParentFolderId());
        entity.setTitle(domain.getTitle());
        entity.setDescription(domain.getDescription());
        entity.setStatus(domain.getStatus());
        entity.setCurrentVersionId(domain.getCurrentVersionId());
        entity.setDeletedAt(domain.getDeletedAt());
        entity.setCreatedBy(domain.getCreatedBy());
    }

    public DocumentVersion toDomain(DocumentVersionEntity entity) {
        if (entity == null) {
            return null;
        }
        DocumentVersion version = new DocumentVersion();
        version.setId(entity.getId());
        version.setDocumentId(entity.getDocumentId());
        version.setVersionNumber(entity.getVersionNumber());
        version.setVersionKind(entity.getVersionKind() == null
                ? VersionKind.MINOR : entity.getVersionKind());
        version.setContentHash(entity.getContentHash());
        version.setSizeBytes(entity.getSizeBytes());
        version.setMimeType(entity.getMimeType());
        version.setStorageKey(entity.getStorageKey());
        version.setMetadataJson(entity.getMetadataJson());
        version.setCreatedBy(entity.getCreatedBy());
        version.setCreatedAt(entity.getCreatedAt());
        return version;
    }

    public ContentInfo toDomain(ContentEntity entity) {
        if (entity == null) {
            return null;
        }
        ContentInfo info = new ContentInfo();
        info.setCompanyId(entity.getCompanyId());
        info.setContentHash(entity.getContentHash());
        info.setSizeBytes(entity.getSizeBytes());
        info.setMimeType(entity.getMimeType());
        info.setStorageKey(entity.getStorageKey());
        info.setRefCount(entity.getRefCount());
        info.setCreatedAt(entity.getCreatedAt());
        return info;
    }
}
