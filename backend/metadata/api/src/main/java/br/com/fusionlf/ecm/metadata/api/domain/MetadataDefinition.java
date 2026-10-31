package br.com.fusionlf.ecm.metadata.api.domain;

import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;

import java.io.Serial;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

public class MetadataDefinition extends BaseDomain {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID documentTypeId;
    private String key;
    private String label;
    private MetadataFieldType fieldType;
    private boolean required;
    private String options;
    private boolean multi;
    private int ordinal;
    private String groupKey;
    private boolean searchable;
    private UUID lookupTypeId;
    private Map<String, Object> valueRules;
    private LocalDateTime deprecatedAt;
    private boolean inherited;
    private UUID originTypeId;
    private LocalDateTime updatedAt;

    public MetadataDefinition() {
    }

    public UUID getDocumentTypeId() {
        return documentTypeId;
    }

    public void setDocumentTypeId(UUID documentTypeId) {
        this.documentTypeId = documentTypeId;
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public MetadataFieldType getFieldType() {
        return fieldType;
    }

    public void setFieldType(MetadataFieldType fieldType) {
        this.fieldType = fieldType;
    }

    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    public String getOptions() {
        return options;
    }

    public void setOptions(String options) {
        this.options = options;
    }

    public boolean isMulti() {
        return multi;
    }

    public void setMulti(boolean multi) {
        this.multi = multi;
    }

    public int getOrdinal() {
        return ordinal;
    }

    public void setOrdinal(int ordinal) {
        this.ordinal = ordinal;
    }

    public String getGroupKey() {
        return groupKey;
    }

    public void setGroupKey(String groupKey) {
        this.groupKey = groupKey;
    }

    public boolean isSearchable() {
        return searchable;
    }

    public void setSearchable(boolean searchable) {
        this.searchable = searchable;
    }

    public UUID getLookupTypeId() {
        return lookupTypeId;
    }

    public void setLookupTypeId(UUID lookupTypeId) {
        this.lookupTypeId = lookupTypeId;
    }

    public Map<String, Object> getValueRules() {
        if (valueRules == null) {
            return Map.of();
        }
        return valueRules;
    }

    public void setValueRules(Map<String, Object> valueRules) {
        this.valueRules = valueRules;
    }

    public LocalDateTime getDeprecatedAt() {
        return deprecatedAt;
    }

    public void setDeprecatedAt(LocalDateTime deprecatedAt) {
        this.deprecatedAt = deprecatedAt;
    }

    public boolean isInherited() {
        return inherited;
    }

    public void setInherited(boolean inherited) {
        this.inherited = inherited;
    }

    public UUID getOriginTypeId() {
        return originTypeId;
    }

    public void setOriginTypeId(UUID originTypeId) {
        this.originTypeId = originTypeId;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
