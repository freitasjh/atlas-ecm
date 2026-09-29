package br.com.fusionlf.ecm.metadata.impl.mapper;

import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;

public final class DocumentTypeDomainMapper {

    private DocumentTypeDomainMapper() {
    }

    public static DocumentTypeDomainMapper of() {
        return new DocumentTypeDomainMapper();
    }

    public DocumentType toDomain(DocumentTypeEntity entity) {
        if (entity == null) {
            return null;
        }
        DocumentType domain = new DocumentType();
        domain.setId(entity.getId());
        domain.setCompanyId(entity.getCompanyId());
        domain.setCode(entity.getCode());
        domain.setName(entity.getName());
        domain.setDescription(entity.getDescription());
        domain.setStatus(entity.getStatus());
        domain.setCreatedBy(entity.getCreatedBy());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public MetadataDefinition toDomain(MetadataDefinitionEntity entity) {
        if (entity == null) {
            return null;
        }
        MetadataDefinition domain = new MetadataDefinition();
        domain.setId(entity.getId());
        domain.setDocumentTypeId(entity.getDocumentTypeId());
        domain.setKey(entity.getKey());
        domain.setLabel(entity.getLabel());
        domain.setFieldType(entity.getFieldType());
        domain.setRequired(entity.isRequired());
        domain.setOptions(entity.getOptions());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public MetadataDefinitionEntity toEntity(MetadataDefinition domain) {
        if (domain == null) {
            return null;
        }
        MetadataDefinitionEntity entity = new MetadataDefinitionEntity();
        entity.setId(domain.getId());
        entity.setDocumentTypeId(domain.getDocumentTypeId());
        entity.setKey(domain.getKey());
        entity.setLabel(domain.getLabel());
        entity.setFieldType(domain.getFieldType());
        entity.setRequired(domain.isRequired());
        entity.setOptions(domain.getOptions());
        return entity;
    }
}
