package br.com.fusionlf.ecm.metadata.api.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;
import java.util.UUID;

public record SchemaFieldSnapshot(
        String fieldKey,
        String label,
        MetadataFieldType fieldType,
        boolean isRequired,
        boolean isMulti,
        int ordinal,
        String groupKey,
        boolean searchable,
        UUID lookupTypeId,
        String options,
        Map<String, Object> valueRules,
        UUID originTypeId,
        boolean overridden) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}