package br.com.fusionlf.ecm.metadata.web.internal.dto;

import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;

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
}
