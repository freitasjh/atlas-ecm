package br.com.fusionlf.ecm.identity.api.domain;

/**
 * Provenance of a {@code company_user} suspension.
 *
 * <p>A {@code null} source on a {@code SUSPENDED} row means <b>unknown</b> and is fail-closed:
 * every reader in the system denies on {@code status <> ACTIVE} without consulting the source,
 * so an unknown provenance can never widen access. The only value ever written is
 * {@code GLOBAL_BLOCK}, and only by the single choke point
 * {@code CompanyUserSuspension} (identity/impl) — enforced by the
 * {@code chk_company_user_suspension_source} CHECK in migration
 * {@code V20261010001}, which rejects any other non-null value at the database level.</p>
 */
public enum SuspensionSource {
    GLOBAL_BLOCK
}
