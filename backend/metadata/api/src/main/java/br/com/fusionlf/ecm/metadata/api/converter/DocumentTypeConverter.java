package br.com.fusionlf.ecm.metadata.api.converter;

import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;

public final class DocumentTypeConverter {

    private DocumentTypeConverter() {
    }

    public static DocumentTypeConverter of() {
        return new DocumentTypeConverter();
    }

    public DocumentType copy(DocumentType source) {
        if (source == null) {
            return null;
        }
        DocumentType target = new DocumentType();
        target.setId(source.getId());
        target.setCompanyId(source.getCompanyId());
        target.setCode(source.getCode());
        target.setName(source.getName());
        target.setDescription(source.getDescription());
        target.setStatus(source.getStatus());
        target.setCreatedBy(source.getCreatedBy());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        target.setFields(source.getFields());
        target.setFieldCount(source.getFieldCount());
        return target;
    }

    public DocumentTypeStatus toStatus(String raw) {
        if (raw == null) {
            return null;
        }
        return DocumentTypeStatus.valueOf(raw.trim().toUpperCase());
    }

    public MetadataFieldType toFieldType(String raw) {
        if (raw == null) {
            return null;
        }
        return MetadataFieldType.valueOf(raw.trim().toUpperCase());
    }
}
