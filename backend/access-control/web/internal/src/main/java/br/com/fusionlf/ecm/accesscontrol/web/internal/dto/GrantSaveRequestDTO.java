package br.com.fusionlf.ecm.accesscontrol.web.internal.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Canonical ADR-018 replace-set payload: {@code grants} plus the two contract fields.
 *
 * <p>{@code idempotencyKey} is mandatory on the canonical contract; {@code confirmPublicExposure}
 * is conditionally mandatory and only becomes meaningful when the set contains an
 * {@code EVERYONE} subject. A missing {@code grants} list is structural ({@code 400}); a missing
 * {@code idempotencyKey} is structural too ({@code 400}); the EVERYONE confirmation is the single
 * conditional absence classified as semantic ({@code 422}).</p>
 */
public class GrantSaveRequestDTO {

    @NotNull
    private List<@Valid GrantSaveItemDTO> grants;

    private String idempotencyKey;

    private Boolean confirmPublicExposure;

    public GrantSaveRequestDTO() {
    }

    public List<GrantSaveItemDTO> getGrants() {
        return grants;
    }

    public void setGrants(List<GrantSaveItemDTO> grants) {
        this.grants = grants;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public Boolean getConfirmPublicExposure() {
        return confirmPublicExposure;
    }

    public void setConfirmPublicExposure(Boolean confirmPublicExposure) {
        this.confirmPublicExposure = confirmPublicExposure;
    }
}
