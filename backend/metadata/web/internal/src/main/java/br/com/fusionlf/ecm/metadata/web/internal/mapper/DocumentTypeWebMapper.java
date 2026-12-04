package br.com.fusionlf.ecm.metadata.web.internal.mapper;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.metadata.api.converter.DocumentTypeConverter;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeFilter;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.SchemaSnapshot;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeFilterDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.SchemaSnapshotResponseDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeResponseDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeSaveDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeUpdateDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.FieldResponseDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.FieldSaveDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.SchemaFieldSaveDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.SchemaSaveDTO;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
        type.setFields(toSchemaFields(dto.getSchema()));
        return type;
    }

    private List<MetadataDefinition> toSchemaFields(SchemaSaveDTO schema) {
        if (schema == null || schema.getFields() == null || schema.getFields().isEmpty()) {
            return List.of();
        }
        List<MetadataDefinition> fields = new ArrayList<>();
        for (SchemaFieldSaveDTO item : schema.getFields()) {
            if (item == null) {
                continue;
            }
            MetadataDefinition field = new MetadataDefinition();
            field.setKey(item.getKey());
            field.setLabel(item.getLabel());
            field.setFieldType(item.getType());
            field.setRequired(item.isRequired());
            if (item.getOptions() != null && !item.getOptions().isEmpty()) {
                field.setOptions(String.join(",", item.getOptions()));
            }
            fields.add(field);
        }
        return fields;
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
        dto.setSchemaVersion(type.getSchemaVersion());
        dto.setParentTypeId(type.getParentTypeId());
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

    /**
     * Defaults do {@code POST} resolvidos <b>aqui</b> ({@code INV-F6}, {@code N4}): omitir no
     * {@code POST} nao e erro, entao {@code null} vira {@code false}/{@code 0}/{@code {}} antes do
     * dominio. No {@code PUT} os 4 chegam obrigatorios pela borda ({@link
     * br.com.fusionlf.ecm.metadata.web.internal.dto.FieldSaveGroups.Update}).
     */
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
        field.setMulti(Boolean.TRUE.equals(dto.getMulti()));
        field.setSearchable(Boolean.TRUE.equals(dto.getSearchable()));
        field.setOrdinal(dto.getOrdinal() == null ? 0 : dto.getOrdinal());
        field.setGroupKey(dto.getGroupKey());
        field.setLookupTypeId(dto.getLookupTypeId());
        field.setValueRules(dto.getValueRules() == null
                ? Map.of()
                : new LinkedHashMap<>(dto.getValueRules()));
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
        dto.setMulti(field.isMulti());
        dto.setOrdinal(field.getOrdinal());
        dto.setGroupKey(field.getGroupKey());
        dto.setSearchable(field.isSearchable());
        dto.setLookupTypeId(field.getLookupTypeId());
        // valueRules e sempre objeto na resposta: o getter do dominio ja devolve Map.of() quando vazio.
        dto.setValueRules(new LinkedHashMap<>(field.getValueRules()));
        dto.setDeprecatedAt(field.getDeprecatedAt());
        dto.setInherited(field.isInherited());
        dto.setOriginTypeId(field.getOriginTypeId());
        dto.setCreatedAt(field.getCreatedAt());
        dto.setUpdatedAt(field.getUpdatedAt());
        return dto;
    }

    public SchemaSnapshotResponseDTO toSnapshotResponseDTO(SchemaSnapshot snapshot) {
        if (snapshot == null) {
            return null;
        }
        SchemaSnapshotResponseDTO dto = new SchemaSnapshotResponseDTO();
        dto.setSchemaVersion(snapshot.schemaVersion());
        dto.setDocumentTypeId(snapshot.documentTypeId());
        dto.setParentTypeId(snapshot.parentTypeId());
        dto.setCapturedAt(snapshot.capturedAt());
        dto.setFields(snapshot.fields());
        return dto;
    }
}
