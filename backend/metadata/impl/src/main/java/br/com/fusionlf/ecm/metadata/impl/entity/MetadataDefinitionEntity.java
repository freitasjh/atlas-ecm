package br.com.fusionlf.ecm.metadata.impl.entity;

import br.com.fusionlf.atlas.ecm.impl.entity.BaseEntity;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serial;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "metadata_definition")
public class MetadataDefinitionEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @Column(name = "document_type_id", nullable = false)
    private UUID documentTypeId;

    @Column(name = "field_key", nullable = false, length = 80)
    private String key;

    @Column(name = "label", nullable = false, length = 255)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(name = "field_type", nullable = false, length = 32)
    private MetadataFieldType fieldType;

    @Column(name = "is_required", nullable = false)
    private boolean required;

    @Column(name = "options", columnDefinition = "TEXT")
    private String options;

    @Column(name = "is_multi", nullable = false)
    private boolean multi;

    @Column(name = "ordinal", nullable = false)
    private int ordinal;

    @Column(name = "group_key", length = 60)
    private String groupKey;

    @Column(name = "searchable", nullable = false)
    private boolean searchable;

    @Column(name = "lookup_type_id")
    private UUID lookupTypeId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "value_rules", nullable = false, columnDefinition = "JSONB")
    private Map<String, Object> valueRules = new LinkedHashMap<>();

    @Column(name = "deprecated_at")
    private OffsetDateTime deprecatedAt;

    public MetadataDefinitionEntity() {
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
        return valueRules;
    }

    public void setValueRules(Map<String, Object> valueRules) {
        this.valueRules = valueRules;
    }

    public OffsetDateTime getDeprecatedAt() {
        return deprecatedAt;
    }

    public void setDeprecatedAt(OffsetDateTime deprecatedAt) {
        this.deprecatedAt = deprecatedAt;
    }
}
