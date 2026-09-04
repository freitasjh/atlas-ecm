package br.com.fusionlf.ecm.identity.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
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
    public Page<CompanyUserEntity> findByCompanyId(UUID companyId, Pageable pageable) {
        if (companyId == null) {
            return Page.empty(pageable);
        }
        Long total = entityManager.createQuery(
                        "SELECT COUNT(cu) FROM CompanyUserEntity cu WHERE cu.companyId = :companyId", Long.class)
                .setParameter("companyId", companyId)
                .getSingleResult();

        String baseQuery = "SELECT cu FROM CompanyUserEntity cu WHERE cu.companyId = :companyId";
        String orderBy = "";
        if (pageable.getSort() != null && pageable.getSort().isSorted()) {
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
            orderBy = sb.toString();
        }
        List<CompanyUserEntity> content = entityManager.createQuery(baseQuery + orderBy, CompanyUserEntity.class)
                .setParameter("companyId", companyId)
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();
        return new PageImpl<>(content, pageable, total != null ? total : 0L);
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
