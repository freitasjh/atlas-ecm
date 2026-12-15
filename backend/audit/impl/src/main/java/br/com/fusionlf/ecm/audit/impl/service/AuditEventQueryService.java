package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.impl.repository.AuditEventRepository;
import br.com.fusionlf.ecm.audit.impl.entity.AuditEventEntity;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Tenant-scoped read of the append-only trail (COV-010, ADR-002 section 3.6).
 * The company ALWAYS comes from the caller-supplied {@code companyId} -- in
 * production the controller passes {@code CompanyContext}; a client-supplied
 * company parameter is never even read, let alone used as a filter. There is
 * no write method: the trail is immutable (ADR-001).
 */
@Service
public class AuditEventQueryService {

    /** Constant anti-oracle message: foreign and nonexistent resources answer identically. */
    static final String NOT_FOUND_MESSAGE = "Resource not found";

    private final AuditEventRepository repository;

    public AuditEventQueryService(AuditEventRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    /**
     * One page of the actor's own tenant, {@code occurred_at DESC}.
     *
     * @param resourceId explicit resource: when present and not found in THIS tenant
     *                   (foreign or nonexistent), throws the constant anti-oracle 404
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<AuditEventView> query(UUID companyId, String resourceType, UUID resourceId,
                                      UUID actorCompanyUserId, OffsetDateTime from, OffsetDateTime to,
                                      Pageable pageable) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(pageable, "pageable must not be null");
        if (resourceId != null && !repository.existsInCompanyByResourceId(companyId, resourceId)) {
            throw new ObjectNotFoundException(NOT_FOUND_MESSAGE);
        }
        Page<AuditEventEntity> page = repository.findInCompany(
                companyId, resourceType, resourceId, actorCompanyUserId, from, to, pageable);
        return new PageImpl<>(
                page.getContent().stream().map(AuditEventView::from).toList(),
                page.getPageable(), page.getTotalElements());
    }
}
