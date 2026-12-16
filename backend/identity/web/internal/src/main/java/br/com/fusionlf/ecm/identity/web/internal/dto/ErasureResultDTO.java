package br.com.fusionlf.ecm.identity.web.internal.dto;

import br.com.fusionlf.ecm.identity.api.service.ErasureResult;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

/**
 * Erasure-confirm response (C-11/ADR-002, SPEC section 6.4.1 route 2).
 * {@code clientIpRowsNulled} is the real count of this execution (not the
 * preview); {@code status} is {@code COMPLETED} or {@code FAILED}. No PII:
 * only ids, a count, the erased marker and a status literal.
 */
public class ErasureResultDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID userId;
    private UUID runId;
    private long clientIpRowsNulled;
    private boolean alreadyErased;
    private String status;

    public ErasureResultDTO() {
    }

    public static ErasureResultDTO from(ErasureResult result) {
        ErasureResultDTO dto = new ErasureResultDTO();
        dto.userId = result.userId();
        dto.runId = result.runId();
        dto.clientIpRowsNulled = result.clientIpRowsNulled();
        dto.alreadyErased = result.alreadyErased();
        dto.status = result.status();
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

    public long getClientIpRowsNulled() {
        return clientIpRowsNulled;
    }

    public void setClientIpRowsNulled(long clientIpRowsNulled) {
        this.clientIpRowsNulled = clientIpRowsNulled;
    }

    public boolean isAlreadyErased() {
        return alreadyErased;
    }

    public void setAlreadyErased(boolean alreadyErased) {
        this.alreadyErased = alreadyErased;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
