package br.com.fusionlf.ecm.identity.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class UserRepository extends AbstractRepository<UserEntity, UUID> {

    /** The only sort properties a caller may name; anything else is dropped, never concatenated. */
    private static final Set<String> SORTABLE_PROPERTIES = Set.of(
            "name", "email", "username", "globalStatus", "createdAt", "updatedAt");

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<UserEntity> findByIds(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery(
                        "SELECT u FROM UserEntity u WHERE u.id IN :ids", UserEntity.class)
                .setParameter("ids", ids)
                .getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByEmailLower(String email) {
        if (email == null) {
            return false;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(u) FROM UserEntity u WHERE LOWER(u.email) = :email", Long.class)
                .setParameter("email", email.toLowerCase())
                .getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<UserEntity> findByEmailLower(String email) {
        if (email == null) {
            return Optional.empty();
        }
        try {
            UserEntity entity = entityManager.createQuery(
                            "SELECT u FROM UserEntity u WHERE LOWER(u.email) = :email", UserEntity.class)
                    .setParameter("email", email.toLowerCase())
                    .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (jakarta.persistence.NoResultException e) {
            return Optional.empty();
        }
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByUsernameLower(String username) {
        if (username == null) {
            return false;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(u) FROM UserEntity u WHERE LOWER(u.username) = :username", Long.class)
                .setParameter("username", username.toLowerCase())
                .getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<UserEntity> findByUsername(String username) {
        if (username == null) {
            return Optional.empty();
        }
        try {
            UserEntity entity = entityManager.createQuery(
                            "SELECT u FROM UserEntity u WHERE u.username = :username", UserEntity.class)
                    .setParameter("username", username)
                    .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (jakarta.persistence.NoResultException e) {
            return Optional.empty();
        }
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<UserEntity> findByUsernameLower(String username) {
        if (username == null) {
            return Optional.empty();
        }
        try {
            UserEntity entity = entityManager.createQuery(
                            "SELECT u FROM UserEntity u WHERE LOWER(u.username) = :username", UserEntity.class)
                    .setParameter("username", username.toLowerCase())
                    .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (jakarta.persistence.NoResultException e) {
            return Optional.empty();
        }
    }

    /**
     * acl-global-row-scope (A-2): the scoped list of {@code app_user}. {@code app_user} is a
     * GLOBAL row, so {@code companyId == null} means "no narrowing" and is the platform's reach —
     * a tenant caller must never land on that branch, which is why
     * {@code UserServiceImpl.findAll} fails closed when the tenant is unresolved before it gets
     * here.
     *
     * <p>The narrowing is an {@code EXISTS} on {@code company_user} rather than a join, so a
     * person with two memberships in the tenant cannot be duplicated and cannot distort the page
     * boundaries, and the count query is the same predicate — the total is the number of rows the
     * page is drawn from, not the size of the table it was filtered from.</p>
     *
     * <p>Every value is a bound parameter; only the fixed clause skeletons and the allowlisted
     * sort come from the caller, so no request-supplied text ever reaches the query text.</p>
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<UserEntity> findInScopeOf(UUID companyId, String search, UserStatus status, Pageable pageable) {
        Pageable capped = pageable == null ? PageRequest.of(0, 20) : pageable;
        String conditions = "1 = 1";
        if (companyId != null) {
            conditions += " AND EXISTS (SELECT 1 FROM CompanyUserEntity cu "
                    + "WHERE cu.userId = u.id AND cu.companyId = :companyId)";
        }
        if (status != null) {
            conditions += " AND u.globalStatus = :status";
        }
        String lowered = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase() + "%";
        if (lowered != null) {
            conditions += " AND (LOWER(u.name) LIKE :search OR LOWER(u.email) LIKE :search)";
        }

        TypedQuery<Long> countQuery = entityManager.createQuery(
                "SELECT COUNT(u) FROM UserEntity u WHERE " + conditions, Long.class);
        TypedQuery<UserEntity> contentQuery = entityManager.createQuery(
                "SELECT u FROM UserEntity u WHERE " + conditions + orderBy(capped.getSort()), UserEntity.class);
        if (companyId != null) {
            countQuery.setParameter("companyId", companyId);
            contentQuery.setParameter("companyId", companyId);
        }
        if (status != null) {
            countQuery.setParameter("status", status);
            contentQuery.setParameter("status", status);
        }
        if (lowered != null) {
            countQuery.setParameter("search", lowered);
            contentQuery.setParameter("search", lowered);
        }
        Long total = countQuery.getSingleResult();
        List<UserEntity> content = contentQuery
                .setFirstResult((int) capped.getOffset())
                .setMaxResults(capped.getPageSize())
                .getResultList();
        return new PageImpl<>(content, capped, total != null ? total : 0L);
    }

    /**
     * Allowlisted order-by. A sort property is client input, so an unknown one is dropped instead
     * of concatenated; without a tie-breaker the paging is non-deterministic, which would let one
     * member of a tenant show up on two pages and another on none.
     */
    private String orderBy(Sort sort) {
        StringBuilder sb = new StringBuilder(" ORDER BY u.id ASC");
        if (sort == null || !sort.isSorted()) {
            return sb.toString();
        }
        List<String> accepted = new ArrayList<>();
        for (Sort.Order order : sort) {
            if (order != null && SORTABLE_PROPERTIES.contains(order.getProperty())) {
                accepted.add("u." + order.getProperty() + " " + order.getDirection().name());
            }
        }
        if (!accepted.isEmpty()) {
            sb.insert(" ORDER BY ".length(), String.join(", ", accepted) + ",");
        }
        return sb.toString();
    }
}
