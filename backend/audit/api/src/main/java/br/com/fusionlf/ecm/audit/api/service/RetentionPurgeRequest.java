package br.com.fusionlf.ecm.audit.api.service;

import java.util.UUID;

/**
 * Caller-owned facts of one manual purge request (C-11/ADR-001, SPEC section
 * 5.5). Actor identity is NOT a component by construction: the impl derives
 * {@code requested_by} from the ambient company context, so the requesting
 * administrator cannot be supplied.
 *
 * @param companyId target tenant; {@code null} means the ambient context
 *                  tenant. A foreign value by a non-platform actor answers
 *                  the constant anti-oracle 404 (mirrors the {@code
 *                  LegalHoldService} scope matrix, SPEC section 3)
 * @param global    {@code true} requests a global (all-tenant) purge run;
 *                  requires PLATFORM_ADMIN (SPEC section 8.1 route rule)
 */
public record RetentionPurgeRequest(UUID companyId, boolean global) {

    /** Tenant-scoped request over the ambient context tenant. */
    public static RetentionPurgeRequest tenant() {
        return new RetentionPurgeRequest(null, false);
    }
}
