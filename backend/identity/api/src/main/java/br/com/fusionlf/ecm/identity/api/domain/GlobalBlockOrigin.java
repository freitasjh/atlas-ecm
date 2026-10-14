package br.com.fusionlf.ecm.identity.api.domain;

/**
 * Origin of an {@code IDENTITY_GLOBAL_BLOCK} audit entry: which producer suspended the
 * membership. The origin is what lets an auditor tell a live platform decision
 * ({@code RUNTIME}, from {@code UserService.blockGlobal}) from the historical convergence
 * ({@code BACKFILL}, from {@code GlobalBlockBackfillService}).
 */
public enum GlobalBlockOrigin {
    RUNTIME,
    BACKFILL
}
