package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;

/**
 * Append-only audit port (ADR-002 section 3.1). The implementation joins the
 * caller's transaction (REQUIRED propagation), enriches actor/IP and derives
 * hashes/retention. Any failure becomes {@link AuditUnavailableException}
 * rejecting the caller's operation -- fail-closed, never async, never swallowed.
 */
public interface AuditRecorder {

    void record(AuditEventDraft draft) throws AuditUnavailableException;
}
