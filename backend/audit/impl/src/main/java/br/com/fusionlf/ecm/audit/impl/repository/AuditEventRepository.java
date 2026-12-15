package br.com.fusionlf.ecm.audit.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.audit.impl.entity.AuditEventEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Repository for the append-only trail. Extends the house
 * {@link AbstractRepository} for {@code save}/{@code flush}/{@code findById}/
 * {@code findAll}, but refuses every inherited mutator in code too (COV-002
 * review 🟡): the database itself rejects UPDATE/DELETE on {@code audit_event}
 * and these overrides make the intent unmissable at compile/review time.
 */
@Repository
public class AuditEventRepository extends AbstractRepository<AuditEventEntity, UUID> {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Tenant-scoped existence probe for the anti-oracle rule (COV-010): true
     * only when the resource has an event IN THIS company. A foreign resource
     * and a nonexistent one are indistinguishable by construction.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsInCompanyByResourceId(UUID companyId, UUID resourceId) {
        Long count = entityManager.createQuery(
                        "SELECT COUNT(e) FROM AuditEventEntity e "
                                + "WHERE e.companyId = :companyId AND e.resourceId = :resourceId", Long.class)
                .setParameter("companyId", companyId)
                .setParameter("resourceId", resourceId)
                .getSingleResult();
        return count != null && count > 0;
    }

    /**
     * One page of a tenant's trail, parameterized JPQL only (no string values
     * concatenated), frozen order {@code occurredAt DESC} (ADR-002 section 3.6).
     * Every filter is optional; {@code companyId} is never optional.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<AuditEventEntity> findInCompany(UUID companyId, String resourceType, UUID resourceId,
                                                UUID actorCompanyUserId, OffsetDateTime from,
                                                OffsetDateTime to, Pageable pageable) {
        StringBuilder where = new StringBuilder("WHERE e.companyId = :companyId");
        Map<String, Object> params = new HashMap<>();
        params.put("companyId", companyId);
        if (resourceType != null && !resourceType.isBlank()) {
            where.append(" AND e.resourceType = :resourceType");
            params.put("resourceType", resourceType);
        }
        if (resourceId != null) {
            where.append(" AND e.resourceId = :resourceId");
            params.put("resourceId", resourceId);
        }
        if (actorCompanyUserId != null) {
            where.append(" AND e.actorCompanyUserId = :actorCompanyUserId");
            params.put("actorCompanyUserId", actorCompanyUserId);
        }
        if (from != null) {
            where.append(" AND e.occurredAt >= :from");
            params.put("from", from);
        }
        if (to != null) {
            where.append(" AND e.occurredAt <= :to");
            params.put("to", to);
        }
        String orderBy = " ORDER BY e.occurredAt DESC, e.eventId DESC";
        TypedQuery<AuditEventEntity> query = entityManager.createQuery(
                "SELECT e FROM AuditEventEntity e " + where + orderBy, AuditEventEntity.class);
        params.forEach(query::setParameter);
        query.setFirstResult((int) pageable.getOffset());
        query.setMaxResults(pageable.getPageSize());
        // The count query reuses the same WHERE; bind every parameter on it too.
        TypedQuery<Long> countQuery = entityManager.createQuery(
                "SELECT COUNT(e) FROM AuditEventEntity e " + where, Long.class);
        params.forEach(countQuery::setParameter);
        Long counted = countQuery.getSingleResult();
        return new PageImpl<>(query.getResultList(), pageable, counted == null ? 0L : counted);
    }

    private static UnsupportedOperationException appendOnly(String operation) {
        return new UnsupportedOperationException(
                "audit_event is append-only: " + operation + " is refused");
    }

    @Override
    public <S extends AuditEventEntity> S update(S entity) {
        throw appendOnly("update");
    }

    @Override
    public <S extends AuditEventEntity> Iterable<S> updateAll(Iterable<S> entities) {
        throw appendOnly("updateAll");
    }

    @Override
    public <S extends AuditEventEntity> S updateAndFlush(S entity) {
        throw appendOnly("updateAndFlush");
    }

    @Override
    public void deleteById(@NonNull UUID id) {
        throw appendOnly("deleteById");
    }

    @Override
    public void delete(@NonNull AuditEventEntity entity) {
        throw appendOnly("delete");
    }

    @Override
    public void deleteAllById(Iterable<? extends UUID> ids) {
        throw appendOnly("deleteAllById");
    }

    @Override
    public void deleteAll(Iterable<? extends AuditEventEntity> entities) {
        throw appendOnly("deleteAll(entities)");
    }

    @Override
    public void deleteAll() {
        throw appendOnly("deleteAll");
    }

    @Override
    public void restore(UUID id) {
        throw appendOnly("restore");
    }
}
