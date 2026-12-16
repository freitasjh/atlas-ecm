package br.com.fusionlf.ecm.audit.api.domain;

/**
 * Status vocabulary of {@code retention_purge_run.status} (SPEC §5.5,
 * C-11/ADR-001): persisted verbatim by the
 * {@code ck_retention_purge_run_status} CHECK and mapped on the entity with
 * {@code @Enumerated(EnumType.STRING)}.
 */
public enum RunStatus {
    RUNNING,
    COMPLETED,
    FAILED,
    REJECTED
}
