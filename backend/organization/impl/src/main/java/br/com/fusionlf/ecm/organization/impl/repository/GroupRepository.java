package br.com.fusionlf.ecm.organization.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class GroupRepository extends AbstractRepository<GroupEntity, UUID> {

    private static final Set<String> SORTABLE = Set.of("name", "code", "createdAt", "status", "type");

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<GroupEntity> findByIdAndCompany(UUID id, UUID companyId) {
        TypedQuery<GroupEntity> query = entityManager.createQuery(
                "SELECT g FROM GroupEntity g WHERE g.id = :id AND g.companyId = :companyId", GroupEntity.class);
        query.setParameter("id", id);
        query.setParameter("companyId", companyId);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<GroupEntity> findByCompanyAndCode(UUID companyId, String code) {
        TypedQuery<GroupEntity> query = entityManager.createQuery(
                "SELECT g FROM GroupEntity g WHERE g.companyId = :companyId AND g.code = :code", GroupEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("code", code);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<GroupEntity> findSystemByCompany(UUID companyId) {
        TypedQuery<GroupEntity> query = entityManager.createQuery(
                "SELECT g FROM GroupEntity g WHERE g.companyId = :companyId AND g.type = :type", GroupEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("type", GroupType.SYSTEM);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByCompanyAndCode(UUID companyId, String code) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(g) FROM GroupEntity g WHERE g.companyId = :companyId AND g.code = :code", Long.class);
        query.setParameter("companyId", companyId);
        query.setParameter("code", code);
        Long count = query.getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<GroupEntity> findByCompany(UUID companyId, String q, GroupStatus status, GroupType type, Pageable pageable) {
        StringBuilder jpql = new StringBuilder("SELECT g FROM GroupEntity g WHERE g.companyId = :companyId");
        if (q != null && !q.isBlank()) {
            jpql.append(" AND (LOWER(g.name) LIKE :q OR LOWER(g.code) LIKE :q)");
        }
        if (status != null) {
            jpql.append(" AND g.status = :status");
        }
        if (type != null) {
            jpql.append(" AND g.type = :type");
        }
        jpql.append(buildOrderBy(pageable.getSort()));

        TypedQuery<GroupEntity> query = entityManager.createQuery(jpql.toString(), GroupEntity.class);
        query.setParameter("companyId", companyId);
        bindFilterParams(query, q, status, type);
        List<GroupEntity> content = query
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();

        StringBuilder countJpql = new StringBuilder("SELECT COUNT(g) FROM GroupEntity g WHERE g.companyId = :companyId");
        if (q != null && !q.isBlank()) {
            countJpql.append(" AND (LOWER(g.name) LIKE :q OR LOWER(g.code) LIKE :q)");
        }
        if (status != null) {
            countJpql.append(" AND g.status = :status");
        }
        if (type != null) {
            countJpql.append(" AND g.type = :type");
        }
        TypedQuery<Long> countQuery = entityManager.createQuery(countJpql.toString(), Long.class);
        countQuery.setParameter("companyId", companyId);
        bindFilterParams(countQuery, q, status, type);
        Long total = countQuery.getSingleResult();

        return new PageImpl<>(content, pageable, total == null ? 0 : total);
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<GroupEntity> findByIdsAndCompany(List<UUID> ids, UUID companyId) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        TypedQuery<GroupEntity> query = entityManager.createQuery(
                "SELECT g FROM GroupEntity g WHERE g.id IN :ids AND g.companyId = :companyId", GroupEntity.class);
        query.setParameter("ids", ids);
        query.setParameter("companyId", companyId);
        return query.getResultList();
    }

    private void bindFilterParams(jakarta.persistence.Query query, String q, GroupStatus status, GroupType type) {
        if (q != null && !q.isBlank()) {
            query.setParameter("q", "%" + q.trim().toLowerCase() + "%");
        }
        if (status != null) {
            query.setParameter("status", status);
        }
        if (type != null) {
            query.setParameter("type", type);
        }
    }

    private String buildOrderBy(Sort sort) {
        if (sort == null || sort.isUnsorted()) {
            return " ORDER BY g.name ASC";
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
            sb.append("g.").append(order.getProperty()).append(" ").append(order.getDirection().name());
            first = false;
        }
        if (first) {
            return " ORDER BY g.name ASC";
        }
        return sb.toString();
    }
}
