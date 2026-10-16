package br.com.fusionlf.ecm.accesscontrol.api.domain;

public enum GrantOrigin {

    MANUAL,
    ROOT_SEEDER,
    LEGACY_SEED,

    /**
     * ADR-024: the system-owned {@code EVERYONE} baseline of the tenant root. Written only by the
     * provisioner/seeder and by the convergence migration (M2), never by a client payload. It is
     * evaluated {@code node-local} by {@code NodePermissionResolver} so the root's WRITE does not
     * propagate to the corporate content (C1).
     */
    ROOT_BASELINE;

    public boolean isRemovableLegacySeed() {
        return this == LEGACY_SEED;
    }

    /** {@code true} for the system-owned root baseline — the origin a write path must preserve. */
    public boolean isSystemOwned() {
        return this == ROOT_BASELINE;
    }
}
