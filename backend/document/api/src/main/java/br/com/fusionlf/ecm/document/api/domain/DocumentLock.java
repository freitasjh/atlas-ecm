package br.com.fusionlf.ecm.document.api.domain;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable read model of one document lock. The ninth field is derived from the server clock;
 * there is no persisted status column (ADR-C09-05).
 */
public final class DocumentLock implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID documentId;
    private final UUID companyId;
    private final UUID lockToken;
    private final UUID holderCompanyUserId;
    private final UUID baseVersionId;
    private final String comment;
    private final Instant acquiredAt;
    private final Instant expiresAt;
    private final boolean expired;

    public DocumentLock(UUID documentId, UUID companyId, UUID lockToken, UUID holderCompanyUserId,
                        UUID baseVersionId, String comment, Instant acquiredAt, Instant expiresAt) {
        this(documentId, companyId, lockToken, holderCompanyUserId, baseVersionId, comment,
                acquiredAt, expiresAt, Instant.now());
    }

    public DocumentLock(UUID documentId, UUID companyId, UUID lockToken, UUID holderCompanyUserId,
                        UUID baseVersionId, String comment, Instant acquiredAt, Instant expiresAt, Instant now) {
        this.documentId = Objects.requireNonNull(documentId, "documentId");
        this.companyId = Objects.requireNonNull(companyId, "companyId");
        this.lockToken = Objects.requireNonNull(lockToken, "lockToken");
        this.holderCompanyUserId = Objects.requireNonNull(holderCompanyUserId, "holderCompanyUserId");
        this.baseVersionId = Objects.requireNonNull(baseVersionId, "baseVersionId");
        this.comment = comment;
        this.acquiredAt = Objects.requireNonNull(acquiredAt, "acquiredAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        this.expired = !expiresAt.isAfter(Objects.requireNonNull(now, "now"));
    }

    public UUID documentId() {
        return documentId;
    }

    public UUID companyId() {
        return companyId;
    }

    public UUID lockToken() {
        return lockToken;
    }

    public UUID holderCompanyUserId() {
        return holderCompanyUserId;
    }

    public UUID baseVersionId() {
        return baseVersionId;
    }

    public String comment() {
        return comment;
    }

    public Instant acquiredAt() {
        return acquiredAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public boolean isExpired() {
        return expired;
    }
}
