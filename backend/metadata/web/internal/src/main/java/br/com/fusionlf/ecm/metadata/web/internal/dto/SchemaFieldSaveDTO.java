package br.com.fusionlf.ecm.metadata.web.internal.dto;

import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

public class SchemaFieldSaveDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "key is required")
    @Size(min = 2, max = 120, message = "key size 2..120 before normalization")
    private String key;

    @NotBlank(message = "label is required")
    @Size(min = 2, max = 120, message = "label size 2..120")
    private String label;

    @NotNull(message = "type is required")
    private MetadataFieldType type;

    private boolean required;

    private List<String> options;

    public SchemaFieldSaveDTO() {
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

    public MetadataFieldType getType() {
        return type;
    }

    public void setType(MetadataFieldType type) {
        this.type = type;
    }

    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    public List<String> getOptions() {
        return options;
    }

    public void setOptions(List<String> options) {
        this.options = options;
    }
}
