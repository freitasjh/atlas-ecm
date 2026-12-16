package br.com.fusionlf.ecm.audit.web.internal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /internal/audit/retention/purge-runs/{runId}/confirm}
 * (ADR-001, SPEC section 8.1 frozen shape): the SHA-256 confirmation hash the
 * second administrator read from the request response. Shape is validated
 * here (64 lowercase hex, the CHECK form of {@code retention_purge_run});
 * equality with the stored hash is the service's refusal (422 HASH_MISMATCH).
 */
public class RetentionPurgeConfirmDTO {

    @NotBlank(message = "confirmationHash is required")
    @Size(min = 64, max = 64, message = "confirmationHash must be 64 hex chars")
    @Pattern(regexp = "^[0-9a-f]{64}$", message = "confirmationHash must be lowercase hex")
    private String confirmationHash;

    public RetentionPurgeConfirmDTO() {
    }

    public RetentionPurgeConfirmDTO(String confirmationHash) {
        this.confirmationHash = confirmationHash;
    }

    public String getConfirmationHash() {
        return confirmationHash;
    }

    public void setConfirmationHash(String confirmationHash) {
        this.confirmationHash = confirmationHash;
    }
}
