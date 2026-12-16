package br.com.fusionlf.ecm.identity.web.internal.dto;

import br.com.fusionlf.ecm.identity.api.service.ErasurePreview;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

/**
 * Erasure-request response (C-11/ADR-002, SPEC section 6.4.1 route 1). Carries
 * only ids, counts, the confirmation hash and the erased marker — zero PII
 * (no original email/name/username), so an accidental serialization or log
 * cannot leak the data subject.
 */
public class ErasurePreviewDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID userId;
    private UUID runId;
    private long auditEventsByActor;
    private long auditEventsByMembership;
    private long clientIpRowsToNull;
    private long membershipsCount;
    private String confirmationHash;
    private boolean alreadyErased;

    public ErasurePreviewDTO() {
    }

    public static ErasurePreviewDTO from(ErasurePreview preview) {
        ErasurePreviewDTO dto = new ErasurePreviewDTO();
        dto.userId = preview.userId();
        dto.runId = preview.runId();
        dto.auditEventsByActor = preview.auditEventsByActor();
        dto.auditEventsByMembership = preview.auditEventsByMembership();
        dto.clientIpRowsToNull = preview.clientIpRowsToNull();
        dto.membershipsCount = preview.membershipsCount();
        dto.confirmationHash = preview.confirmationHash();
        dto.alreadyErased = preview.alreadyErased();
        return dto;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getRunId() {
        return runId;
    }

    public void setRunId(UUID runId) {
        this.runId = runId;
    }

    public long getAuditEventsByActor() {
        return auditEventsByActor;
    }

    public void setAuditEventsByActor(long auditEventsByActor) {
        this.auditEventsByActor = auditEventsByActor;
    }

    public long getAuditEventsByMembership() {
        return auditEventsByMembership;
    }

    public void setAuditEventsByMembership(long auditEventsByMembership) {
        this.auditEventsByMembership = auditEventsByMembership;
    }

    public long getClientIpRowsToNull() {
        return clientIpRowsToNull;
    }

    public void setClientIpRowsToNull(long clientIpRowsToNull) {
        this.clientIpRowsToNull = clientIpRowsToNull;
    }

    public long getMembershipsCount() {
        return membershipsCount;
    }

    public void setMembershipsCount(long membershipsCount) {
        this.membershipsCount = membershipsCount;
    }

    public String getConfirmationHash() {
        return confirmationHash;
    }

    public void setConfirmationHash(String confirmationHash) {
        this.confirmationHash = confirmationHash;
    }

    public boolean isAlreadyErased() {
        return alreadyErased;
    }

    public void setAlreadyErased(boolean alreadyErased) {
        this.alreadyErased = alreadyErased;
    }
}
