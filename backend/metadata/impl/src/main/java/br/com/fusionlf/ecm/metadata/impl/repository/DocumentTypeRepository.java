package br.com.fusionlf.ecm.metadata.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import jakarta.persistence.LockModeType;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class DocumentTypeRepository extends AbstractRepository<DocumentTypeEntity, UUID> {

    private static final Set<String> SORTABLE = Set.of("name", "code", "createdAt", "status");

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<DocumentTypeEntity> findByIdAndCompany(UUID id, UUID companyId) {
        TypedQuery<DocumentTypeEntity> query = entityManager.createQuery(
                "SELECT t FROM DocumentTypeEntity t WHERE t.id = :id AND t.companyId = :companyId",
                DocumentTypeEntity.class);
        query.setParameter("id", id);
        query.setParameter("companyId", companyId);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<DocumentTypeEntity> findByIdAndCompanyId(UUID id, UUID companyId) {
        return findByIdAndCompany(id, companyId);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public Optional<DocumentTypeEntity> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId) {
        TypedQuery<DocumentTypeEntity> query = entityManager.createQuery(
                "SELECT t FROM DocumentTypeEntity t WHERE t.id = :id AND t.companyId = :companyId",
                DocumentTypeEntity.class);
        query.setParameter("id", id);
        query.setParameter("companyId", companyId);
        query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<DocumentTypeEntity> findByIdAndCompanyIdForShare(UUID id, UUID companyId) {
        return findByIdAndCompany(id, companyId);
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<DocumentTypeEntity> findByParentTypeId(UUID parentTypeId) {
        TypedQuery<DocumentTypeEntity> query = entityManager.createQuery(
                "SELECT t FROM DocumentTypeEntity t WHERE t.parentTypeId = :parentTypeId",
                DocumentTypeEntity.class);
        query.setParameter("parentTypeId", parentTypeId);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<DocumentTypeEntity> findDescendants(UUID typeId, UUID companyId) {
        String sql = "WITH RECURSIVE chain(type_id, parent_type_id, depth) AS ("
                + " SELECT id, parent_type_id, 1 FROM document_type WHERE id = :typeId AND company_id = :companyId"
                + " UNION ALL"
                + " SELECT dt.id, dt.parent_type_id, c.depth + 1"
                + " FROM document_type dt JOIN chain c ON dt.parent_type_id = c.type_id"
                + " WHERE dt.company_id = :companyId AND c.depth < 3"
                + ")"
                + " CYCLE type_id SET is_cycle TO true DEFAULT false USING path"
                + " SELECT dt.* FROM document_type dt JOIN chain c ON dt.id = c.type_id"
                + " WHERE dt.id <> :typeId"
                + " ORDER BY dt.id";
        @SuppressWarnings("unchecked")
        List<DocumentTypeEntity> result = entityManager.createNativeQuery(sql, DocumentTypeEntity.class)
                .setParameter("typeId", typeId)
                .setParameter("companyId", companyId)
                .getResultList();
        return result;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByCompanyAndCode(UUID companyId, String code) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(t) FROM DocumentTypeEntity t WHERE t.companyId = :companyId AND t.code = :code",
                Long.class);
        query.setParameter("companyId", companyId);
        query.setParameter("code", code);
        Long count = query.getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<DocumentTypeEntity> findByCompany(UUID companyId, String q, DocumentTypeStatus status,
                                                  Pageable pageable) {
        StringBuilder jpql = new StringBuilder("SELECT t FROM DocumentTypeEntity t WHERE t.companyId = :companyId");
        if (q != null && !q.isBlank()) {
            jpql.append(" AND (LOWER(t.name) LIKE :q OR LOWER(t.code) LIKE :q)");
        }
        if (status != null) {
            jpql.append(" AND t.status = :status");
        }
        jpql.append(buildOrderBy(pageable.getSort()));

        TypedQuery<DocumentTypeEntity> query = entityManager.createQuery(jpql.toString(), DocumentTypeEntity.class);
        query.setParameter("companyId", companyId);
        bindFilterParams(query, q, status);
        List<DocumentTypeEntity> content = query
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();

        StringBuilder countJpql = new StringBuilder(
                "SELECT COUNT(t) FROM DocumentTypeEntity t WHERE t.companyId = :companyId");
        if (q != null && !q.isBlank()) {
            countJpql.append(" AND (LOWER(t.name) LIKE :q OR LOWER(t.code) LIKE :q)");
        }
        if (status != null) {
            countJpql.append(" AND t.status = :status");
        }
        TypedQuery<Long> countQuery = entityManager.createQuery(countJpql.toString(), Long.class);
        countQuery.setParameter("companyId", companyId);
        bindFilterParams(countQuery, q, status);
        Long total = countQuery.getSingleResult();

        return new PageImpl<>(content, pageable, total == null ? 0 : total);
    }

    private void bindFilterParams(jakarta.persistence.Query query, String q, DocumentTypeStatus status) {
        if (q != null && !q.isBlank()) {
            query.setParameter("q", "%" + q.trim().toLowerCase() + "%");
        }
        if (status != null) {
            query.setParameter("status", status);
        }
    }

    private String buildOrderBy(Sort sort) {
        if (sort == null || sort.isUnsorted()) {
            return " ORDER BY t.name ASC";
        }
        StringBuilder sb = new StringBuilder(" ORDER BY ");
        boolean first = true;
        for (Sort.Order order : sort) {
            if (!SORTABLE.contains(order.getProperty())) {
                continue;
            }
            if (!first) {
                sb.append(", ");
            }
            sb.append("t.").append(order.getProperty()).append(" ").append(order.getDirection().name());
            first = false;
        }
        if (first) {
            return " ORDER BY t.name ASC";
        }
        return sb.toString();
    }
}
