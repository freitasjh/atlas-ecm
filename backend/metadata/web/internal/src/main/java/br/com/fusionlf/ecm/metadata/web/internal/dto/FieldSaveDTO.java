package br.com.fusionlf.ecm.metadata.web.internal.dto;

import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;
import java.util.UUID;

/**
 * Corpo de campo: o mesmo DTO no {@code POST} e no {@code PUT} (SPEC §3.6.1 / §4.2).
 *
 * <p>{@code multi}, {@code searchable}, {@code ordinal} e {@code valueRules} sao <b>wrappers</b> e
 * obrigatorios apenas no {@code PUT} ({@link FieldSaveGroups.Update}). {@code required} segue
 * primitivo — residual declarado em {@code R-07}, fora desta rodada.</p>
 */
public class FieldSaveDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "key is required")
    @Size(min = 2, max = 120, message = "key size 2..120 before normalization")
    private String key;

    @NotBlank(message = "label is required")
    @Size(min = 2, max = 120, message = "label size 2..120")
    private String label;

    @NotNull(message = "fieldType is required")
    private MetadataFieldType fieldType;

    private boolean required;

    private String options;

    @NotNull(groups = FieldSaveGroups.Update.class, message = "multi is required on PUT")
    private Boolean multi;

    @NotNull(groups = FieldSaveGroups.Update.class, message = "searchable is required on PUT")
    private Boolean searchable;

    @NotNull(groups = FieldSaveGroups.Update.class, message = "ordinal is required on PUT")
    @Min(value = 0, message = "ordinal must be >= 0")
    @Max(value = 1000000, message = "ordinal must be <= 1000000")
    private Integer ordinal;

    @Pattern(regexp = "^[A-Z0-9_]{2,60}$", message = "groupKey must match ^[A-Z0-9_]{2,60}$")
    @Size(max = 60, message = "groupKey max 60")
    private String groupKey;

    private UUID lookupTypeId;

    @NotNull(groups = FieldSaveGroups.Update.class, message = "valueRules is required on PUT")
    private Map<String, Object> valueRules;

    public FieldSaveDTO() {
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

    public Boolean getMulti() {
        return multi;
    }

    public void setMulti(Boolean multi) {
        this.multi = multi;
    }

    public Boolean getSearchable() {
        return searchable;
    }

    public void setSearchable(Boolean searchable) {
        this.searchable = searchable;
    }

    public Integer getOrdinal() {
        return ordinal;
    }

    public void setOrdinal(Integer ordinal) {
        this.ordinal = ordinal;
    }

    public String getGroupKey() {
        return groupKey;
    }

    public void setGroupKey(String groupKey) {
        this.groupKey = groupKey;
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
}
