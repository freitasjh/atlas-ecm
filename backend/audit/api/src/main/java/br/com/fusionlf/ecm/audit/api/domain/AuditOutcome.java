package br.com.fusionlf.ecm.audit.api.domain;

/**
 * Outcome vocabulary of {@code audit_event.outcome} (ADR-001 section 3.1):
 * persisted verbatim by the {@code ck_audit_event_outcome} CHECK and mapped on
 * the entity with {@code @Enumerated(EnumType.STRING)}.
 */
public enum AuditOutcome {
    SUCCESS,
    REJECTED,
    FAILED
}
