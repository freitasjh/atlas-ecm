package br.com.fusionlf.ecm.identity.web.internal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;

/**
 * Body of {@code POST /internal/users/{userId}/erasure-requests/{runId}/confirm}
 * (C-11/ADR-002, SPEC section 6.4): the SHA-256 confirmation hash the second
 * administrator read from the erasure-request response. Shape is validated here
 * (64 lowercase hex — the canonical form of {@code confirmationHash}); equality
 * with the stored hash is the service's refusal (422 HASH_MISMATCH).
 */
public class ErasureConfirmDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "confirmationHash is required")
    @Size(min = 64, max = 64, message = "confirmationHash must be 64 hex chars")
    @Pattern(regexp = "^[0-9a-f]{64}$", message = "confirmationHash must be lowercase hex")
    private String confirmationHash;

    public ErasureConfirmDTO() {
    }

    public ErasureConfirmDTO(String confirmationHash) {
        this.confirmationHash = confirmationHash;
    }

    public String getConfirmationHash() {
        return confirmationHash;
    }

    public void setConfirmationHash(String confirmationHash) {
        this.confirmationHash = confirmationHash;
    }
}
