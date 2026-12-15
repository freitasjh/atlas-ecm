package br.com.fusionlf.ecm.audit.api.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Tenant-scoped read port of the append-only trail (COV-010, ADR-002
 * section 3.6). The company ALWAYS comes from the caller-supplied
 * {@code companyId} -- in production the controller passes
 * {@code CompanyContext}; a client-supplied company parameter is never
 * even read, let alone used as a filter. There is no write method: the
 * trail is immutable (ADR-001). Port lives in {@code audit/api} so the
 * controller reaches it through the API only (C-10 batch 7.1).
 */
public interface AuditEventQueryService {

    /** Constant anti-oracle message: foreign and nonexistent resources answer identically. */
    String NOT_FOUND_MESSAGE = "Resource not found";

    /**
     * One page of the actor's own tenant, {@code occurred_at DESC}.
     *
     * @param resourceId explicit resource: when present and not found in THIS tenant
     *                   (foreign or nonexistent), throws the constant anti-oracle 404
     */
    Page<AuditEventView> query(UUID companyId, String resourceType, UUID resourceId,
                             UUID actorCompanyUserId, OffsetDateTime from, OffsetDateTime to,
                             Pageable pageable);
}
