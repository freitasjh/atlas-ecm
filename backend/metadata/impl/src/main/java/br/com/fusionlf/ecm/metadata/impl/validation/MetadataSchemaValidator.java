package br.com.fusionlf.ecm.metadata.impl.validation;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.exception.MetadataSchemaException;
import br.com.fusionlf.ecm.metadata.api.vo.FieldKey;

public final class MetadataSchemaValidator {

    private MetadataSchemaValidator() {
    }

    public static void validateTypeName(String name) {
        if (name == null || name.isBlank() || name.trim().length() < 2 || name.trim().length() > 120) {
            throw new DomainException("name size 2..120 is required");
        }
    }

    public static void validateTypeDescription(String description) {
        if (description != null && description.length() > 500) {
            throw new DomainException("description max 500");
        }
    }

    public static String validateFieldKey(String raw) {
        try {
            return FieldKey.of(raw).value();
        } catch (DomainException e) {
            throw new MetadataSchemaException(e.getMessage());
        }
    }

    public static void validateField(MetadataDefinition field) {
        if (field == null) {
            throw new MetadataSchemaException("field definition is required");
        }
        validateFieldKey(field.getKey());
        if (field.getLabel() == null || field.getLabel().isBlank()
                || field.getLabel().trim().length() < 2 || field.getLabel().trim().length() > 120) {
            throw new MetadataSchemaException("field label size 2..120 is required");
        }
        if (field.getFieldType() == null) {
            throw new MetadataSchemaException("field type is required (TEXT, NUMBER, DATE, ENUM)");
        }
        boolean hasOptions = field.getOptions() != null && !field.getOptions().isBlank();
        if (field.getFieldType() == MetadataFieldType.ENUM && !hasOptions) {
            throw new MetadataSchemaException("ENUM field requires non-blank options");
        }
        if (field.getFieldType() != MetadataFieldType.ENUM && hasOptions) {
            throw new MetadataSchemaException("options are only allowed for ENUM fields");
        }
    }
}
