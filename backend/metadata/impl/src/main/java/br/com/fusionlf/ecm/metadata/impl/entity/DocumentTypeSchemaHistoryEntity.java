package br.com.fusionlf.ecm.metadata.impl.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serial;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "document_type_schema_history")
@IdClass(DocumentTypeSchemaHistoryId.class)
public class DocumentTypeSchemaHistoryEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "document_type_id", nullable = false)
    private UUID documentTypeId;

    @Id
    @Column(name = "schema_version", nullable = false)
    private Integer schemaVersion;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "snapshot", nullable = false, columnDefinition = "JSONB")
    private Map<String, Object> snapshot = new LinkedHashMap<>();

    @Column(name = "schema_hash", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String schemaHash;

    @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
    private LocalDateTime createdAt;

    @Column(name = "created_by")
    private UUID createdBy;

    public DocumentTypeSchemaHistoryEntity() {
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

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public Map<String, Object> getSnapshot() {
        return snapshot;
    }

    public void setSnapshot(Map<String, Object> snapshot) {
        this.snapshot = snapshot;
    }

    public String getSchemaHash() {
        return schemaHash;
    }

    public void setSchemaHash(String schemaHash) {
        this.schemaHash = schemaHash;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }
}