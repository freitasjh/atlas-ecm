package br.com.fusionlf.ecm.accesscontrol.api.service;

/**
 * Outcome of one ACL audit purge batch (C-11/ADR-001, SPEC section 5.5):
 * rows of {@code acl_audit_event} deleted first (child-first), then rows of
 * {@code acl_audit_operation} deleted in the same batch transaction once
 * childless. Mirrors the {@code acl_audit_events_deleted} /
 * {@code acl_audit_operations_deleted} keys of the run {@code counts} schema
 * (SPEC section 5.4).
 */
public record AclAuditPurgeResult(long eventsDeleted, long operationsDeleted) {
}
