package br.com.fusionlf.ecm.identity.impl.repository;

import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleId;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// Exception: composite PK (CompanyUserRoleId), não extends AbstractRepository<UUID> — intentionally manual.
// AbstractRepository<T,J> is generic but this entity is @IdClass without BaseEntity coupling; keep explicit
// save/delete with @Transactional(REQUIRED) and existsById via COUNT (not fetch) to avoid N+1/fetch overhead.
@Repository
public class CompanyUserRoleRepository {

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(propagation = Propagation.REQUIRED)
    public CompanyUserRoleEntity save(CompanyUserRoleEntity entity) {
        entityManager.persist(entity);
        return entity;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void delete(CompanyUserRoleEntity entity) {
        CompanyUserRoleEntity managed = entityManager.contains(entity) ? entity : entityManager.merge(entity);
        entityManager.remove(managed);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteByCompanyUserId(UUID companyUserId) {
        entityManager.createQuery("DELETE FROM CompanyUserRoleEntity r WHERE r.companyUserId = :companyUserId")
                .setParameter("companyUserId", companyUserId)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<CompanyUserRoleEntity> findByCompanyUserId(UUID companyUserId) {
        if (companyUserId == null) {
            return List.of();
        }
        return entityManager.createQuery(
                        "SELECT r FROM CompanyUserRoleEntity r WHERE r.companyUserId = :companyUserId", CompanyUserRoleEntity.class)
                .setParameter("companyUserId", companyUserId)
                .getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<CompanyUserRoleEntity> findById(CompanyUserRoleId id) {
        if (id == null) {
            return Optional.empty();
        }
        CompanyUserRoleEntity entity = entityManager.find(CompanyUserRoleEntity.class, id);
        return Optional.ofNullable(entity);
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsById(CompanyUserRoleId id) {
        if (id == null || id.getCompanyUserId() == null || id.getRoleId() == null) {
            return false;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(r) FROM CompanyUserRoleEntity r WHERE r.companyUserId = :companyUserId AND r.roleId = :roleId", Long.class)
                .setParameter("companyUserId", id.getCompanyUserId())
                .setParameter("roleId", id.getRoleId())
                .getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<CompanyUserRoleEntity> findByRoleId(UUID roleId, Pageable pageable) {
        if (roleId == null) {
            return Page.empty(pageable);
        }
        Long total = entityManager.createQuery(
                        "SELECT COUNT(r) FROM CompanyUserRoleEntity r WHERE r.roleId = :roleId", Long.class)
                .setParameter("roleId", roleId)
                .getSingleResult();
        List<CompanyUserRoleEntity> content = entityManager.createQuery(
                        "SELECT r FROM CompanyUserRoleEntity r WHERE r.roleId = :roleId", CompanyUserRoleEntity.class)
                .setParameter("roleId", roleId)
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();
        return new PageImpl<>(content, pageable, total != null ? total : 0L);
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<CompanyUserRoleEntity> findAll() {
        return entityManager.createQuery("SELECT r FROM CompanyUserRoleEntity r", CompanyUserRoleEntity.class)
                .getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countActiveByCompanyAndRoleCode(UUID companyId, String roleCode,
                                                br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus status) {
        if (companyId == null || roleCode == null || roleCode.isBlank() || status == null) {
            return 0L;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(l) FROM CompanyUserRoleEntity l, CompanyUserEntity cu, RoleEntity r "
                                + "WHERE l.companyUserId = cu.id AND l.roleId = r.id "
                                + "AND cu.companyId = :companyId AND r.code = :roleCode AND cu.status = :status",
                        Long.class)
                .setParameter("companyId", companyId)
                .setParameter("roleCode", roleCode)
                .setParameter("status", status)
                .getSingleResult();
        return count == null ? 0L : count;
    }
}
