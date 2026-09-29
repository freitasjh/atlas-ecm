package br.com.fusionlf.ecm.accesscontrol.api.domain;

/**
 * Declared shape of a permission payload.
 *
 * <p>ADR-018 accepts only the canonical capabilities array. The internal DTO
 * ({@code GrantSaveItemDTO#level}) still exposes the legacy single-level shape and is served by
 * the untouched controller until B6.2; the transitional contract exists so that path is audited
 * like every other write instead of mutating grants without audit.</p>
 */
public enum AclPayloadContract {

    /**
     * Canonical ADR-018 payload: capabilities only. {@code EVERYONE} requires
     * {@code confirmPublicExposure=true}; missing, {@code null} or {@code false} is
     * {@code 422 EVERYONE_CONFIRMATION_REQUIRED} with zero grant.
     */
    CANONICAL,

    /**
     * Transitional bridge for the internal {@code level} DTO, removed with B6.2. Capabilities are
     * already normalized by the adapter, so the only difference is that {@code EVERYONE} is
     * accepted without explicit confirmation. Such an operation is always persisted with
     * {@code confirm_public_exposure=false} plus an {@code EVERYONE_EXPOSE} child, so the exposure
     * stays visible in the audit trail, and the response carries the
     * {@code EVERYONE_PUBLIC_EXPOSURE} warning.
     */
    LEGACY_INTERNAL_DTO
}
