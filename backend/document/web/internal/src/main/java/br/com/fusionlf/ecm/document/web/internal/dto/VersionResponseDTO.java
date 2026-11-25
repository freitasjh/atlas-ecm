package br.com.fusionlf.ecm.document.web.internal.dto;

import br.com.fusionlf.ecm.document.api.domain.VersionKind;

import java.time.LocalDateTime;
import java.util.UUID;

public class VersionResponseDTO {

    private UUID id;
    private UUID documentId;
    private int version;
    private VersionKind versionKind = VersionKind.MINOR;
    private String contentHash;
    private long sizeBytes;
    private String mimeType;
    private boolean deduped;
    private String metadataJson;
    private java.util.Map<String, Object> metadata;
    private UUID createdBy;
    private LocalDateTime createdAt;

    public VersionResponseDTO() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public void setDocumentId(UUID documentId) {
        this.documentId = documentId;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public VersionKind getVersionKind() {
        return versionKind;
    }

    public void setVersionKind(VersionKind versionKind) {
        this.versionKind = versionKind;
    }

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String contentHash) {
        this.contentHash = contentHash;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public String getMimeType() {
        return mimeType;
    }

    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    public boolean isDeduped() {
        return deduped;
    }

    public void setDeduped(boolean deduped) {
        this.deduped = deduped;
    }

    public String getMetadataJson() {
        return metadataJson;
    }

    public void setMetadataJson(String metadataJson) {
        this.metadataJson = metadataJson;
    }

    public java.util.Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(java.util.Map<String, Object> metadata) {
        this.metadata = metadata;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
