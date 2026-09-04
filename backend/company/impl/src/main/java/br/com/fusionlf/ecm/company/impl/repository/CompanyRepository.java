package br.com.fusionlf.ecm.company.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class CompanyRepository extends AbstractRepository<CompanyEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsBySlug(String slug) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(c) FROM CompanyEntity c WHERE c.slug = :slug", Long.class);
        query.setParameter("slug", slug);
        Long count = query.getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByDocument(String document) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(c) FROM CompanyEntity c WHERE c.document = :document", Long.class);
        query.setParameter("document", document);
        Long count = query.getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<CompanyEntity> findBySlug(String slug) {
        TypedQuery<CompanyEntity> query = entityManager.createQuery(
                "SELECT c FROM CompanyEntity c WHERE c.slug = :slug", CompanyEntity.class);
        query.setParameter("slug", slug);
        query.setMaxResults(1);
        List<CompanyEntity> result = query.getResultList();
        return result.stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<CompanyEntity> findByDocument(String document) {
        TypedQuery<CompanyEntity> query = entityManager.createQuery(
                "SELECT c FROM CompanyEntity c WHERE c.document = :document", CompanyEntity.class);
        query.setParameter("document", document);
        query.setMaxResults(1);
        List<CompanyEntity> result = query.getResultList();
        return result.stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<CompanyEntity> findAll(Specification<CompanyEntity> spec, Pageable pageable) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        CriteriaQuery<CompanyEntity> cq = cb.createQuery(CompanyEntity.class);
        Root<CompanyEntity> root = cq.from(CompanyEntity.class);
        Predicate predicate = spec != null ? spec.toPredicate(root, cq, cb) : null;
        if (predicate != null) {
            cq.where(predicate);
        }
        applySorting(cq, root, cb, pageable.getSort());

        List<CompanyEntity> content = entityManager.createQuery(cq)
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();

        CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
        Root<CompanyEntity> countRoot = countQuery.from(CompanyEntity.class);
        Predicate countPredicate = spec != null ? spec.toPredicate(countRoot, countQuery, cb) : null;
        countQuery.select(cb.count(countRoot));
        if (countPredicate != null) {
            countQuery.where(countPredicate);
        }
        Long total = entityManager.createQuery(countQuery).getSingleResult();

        return new PageImpl<>(content, pageable, total);
    }

    private void applySorting(CriteriaQuery<CompanyEntity> cq, Root<CompanyEntity> root,
                              CriteriaBuilder cb, Sort sort) {
        if (sort == null || sort.isUnsorted()) {
            return;
        }
        List<Order> orders = new ArrayList<>();
        for (Sort.Order order : sort) {
            if (order.isAscending()) {
                orders.add(cb.asc(root.get(order.getProperty())));
            } else {
                orders.add(cb.desc(root.get(order.getProperty())));
            }
        }
        cq.orderBy(orders);
    }
}
