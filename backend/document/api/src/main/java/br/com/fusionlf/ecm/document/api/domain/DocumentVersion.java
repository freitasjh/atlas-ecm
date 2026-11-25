package br.com.fusionlf.ecm.document.api.domain;

import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;

import java.io.Serial;
import java.util.UUID;

public class DocumentVersion extends BaseDomain {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID documentId;
    private int versionNumber;
    private VersionKind versionKind = VersionKind.MINOR;
    private String contentHash;
    private long sizeBytes;
    private String mimeType;
    private String storageKey;
    private String metadataJson;
    private Integer schemaVersion;
    private UUID createdBy;
    private boolean deduped;

    public DocumentVersion() {
    }

    public String idempotencyKey() {
        return "doc:" + documentId + ":v" + versionNumber;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public void setDocumentId(UUID documentId) {
        this.documentId = documentId;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public void setVersionNumber(int versionNumber) {
        this.versionNumber = versionNumber;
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

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getMetadataJson() {
        return metadataJson;
    }

    public void setMetadataJson(String metadataJson) {
        this.metadataJson = metadataJson;
    }

    public Integer getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(Integer schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public boolean isDeduped() {
        return deduped;
    }

    public void setDeduped(boolean deduped) {
        this.deduped = deduped;
    }
}
