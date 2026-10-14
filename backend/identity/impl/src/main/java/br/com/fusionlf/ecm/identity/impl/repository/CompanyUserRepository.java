package br.com.fusionlf.ecm.identity.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class CompanyUserRepository extends AbstractRepository<CompanyUserEntity, UUID> {

    private static final Set<String> SORTABLE_PROPERTIES = Set.of("createdAt", "updatedAt", "status");

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByCompanyIdAndUserId(UUID companyId, UUID userId) {
        if (companyId == null || userId == null) {
            return false;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(cu) FROM CompanyUserEntity cu WHERE cu.companyId = :companyId AND cu.userId = :userId", Long.class)
                .setParameter("companyId", companyId)
                .setParameter("userId", userId)
                .getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<CompanyUserEntity> findByCompanyIdAndUserId(UUID companyId, UUID userId) {
        if (companyId == null || userId == null) {
            return Optional.empty();
        }
        try {
            CompanyUserEntity entity = entityManager.createQuery(
                            "SELECT cu FROM CompanyUserEntity cu WHERE cu.companyId = :companyId AND cu.userId = :userId", CompanyUserEntity.class)
                    .setParameter("companyId", companyId)
                    .setParameter("userId", userId)
                    .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (jakarta.persistence.NoResultException e) {
            return Optional.empty();
        }
    }

    /**
     * B8.1-fix (Y-1): tenant-scoped lookup by identity, not by id alone. This is the query the ACL
     * anti-oracle needs: "is this id a member of <caller tenant>?" instead of "does this id exist?".
     * It has no {@code CompanyContext} dependency and raises nothing - an absence is an empty
     * {@code Optional}, never a {@code CompanyUserNotFoundException} whose literal carries the
     * probed id, and never a {@code TenantRequiredException} when the caller has no tenant context.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<CompanyUserEntity> findByIdAndCompanyId(UUID id, UUID companyId) {
        if (id == null || companyId == null) {
            return Optional.empty();
        }
        return entityManager.createQuery(
                        "SELECT cu FROM CompanyUserEntity cu WHERE cu.id = :id AND cu.companyId = :companyId",
                        CompanyUserEntity.class)
                .setParameter("id", id)
                .setParameter("companyId", companyId)
                .setMaxResults(1)
                .getResultList()
                .stream()
                .findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<CompanyUserEntity> findByUserId(UUID userId) {
        if (userId == null) {
            return List.of();
        }
        return entityManager.createQuery(
                        "SELECT cu FROM CompanyUserEntity cu WHERE cu.userId = :userId", CompanyUserEntity.class)
                .setParameter("userId", userId)
                .getResultList();
    }

    /**
     * Every {@code ACTIVE} membership of one user, in no particular order. This is the read
     * side of the global-block cascade (SPEC B): the writer side is the single choke point
     * {@code CompanyUserSuspension}, reached through {@code GlobalBlockCascader}.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<CompanyUserEntity> findActiveByUserId(UUID userId) {
        if (userId == null) {
            return List.of();
        }
        return entityManager.createQuery(
                        "SELECT cu FROM CompanyUserEntity cu WHERE cu.userId = :userId AND cu.status = :status",
                        CompanyUserEntity.class)
                .setParameter("userId", userId)
                .setParameter("status", CompanyUserStatus.ACTIVE)
                .getResultList();
    }

    /**
     * Cascade debt of one company: {@code ACTIVE} memberships whose {@code app_user} is no
     * longer {@code ACTIVE}. One atomic unit of the convergence batch — the caller commits or
     * rolls back the whole company, never half of it.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<CompanyUserEntity> findActiveOfBlockedUsersInCompany(UUID companyId) {
        if (companyId == null) {
            return List.of();
        }
        return entityManager.createQuery(
                        "SELECT cu FROM CompanyUserEntity cu WHERE cu.companyId = :companyId "
                                + "AND cu.status = :membershipStatus AND EXISTS ("
                                + "SELECT 1 FROM UserEntity u WHERE u.id = cu.userId "
                                + "AND u.globalStatus <> :userStatus)",
                        CompanyUserEntity.class)
                .setParameter("companyId", companyId)
                .setParameter("membershipStatus", CompanyUserStatus.ACTIVE)
                .setParameter("userStatus", br.com.fusionlf.ecm.identity.api.domain.UserStatus.ACTIVE)
                .getResultList();
    }

    /**
     * Cursor page over the companies that still carry cascade debt, ordered by company id.
     * A {@code null} cursor starts before the first company; the caller resumes by passing
     * back the last id of the previous page.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<UUID> findDebtCompanyIds(UUID afterCompanyId, int limit) {
        String base = "SELECT DISTINCT cu.companyId FROM CompanyUserEntity cu "
                + "WHERE cu.status = :membershipStatus AND EXISTS ("
                + "SELECT 1 FROM UserEntity u WHERE u.id = cu.userId AND u.globalStatus <> :userStatus)";
        String ordered = afterCompanyId == null
                ? base + " ORDER BY cu.companyId"
                : base + " AND cu.companyId > :after ORDER BY cu.companyId";
        jakarta.persistence.TypedQuery<UUID> query = entityManager.createQuery(ordered, UUID.class)
                .setParameter("membershipStatus", CompanyUserStatus.ACTIVE)
                .setParameter("userStatus", br.com.fusionlf.ecm.identity.api.domain.UserStatus.ACTIVE);
        if (afterCompanyId != null) {
            query.setParameter("after", afterCompanyId);
        }
        return query.setMaxResults(limit).getResultList();
    }

    /**
     * Debt report source for the backfill dry-run: one row per indebted company,
     * {@code [companyId, membershipCount]}. Read-only by contract — the dry-run writes nothing.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<Object[]> countDebtByCompany() {
        return entityManager.createQuery(
                        "SELECT cu.companyId, COUNT(cu) FROM CompanyUserEntity cu "
                                + "WHERE cu.status = :membershipStatus AND EXISTS ("
                                + "SELECT 1 FROM UserEntity u WHERE u.id = cu.userId "
                                + "AND u.globalStatus <> :userStatus) "
                                + "GROUP BY cu.companyId ORDER BY cu.companyId",
                        Object[].class)
                .setParameter("membershipStatus", CompanyUserStatus.ACTIVE)
                .setParameter("userStatus", br.com.fusionlf.ecm.identity.api.domain.UserStatus.ACTIVE)
                .getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<CompanyUserEntity> findByInviteTokenHash(String inviteTokenHash) {
        if (inviteTokenHash == null) {
            return Optional.empty();
        }
        try {
            CompanyUserEntity entity = entityManager.createQuery(
                            "SELECT cu FROM CompanyUserEntity cu WHERE cu.inviteTokenHash = :hash", CompanyUserEntity.class)
                    .setParameter("hash", inviteTokenHash)
                    .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (jakarta.persistence.NoResultException e) {
            return Optional.empty();
        }
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<CompanyUserEntity> findByCompanyIdWithSearch(UUID companyId, String search,
                                                             CompanyUserStatus status, Pageable pageable) {
        if (companyId == null) {
            return Page.empty(pageable);
        }
        String lowered = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase() + "%";
        String conditions = "cu.companyId = :companyId"
                + (status == null ? "" : " AND cu.status = :status")
                + (lowered == null ? "" : " AND (LOWER(u.name) LIKE :search OR LOWER(u.email) LIKE :search)");
        jakarta.persistence.TypedQuery<Long> countQuery = entityManager.createQuery(
                        "SELECT COUNT(cu) FROM CompanyUserEntity cu JOIN UserEntity u ON u.id = cu.userId WHERE " + conditions, Long.class)
                .setParameter("companyId", companyId);
        if (status != null) {
            countQuery.setParameter("status", status);
        }
        if (lowered != null) {
            countQuery.setParameter("search", lowered);
        }
        Long total = countQuery.getSingleResult();
        jakarta.persistence.TypedQuery<CompanyUserEntity> contentQuery = entityManager.createQuery(
                        "SELECT cu FROM CompanyUserEntity cu JOIN UserEntity u ON u.id = cu.userId WHERE " + conditions + buildOrderBy(pageable),
                        CompanyUserEntity.class)
                .setParameter("companyId", companyId);
        if (status != null) {
            contentQuery.setParameter("status", status);
        }
        if (lowered != null) {
            contentQuery.setParameter("search", lowered);
        }
        List<CompanyUserEntity> content = contentQuery
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();
        return new PageImpl<>(content, pageable, total != null ? total : 0L);
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<CompanyUserEntity> findByCompanyId(UUID companyId, Pageable pageable) {
        if (companyId == null) {
            return Page.empty(pageable);
        }
        Long total = entityManager.createQuery(
                        "SELECT COUNT(cu) FROM CompanyUserEntity cu WHERE cu.companyId = :companyId", Long.class)
                .setParameter("companyId", companyId)
                .getSingleResult();

        String baseQuery = "SELECT cu FROM CompanyUserEntity cu WHERE cu.companyId = :companyId";
        String orderBy = buildOrderBy(pageable);
        List<CompanyUserEntity> content = entityManager.createQuery(baseQuery + orderBy, CompanyUserEntity.class)
                .setParameter("companyId", companyId)
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();
        return new PageImpl<>(content, pageable, total != null ? total : 0L);
    }

    private String buildOrderBy(Pageable pageable) {
        if (pageable == null || pageable.getSort() == null || !pageable.getSort().isSorted()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(" ORDER BY ");
        boolean first = true;
        for (org.springframework.data.domain.Sort.Order order : pageable.getSort()) {
            String prop = order.getProperty();
            if (!SORTABLE_PROPERTIES.contains(prop)) {
                throw new IllegalArgumentException("Invalid sort property: " + prop);
            }
            if (!first) {
                sb.append(", ");
            }
            sb.append("cu.").append(prop).append(" ").append(order.getDirection().name());
            first = false;
        }
        return sb.toString();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByCompanyIdAndEmail(UUID companyId, String email) {
        if (companyId == null || email == null) {
            return false;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(cu) FROM CompanyUserEntity cu JOIN UserEntity u ON cu.userId = u.id " +
                                "WHERE cu.companyId = :companyId AND LOWER(u.email) = :email", Long.class)
                .setParameter("companyId", companyId)
                .setParameter("email", email.toLowerCase())
                .getSingleResult();
        return count != null && count > 0;
    }
}
