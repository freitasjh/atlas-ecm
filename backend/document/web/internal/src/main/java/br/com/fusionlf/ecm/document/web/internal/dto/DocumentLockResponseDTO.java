package br.com.fusionlf.ecm.document.web.internal.dto;

import java.time.Instant;
import java.util.UUID;

/** Exactly the nine approved fields; no reason, holder PII or internal token is exposed. */
public class DocumentLockResponseDTO {

    private UUID documentId;
    private UUID companyId;
    private UUID lockToken;
    private UUID holderCompanyUserId;
    private UUID baseVersionId;
    private String comment;
    private Instant acquiredAt;
    private Instant expiresAt;
    private boolean expired;

    public UUID getDocumentId() {
        return documentId;
    }

    public void setDocumentId(UUID documentId) {
        this.documentId = documentId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public UUID getLockToken() {
        return lockToken;
    }

    public void setLockToken(UUID lockToken) {
        this.lockToken = lockToken;
    }

    public UUID getHolderCompanyUserId() {
        return holderCompanyUserId;
    }

    public void setHolderCompanyUserId(UUID holderCompanyUserId) {
        this.holderCompanyUserId = holderCompanyUserId;
    }

    public UUID getBaseVersionId() {
        return baseVersionId;
    }

    public void setBaseVersionId(UUID baseVersionId) {
        this.baseVersionId = baseVersionId;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public Instant getAcquiredAt() {
        return acquiredAt;
    }

    public void setAcquiredAt(Instant acquiredAt) {
        this.acquiredAt = acquiredAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public boolean isExpired() {
        return expired;
    }

    public void setExpired(boolean expired) {
        this.expired = expired;
    }
}
