package br.com.fusionlf.ecm.audit.api.domain;

/**
 * Kind discriminator of a retention run (SPEC §5.4/D-A, §5.5): lives inside
 * {@code retention_purge_run.counts.run_kind}, never in its own column.
 */
public enum RunKind {
    PURGE,
    ERASURE
}
