package br.com.fusionlf.ecm.document.impl.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * One lock per document. Natural PK, no BaseEntity: the row has no surrogate id of its own.
 */
@Entity
@Table(name = "document_lock")
public class DocumentLockEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "holder_company_user_id", nullable = false)
    private UUID holderCompanyUserId;

    @Column(name = "lock_token", nullable = false)
    private UUID lockToken;

    @Column(name = "base_version_id", nullable = false)
    private UUID baseVersionId;

    @Column(name = "comment", length = 1000)
    private String comment;

    @Column(name = "acquired_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
    private Instant acquiredAt;

    @Column(name = "expires_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
    private Instant expiresAt;

    @Column(name = "reason", length = 255)
    private String reason;

    public DocumentLockEntity() {
    }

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

    public UUID getHolderCompanyUserId() {
        return holderCompanyUserId;
    }

    public void setHolderCompanyUserId(UUID holderCompanyUserId) {
        this.holderCompanyUserId = holderCompanyUserId;
    }

    public UUID getLockToken() {
        return lockToken;
    }

    public void setLockToken(UUID lockToken) {
        this.lockToken = lockToken;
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

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
