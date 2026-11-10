package br.com.fusionlf.ecm.metadata.web.internal.dto;

import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Envelope do campo na resposta (SPEC §4.2): aditivo em relacao ao contrato anterior — nada foi
 * removido nem renomeado, e os nomes sao camelCase <b>sem</b> prefixo {@code is} (precedente:
 * {@code required}).
 *
 * <p>{@code valueRules} e <b>sempre objeto</b> ({@code {}} quando vazio, nunca {@code null});
 * {@code groupKey} e {@code lookupTypeId} sao {@code null} quando ausentes, como declara o
 * envelope congelado.</p>
 */
public class FieldResponseDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID id;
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
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public FieldResponseDTO() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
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

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
