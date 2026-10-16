package br.com.fusionlf.ecm.document.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class FolderRepository extends AbstractRepository<FolderEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<FolderEntity> findRootByCompany(UUID companyId) {
        TypedQuery<FolderEntity> query = entityManager.createQuery(
                "SELECT f FROM FolderEntity f WHERE f.companyId = :companyId AND f.code = :code",
                FolderEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("code", FolderCode.ROOT);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    /**
     * ADR-022 rev.3: the single personal folder of a membership, or empty. The partial unique index
     * {@code uq_folders_personal_owner} guarantees at most one row, so this is a scalar lookup and
     * the idempotency check of the provisioner.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<FolderEntity> findPersonalByCompanyAndOwner(UUID companyId, UUID ownerCompanyUserId) {
        TypedQuery<FolderEntity> query = entityManager.createQuery(
                "SELECT f FROM FolderEntity f WHERE f.companyId = :companyId AND f.ownerCompanyUserId = :owner",
                FolderEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("owner", ownerCompanyUserId);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<FolderEntity> findByIdAndCompany(UUID id, UUID companyId) {
        TypedQuery<FolderEntity> query = entityManager.createQuery(
                "SELECT f FROM FolderEntity f WHERE f.id = :id AND f.companyId = :companyId",
                FolderEntity.class);
        query.setParameter("id", id);
        query.setParameter("companyId", companyId);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public FolderEntity lockForUpdate(UUID id) {
        return entityManager.find(FolderEntity.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByCompanyAndParentAndName(UUID companyId, UUID parentId, String name) {
        Long total;
        if (parentId == null) {
            TypedQuery<Long> query = entityManager.createQuery(
                    "SELECT COUNT(f) FROM FolderEntity f WHERE f.companyId = :companyId AND f.parentId IS NULL AND f.name = :name",
                    Long.class);
            query.setParameter("companyId", companyId);
            query.setParameter("name", name);
            total = query.getSingleResult();
        } else {
            TypedQuery<Long> query = entityManager.createQuery(
                    "SELECT COUNT(f) FROM FolderEntity f WHERE f.companyId = :companyId AND f.parentId = :parentId AND f.name = :name",
                    Long.class);
            query.setParameter("companyId", companyId);
            query.setParameter("parentId", parentId);
            query.setParameter("name", name);
            total = query.getSingleResult();
        }
        return total != null && total > 0;
    }

    /**
     * BE-20 / SEC-07: number of <b>collaborative</b> folders directly under {@code parentId} in the
     * tenant. Used by the root-folder quota; never a projection (no ACL filter, the parent is already
     * authorized).
     *
     * <p>ADR-022 rev.3 / A2: the personal area ("Meus Documentos") is a system-provisioned first-level
     * folder ({@code owner_company_user_id IS NOT NULL}), not member-authored collaborative content, so
     * it is excluded from the tenant-wide cap. This keeps the tenant cap coherent with the per-member
     * cap, which already counts by {@code created_by} and therefore never counts a provisioned folder
     * (its {@code created_by} is null). Counting them here would make each member's private area eat a
     * slot of the shared budget.</p>
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countByCompanyAndParent(UUID companyId, UUID parentId) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(f) FROM FolderEntity f WHERE f.companyId = :companyId AND f.parentId = :parentId "
                        + "AND f.ownerCompanyUserId IS NULL",
                Long.class);
        query.setParameter("companyId", companyId);
        query.setParameter("parentId", parentId);
        Long count = query.getSingleResult();
        return count == null ? 0L : count;
    }

    /** BE-20 / SEC-07: number of folders directly under {@code parentId} created by one member. */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countByCompanyAndParentAndCreatedBy(UUID companyId, UUID parentId, UUID createdBy) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(f) FROM FolderEntity f WHERE f.companyId = :companyId AND f.parentId = :parentId "
                        + "AND f.createdBy = :createdBy",
                Long.class);
        query.setParameter("companyId", companyId);
        query.setParameter("parentId", parentId);
        query.setParameter("createdBy", createdBy);
        Long count = query.getSingleResult();
        return count == null ? 0L : count;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByCompanyAndParentAndNameExcluding(UUID companyId, UUID parentId, String name, UUID excludeId) {
        Long total;
        if (parentId == null) {
            TypedQuery<Long> query = entityManager.createQuery(
                    "SELECT COUNT(f) FROM FolderEntity f WHERE f.companyId = :companyId AND f.parentId IS NULL AND f.name = :name AND f.id <> :excludeId",
                    Long.class);
            query.setParameter("companyId", companyId);
            query.setParameter("name", name);
            query.setParameter("excludeId", excludeId);
            total = query.getSingleResult();
        } else {
            TypedQuery<Long> query = entityManager.createQuery(
                    "SELECT COUNT(f) FROM FolderEntity f WHERE f.companyId = :companyId AND f.parentId = :parentId AND f.name = :name AND f.id <> :excludeId",
                    Long.class);
            query.setParameter("companyId", companyId);
            query.setParameter("parentId", parentId);
            query.setParameter("name", name);
            query.setParameter("excludeId", excludeId);
            total = query.getSingleResult();
        }
        return total != null && total > 0;
    }

    /**
     * B7.1 candidate window of the tenant listing. Candidates are selected by company and business
     * filter only - never by permission - and carry a total order ({@code depth}, {@code name},
     * {@code id}) so consecutive windows of the same snapshot can neither duplicate nor omit a
     * row. The {@code id} tie-breaker is what makes the order stable when depth and name tie.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<FolderEntity> findCompanyWindow(UUID companyId, String q, int offset, int limit) {
        StringBuilder jpql = new StringBuilder(
                "SELECT f FROM FolderEntity f WHERE f.companyId = :companyId");
        if (hasText(q)) {
            jpql.append(" AND LOWER(f.name) LIKE :q");
        }
        jpql.append(" ORDER BY f.depth ASC, f.name ASC, f.id ASC");
        TypedQuery<FolderEntity> query = entityManager.createQuery(jpql.toString(), FolderEntity.class);
        query.setParameter("companyId", companyId);
        if (hasText(q)) {
            query.setParameter("q", likePattern(q));
        }
        return query.setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    /**
     * Existence probe for the candidate budget. It answers "is there at least one more candidate
     * after {@code offset}" so the caller can distinguish exactly-at-budget from over-budget
     * without scanning a further window.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean hasCompanyCandidateBeyond(UUID companyId, String q, int offset) {
        return !findCompanyWindow(companyId, q, offset, 1).isEmpty();
    }

    /** B7.1 candidate window of the children listing, ordered with the same tie-breaker. */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<FolderEntity> findChildrenWindow(UUID companyId, UUID parentId, int offset, int limit) {
        TypedQuery<FolderEntity> query = entityManager.createQuery(
                "SELECT f FROM FolderEntity f WHERE f.companyId = :companyId AND f.parentId = :parentId"
                        + " ORDER BY f.name ASC, f.id ASC",
                FolderEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("parentId", parentId);
        return query.setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    /** B7.1 existence probe for the children candidate budget. */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean hasChildCandidateBeyond(UUID companyId, UUID parentId, int offset) {
        return !findChildrenWindow(companyId, parentId, offset, 1).isEmpty();
    }

    /**
     * B7.1 candidate window of the tree listing: company, path prefix and absolute depth only.
     * {@code maxDepth} is a business filter (the requested tree depth), never a permission cut.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<FolderEntity> findSubtreeWindow(UUID companyId, String pathPrefix, int maxDepth,
                                                int offset, int limit) {
        TypedQuery<FolderEntity> query = entityManager.createQuery(
                "SELECT f FROM FolderEntity f WHERE f.companyId = :companyId AND f.path LIKE :prefix"
                        + " AND f.depth <= :maxDepth ORDER BY f.path ASC, f.id ASC",
                FolderEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("prefix", pathPrefix + "%");
        query.setParameter("maxDepth", maxDepth);
        return query.setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    /** B7.1 existence probe for the tree candidate budget. */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean hasSubtreeCandidateBeyond(UUID companyId, String pathPrefix, int maxDepth, int offset) {
        return !findSubtreeWindow(companyId, pathPrefix, maxDepth, offset, 1).isEmpty();
    }

    /**
     * Full subtree read used by cascade operations (delete/move), which need every row and are not
     * an ACL projection. Never reuse it to answer a listing.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<FolderEntity> findSubtree(UUID companyId, String pathPrefix, int limit) {
        TypedQuery<FolderEntity> query = entityManager.createQuery(
                "SELECT f FROM FolderEntity f WHERE f.companyId = :companyId AND f.path LIKE :prefix ORDER BY f.path ASC",
                FolderEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("prefix", pathPrefix + "%");
        query.setMaxResults(limit);
        return query.getResultList();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String likePattern(String value) {
        return "%" + value.trim().toLowerCase() + "%";
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int updateSubtreePaths(UUID companyId, String oldPrefix, String newPrefix, int depthDelta) {
        return entityManager.createQuery(
                "UPDATE FolderEntity f SET f.path = CONCAT(:newPrefix, SUBSTRING(f.path, :oldLen)), f.depth = f.depth + :delta"
                        + " WHERE f.companyId = :companyId AND f.path LIKE :oldLike")
                .setParameter("newPrefix", newPrefix)
                .setParameter("oldLen", oldPrefix.length() + 1)
                .setParameter("delta", depthDelta)
                .setParameter("companyId", companyId)
                .setParameter("oldLike", oldPrefix + "%")
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<FolderEntity> findByIds(UUID companyId, Collection<UUID> ids) {
        if (companyId == null || ids == null || ids.isEmpty()) {
            return List.of();
        }
        TypedQuery<FolderEntity> query = entityManager.createQuery(
                "SELECT f FROM FolderEntity f WHERE f.companyId = :companyId AND f.id IN :ids",
                FolderEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("ids", List.copyOf(ids));
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int resetInheritInFolders(UUID companyId, Collection<UUID> ids) {
        if (companyId == null || ids == null || ids.isEmpty()) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE FolderEntity f SET f.inheritPermissions = true "
                        + "WHERE f.companyId = :companyId AND f.id IN :ids")
                .setParameter("companyId", companyId)
                .setParameter("ids", List.copyOf(ids))
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public List<FolderEntity> lockOrderedForUpdate(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<UUID> ordered = new ArrayList<>(ids);
        Collections.sort(ordered);
        List<FolderEntity> locked = new ArrayList<>(ordered.size());
        for (UUID id : ordered) {
            FolderEntity entity = entityManager.find(FolderEntity.class, id, LockModeType.PESSIMISTIC_WRITE);
            if (entity != null) {
                locked.add(entity);
            }
        }
        return locked;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    @SuppressWarnings("unchecked")
    public List<UUID> findSubtreeIdsRecursive(UUID companyId, UUID rootId) {
        List<Object> rows = entityManager.createNativeQuery(
                "WITH RECURSIVE folder_subtree(id) AS ("
                        + " SELECT f.id FROM folders f WHERE f.company_id = :companyId AND f.id = :rootId"
                        + " UNION ALL"
                        + " SELECT f.id FROM folders f JOIN folder_subtree fs ON f.parent_id = fs.id"
                        + " WHERE f.company_id = :companyId"
                        + ") SELECT id FROM folder_subtree")
                .setParameter("companyId", companyId)
                .setParameter("rootId", rootId)
                .getResultList();
        List<UUID> ids = new ArrayList<>(rows.size());
        for (Object row : rows) {
            ids.add((UUID) row);
        }
        return ids;
    }
}
