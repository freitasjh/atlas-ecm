package br.com.fusionlf.ecm.accesscontrol.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@code node_grant}. All reads are parameterized JPQL and always
 * scoped by {@code companyId} (RF-SEC-02 / RN-06) - never interpolated strings.
 */
@Repository
public class NodeGrantRepository extends AbstractRepository<NodeGrantEntity, UUID> {

    /**
     * Hard cap of a single {@code IN} list. Callers must window larger candidate sets
     * (see {@code AclChainBuilder}); the repository refuses unbounded input so no
     * query can grow without limit (RF-SEC-10).
     */
    public static final int MAX_BATCH_IDS = 100;

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<NodeGrantEntity> findByResource(UUID companyId, ResourceType resourceType, UUID resourceId) {
        TypedQuery<NodeGrantEntity> query = entityManager.createQuery(
                "SELECT g FROM NodeGrantEntity g WHERE g.companyId = :companyId "
                        + "AND g.resourceType = :resourceType AND g.resourceId = :resourceId "
                        + "ORDER BY g.createdAt ASC",
                NodeGrantEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("resourceType", resourceType);
        query.setParameter("resourceId", resourceId);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<NodeGrantEntity> findByResourceInAndCompany(UUID companyId, ResourceType resourceType,
                                                            List<UUID> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return List.of();
        }
        TypedQuery<NodeGrantEntity> query = entityManager.createQuery(
                "SELECT g FROM NodeGrantEntity g WHERE g.companyId = :companyId "
                        + "AND g.resourceType = :resourceType AND g.resourceId IN :resourceIds",
                NodeGrantEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("resourceType", resourceType);
        query.setParameter("resourceIds", resourceIds);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<NodeGrantEntity> findByIdAndCompany(UUID companyId, UUID grantId) {
        TypedQuery<NodeGrantEntity> query = entityManager.createQuery(
                "SELECT g FROM NodeGrantEntity g WHERE g.companyId = :companyId AND g.id = :grantId",
                NodeGrantEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("grantId", grantId);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int deleteByIdAndCompany(UUID companyId, UUID grantId) {
        return entityManager.createQuery(
                        "DELETE FROM NodeGrantEntity g WHERE g.companyId = :companyId AND g.id = :grantId")
                .setParameter("companyId", companyId)
                .setParameter("grantId", grantId)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countByResourceAndLevel(UUID companyId, ResourceType resourceType, UUID resourceId, int level) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(g) FROM NodeGrantEntity g WHERE g.companyId = :companyId "
                        + "AND g.resourceType = :resourceType AND g.resourceId = :resourceId AND g.level = :level",
                Long.class);
        query.setParameter("companyId", companyId);
        query.setParameter("resourceType", resourceType);
        query.setParameter("resourceId", resourceId);
        query.setParameter("level", level);
        Long count = query.getSingleResult();
        return count == null ? 0L : count;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsInOtherCompany(UUID companyId, ResourceType resourceType, UUID resourceId) {
        Long count = entityManager.createQuery(
                "SELECT COUNT(g) FROM NodeGrantEntity g WHERE g.resourceType = :resourceType "
                        + "AND g.resourceId = :resourceId AND g.companyId <> :companyId",
                Long.class)
                .setParameter("resourceType", resourceType)
                .setParameter("resourceId", resourceId)
                .setParameter("companyId", companyId)
                .getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int deleteByResource(UUID companyId, ResourceType resourceType, UUID resourceId) {
        return entityManager.createQuery(
                "DELETE FROM NodeGrantEntity g WHERE g.companyId = :companyId "
                        + "AND g.resourceType = :resourceType AND g.resourceId = :resourceId")
                .setParameter("companyId", companyId)
                .setParameter("resourceType", resourceType)
                .setParameter("resourceId", resourceId)
                .executeUpdate();
    }

    /**
     * BE-04b / ADR-024. Deletes the node's grants <b>except</b> the system-owned root baseline
     * ({@code grant_origin = ROOT_BASELINE}), so a replace of the root preserves it instead of
     * dropping it and re-inserting the client set. Used only when the node actually carries a system
     * grant; every other replace keeps the plain {@link #deleteByResource} path.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public int deleteByResourceExcludingSystemOrigin(UUID companyId, ResourceType resourceType, UUID resourceId) {
        return entityManager.createQuery(
                        "DELETE FROM NodeGrantEntity g WHERE g.companyId = :companyId "
                                + "AND g.resourceType = :resourceType AND g.resourceId = :resourceId "
                                + "AND (g.grantOrigin IS NULL OR g.grantOrigin <> :systemOrigin)")
                .setParameter("companyId", companyId)
                .setParameter("resourceType", resourceType)
                .setParameter("resourceId", resourceId)
                .setParameter("systemOrigin", GrantOrigin.ROOT_BASELINE)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int deleteByGroupSubject(UUID companyId, UUID groupId) {
        return entityManager.createQuery(
                "DELETE FROM NodeGrantEntity g WHERE g.companyId = :companyId "
                        + "AND g.subjectGroupId = :groupId")
                .setParameter("companyId", companyId)
                .setParameter("groupId", groupId)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int deleteByResourcesBulk(UUID companyId, ResourceType resourceType, Collection<UUID> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return 0;
        }
        return entityManager.createQuery(
                "DELETE FROM NodeGrantEntity g WHERE g.companyId = :companyId "
                        + "AND g.resourceType = :resourceType AND g.resourceId IN :resourceIds")
                .setParameter("companyId", companyId)
                .setParameter("resourceType", resourceType)
                .setParameter("resourceIds", List.copyOf(resourceIds))
                .executeUpdate();
    }

    /**
     * Batch read scoped by company. {@code resourceIds} is always windowed by the caller and
     * capped at {@link #MAX_BATCH_IDS}; an oversized list is rejected instead of being queried.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<NodeGrantEntity> findByResourceIdsInAndCompany(UUID companyId, List<UUID> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return List.of();
        }
        if (companyId == null) {
            throw new IllegalArgumentException("NodeGrantRepository companyId is required");
        }
        List<UUID> ids = List.copyOf(resourceIds);
        if (ids.size() > MAX_BATCH_IDS) {
            throw new IllegalArgumentException(
                    "NodeGrantRepository batch limited to " + MAX_BATCH_IDS + " ids, got " + ids.size());
        }
        TypedQuery<NodeGrantEntity> query = entityManager.createQuery(
                "SELECT g FROM NodeGrantEntity g WHERE g.companyId = :companyId "
                        + "AND g.resourceId IN :resourceIds",
                NodeGrantEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("resourceIds", ids);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void acquireWriteLock(UUID companyId, ResourceType resourceType, UUID resourceId) {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:key))")
                .setParameter("key", companyId + ":" + resourceType + ":" + resourceId)
                .getSingleResult();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    @SuppressWarnings("unchecked")
    public List<UUID> findOrphanResourceIds(UUID companyId, ResourceType resourceType, int limit) {
        if (companyId == null || resourceType == null) {
            return List.of();
        }
        String target = resourceType == ResourceType.FOLDER ? "folders" : "documents";
        List<Object> rows = entityManager.createNativeQuery(
                "SELECT g.resource_id FROM node_grant g WHERE g.company_id = :companyId "
                        + "AND g.resource_type = :resourceType AND NOT EXISTS "
                        + "(SELECT 1 FROM " + target + " t WHERE t.id = g.resource_id) "
                        + "GROUP BY g.resource_id LIMIT " + Math.max(limit, 1))
                .setParameter("companyId", companyId)
                .setParameter("resourceType", resourceType.name())
                .getResultList();
        List<UUID> ids = new java.util.ArrayList<>(rows.size());
        for (Object row : rows) {
            ids.add((UUID) row);
        }
        return ids;
    }
}
