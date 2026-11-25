package br.com.fusionlf.ecm.document.web.internal.mapper;

import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentFilter;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentFilterDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentResponseDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentUpdateDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.VersionResponseDTO;

public final class DocumentWebMapper {

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    private DocumentWebMapper() {
    }

    public static DocumentWebMapper of() {
        return new DocumentWebMapper();
    }

    public Document toDomain(String title, String description, java.util.UUID documentTypeId,
                             java.util.UUID parentFolderId) {
        Document doc = new Document();
        doc.setTitle(title);
        doc.setDescription(description);
        doc.setDocumentTypeId(documentTypeId);
        doc.setParentFolderId(parentFolderId);
        return doc;
    }

    public Document toDomain(String title, String description, java.util.UUID documentTypeId) {
        return toDomain(title, description, documentTypeId, null);
    }

    public Document toDomain(DocumentUpdateDTO dto) {
        if (dto == null) {
            return null;
        }
        Document doc = new Document();
        doc.setTitle(dto.getTitle());
        doc.setDescription(dto.getDescription());
        doc.setDocumentTypeId(dto.getDocumentTypeId());
        doc.setParentFolderId(dto.getParentFolderId());
        return doc;
    }

    public DocumentFilter toFilter(DocumentFilterDTO dto) {
        DocumentFilter filter = new DocumentFilter();
        if (dto != null) {
            filter.setQ(dto.getQ());
            filter.setStatus(dto.getStatus());
            filter.setDocumentTypeId(dto.getDocumentTypeId());
            filter.setMetadataField(dto.getMetadataField());
            filter.setMetadataValue(dto.getMetadataValue());
        }
        return filter;
    }

    public DocumentResponseDTO toResponseDTO(Document domain) {
        if (domain == null) {
            return null;
        }
        DocumentResponseDTO dto = new DocumentResponseDTO();
        dto.setId(domain.getId());
        dto.setTitle(domain.getTitle());
        dto.setDescription(domain.getDescription());
        dto.setStatus(domain.getStatus() == null ? null : domain.getStatus().name());
        dto.setDocumentTypeId(domain.getDocumentTypeId());
        dto.setCurrentVersion(domain.getCurrentVersionNumber());
        dto.setCurrentVersionId(domain.getCurrentVersionId());
        dto.setCreatedBy(domain.getCreatedBy());
        dto.setCreatedAt(domain.getCreatedAt());
        dto.setEffectivePermission(domain.getEffectivePermission());
        return dto;
    }

    public DocumentResponseDTO toResponseDTO(Document domain, DocumentVersion version) {
        DocumentResponseDTO dto = toResponseDTO(domain);
        if (dto != null && version != null) {
            dto.setContentHash(version.getContentHash());
            dto.setSizeBytes(version.getSizeBytes());
            dto.setMetadataJson(version.getMetadataJson());
            dto.setMetadata(parseMetadata(version.getMetadataJson()));
        }
        return dto;
    }

    public VersionResponseDTO toResponseDTO(DocumentVersion version) {
        if (version == null) {
            return null;
        }
        VersionResponseDTO dto = new VersionResponseDTO();
        dto.setId(version.getId());
        dto.setDocumentId(version.getDocumentId());
        dto.setVersion(version.getVersionNumber());
        dto.setVersionKind(version.getVersionKind() == null
                ? VersionKind.MINOR : version.getVersionKind());
        dto.setContentHash(version.getContentHash());
        dto.setSizeBytes(version.getSizeBytes());
        dto.setMimeType(version.getMimeType());
        dto.setDeduped(version.isDeduped());
        dto.setMetadataJson(version.getMetadataJson());
        dto.setMetadata(parseMetadata(version.getMetadataJson()));
        dto.setCreatedBy(version.getCreatedBy());
        dto.setCreatedAt(version.getCreatedAt());
        return dto;
    }

    @SuppressWarnings("unchecked")
    static java.util.Map<String, Object> parseMetadata(String metadataJson) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return null;
        }
        try {
            java.util.Map<String, Object> map = JSON.readValue(metadataJson,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() { });
            return (map == null || map.isEmpty()) ? null : map;
        } catch (Exception e) {
            return null;
        }
    }
}
