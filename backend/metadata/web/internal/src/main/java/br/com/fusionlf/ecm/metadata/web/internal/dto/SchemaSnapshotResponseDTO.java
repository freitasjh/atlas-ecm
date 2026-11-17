package br.com.fusionlf.ecm.metadata.web.internal.dto;

import br.com.fusionlf.ecm.metadata.api.domain.SchemaFieldSnapshot;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.UUID;

public class SchemaSnapshotResponseDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Integer schemaVersion;
    private UUID documentTypeId;
    private UUID parentTypeId;
    private String capturedAt;
    private List<SchemaFieldSnapshot> fields;

    public SchemaSnapshotResponseDTO() {
    }

    public Integer getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(Integer schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public UUID getDocumentTypeId() {
        return documentTypeId;
    }

    public void setDocumentTypeId(UUID documentTypeId) {
        this.documentTypeId = documentTypeId;
    }

    public UUID getParentTypeId() {
        return parentTypeId;
    }

    public void setParentTypeId(UUID parentTypeId) {
        this.parentTypeId = parentTypeId;
    }

    public String getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(String capturedAt) {
        this.capturedAt = capturedAt;
    }

    public List<SchemaFieldSnapshot> getFields() {
        return fields;
    }

    public void setFields(List<SchemaFieldSnapshot> fields) {
        this.fields = fields;
    }
}