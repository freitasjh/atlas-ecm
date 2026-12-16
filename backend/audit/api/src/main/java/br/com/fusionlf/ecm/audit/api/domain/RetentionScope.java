package br.com.fusionlf.ecm.audit.api.domain;

/**
 * Scope vocabulary of {@code retention_policy.scope} (SPEC §5.5, C-11/ADR-001):
 * persisted verbatim by the {@code ck_retention_policy_scope} CHECK and mapped
 * on the entity with {@code @Enumerated(EnumType.STRING)}.
 */
public enum RetentionScope {
    GLOBAL,
    TENANT,
    TYPE
}
