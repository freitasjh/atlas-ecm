package br.com.fusionlf.ecm.metadata.api.domain;

import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;

import java.io.Serial;
import java.time.LocalDateTime;
import java.util.UUID;

public class DocumentType extends BaseDomain {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID companyId;
    private String code;
    private String name;
    private String description;
    private DocumentTypeStatus status;
    private UUID createdBy;
    private LocalDateTime updatedAt;
    private Integer schemaVersion;
    private UUID parentTypeId;
    private java.util.List<MetadataDefinition> fields;
    private long fieldCount;

    public DocumentType() {
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public DocumentTypeStatus getStatus() {
        return status;
    }

    public void setStatus(DocumentTypeStatus status) {
        this.status = status;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public java.util.List<MetadataDefinition> getFields() {
        return fields;
    }

    public void setFields(java.util.List<MetadataDefinition> fields) {
        this.fields = fields;
    }

    public long getFieldCount() {
        return fieldCount;
    }

    public void setFieldCount(long fieldCount) {
        this.fieldCount = fieldCount;
    }

    public Integer getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(Integer schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public UUID getParentTypeId() {
        return parentTypeId;
    }

    public void setParentTypeId(UUID parentTypeId) {
        this.parentTypeId = parentTypeId;
    }
}
