package br.com.fusionlf.ecm.metadata.impl.entity;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class DocumentTypeSchemaHistoryId implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID documentTypeId;
    private Integer schemaVersion;

    public DocumentTypeSchemaHistoryId() {
    }

    public DocumentTypeSchemaHistoryId(UUID documentTypeId, Integer schemaVersion) {
        this.documentTypeId = documentTypeId;
        this.schemaVersion = schemaVersion;
    }

    public UUID getDocumentTypeId() {
        return documentTypeId;
    }

    public void setDocumentTypeId(UUID documentTypeId) {
        this.documentTypeId = documentTypeId;
    }

    public Integer getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(Integer schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DocumentTypeSchemaHistoryId that)) return false;
        return Objects.equals(documentTypeId, that.documentTypeId)
                && Objects.equals(schemaVersion, that.schemaVersion);
    }

    @Override
    public int hashCode() {
        return Objects.hash(documentTypeId, schemaVersion);
    }
}