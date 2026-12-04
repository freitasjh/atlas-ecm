package br.com.fusionlf.ecm.metadata.web.internal.dto;

import jakarta.validation.Valid;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

public class SchemaSaveDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Valid
    private List<SchemaFieldSaveDTO> fields;

    public SchemaSaveDTO() {
    }

    public List<SchemaFieldSaveDTO> getFields() {
        return fields;
    }

    public void setFields(List<SchemaFieldSaveDTO> fields) {
        this.fields = fields;
    }
}
