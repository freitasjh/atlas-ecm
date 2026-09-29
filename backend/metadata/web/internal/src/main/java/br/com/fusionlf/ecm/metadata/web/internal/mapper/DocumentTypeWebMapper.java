package br.com.fusionlf.ecm.metadata.web.internal.mapper;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.metadata.api.converter.DocumentTypeConverter;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeFilter;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeFilterDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeResponseDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeSaveDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeUpdateDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.FieldResponseDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.FieldSaveDTO;

import java.util.List;

public final class DocumentTypeWebMapper {

    private final DocumentTypeConverter converter;

    private DocumentTypeWebMapper() {
        this.converter = DocumentTypeConverter.of();
    }

    public static DocumentTypeWebMapper of() {
        return new DocumentTypeWebMapper();
    }

    public DocumentType toDomain(DocumentTypeSaveDTO dto) {
        if (dto == null) {
            return null;
        }
        DocumentType type = new DocumentType();
        type.setCode(dto.getCode());
        type.setName(dto.getName());
        type.setDescription(dto.getDescription());
        return type;
    }

    public DocumentType toDomain(DocumentTypeUpdateDTO dto) {
        if (dto == null) {
            return null;
        }
        DocumentType type = new DocumentType();
        type.setName(dto.getName());
        type.setDescription(dto.getDescription());
        type.setStatus(converter.toStatus(dto.getStatus()));
        return type;
    }

    public DocumentTypeFilter toFilter(DocumentTypeFilterDTO dto) {
        DocumentTypeFilter filter = new DocumentTypeFilter();
        if (dto == null) {
            return filter;
        }
        filter.setQ(dto.getQ());
        if (dto.getStatus() != null && !dto.getStatus().isBlank()) {
            try {
                filter.setStatus(converter.toStatus(dto.getStatus()));
            } catch (IllegalArgumentException e) {
                throw new DomainException("Invalid status: " + dto.getStatus());
            }
        }
        return filter;
    }

    public DocumentTypeResponseDTO toResponseDTO(DocumentType type) {
        if (type == null) {
            return null;
        }
        DocumentTypeResponseDTO dto = new DocumentTypeResponseDTO();
        dto.setId(type.getId());
        dto.setCompanyId(type.getCompanyId());
        dto.setCode(type.getCode());
        dto.setName(type.getName());
        dto.setDescription(type.getDescription());
        dto.setStatus(type.getStatus());
        dto.setFieldCount(type.getFieldCount());
        if (type.getFields() != null) {
            List<FieldResponseDTO> fields = type.getFields().stream()
                    .map(this::toFieldResponseDTO)
                    .toList();
            dto.setFields(fields);
        }
        dto.setCreatedBy(type.getCreatedBy());
        dto.setCreatedAt(type.getCreatedAt());
        dto.setUpdatedAt(type.getUpdatedAt());
        return dto;
    }

    public MetadataDefinition toFieldDomain(FieldSaveDTO dto) {
        if (dto == null) {
            return null;
        }
        MetadataDefinition field = new MetadataDefinition();
        field.setKey(dto.getKey());
        field.setLabel(dto.getLabel());
        field.setFieldType(dto.getFieldType());
        field.setRequired(dto.isRequired());
        field.setOptions(dto.getOptions());
        return field;
    }

    public FieldResponseDTO toFieldResponseDTO(MetadataDefinition field) {
        if (field == null) {
            return null;
        }
        FieldResponseDTO dto = new FieldResponseDTO();
        dto.setId(field.getId());
        dto.setKey(field.getKey());
        dto.setLabel(field.getLabel());
        dto.setFieldType(field.getFieldType());
        dto.setRequired(field.isRequired());
        dto.setOptions(field.getOptions());
        dto.setCreatedAt(field.getCreatedAt());
        dto.setUpdatedAt(field.getUpdatedAt());
        return dto;
    }
}
