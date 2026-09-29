package br.com.fusionlf.ecm.accesscontrol.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrantSeedManifestState;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantSeedManifestEntity;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Repository
public class NodeGrantSeedManifestRepository
        extends AbstractRepository<NodeGrantSeedManifestEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<NodeGrantSeedManifestEntity> findByGrantIdAndCompany(UUID companyId, UUID grantId) {
        TypedQuery<NodeGrantSeedManifestEntity> query = entityManager.createQuery(
                "SELECT m FROM NodeGrantSeedManifestEntity m "
                        + "WHERE m.companyId = :companyId AND m.grantId = :grantId",
                NodeGrantSeedManifestEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("grantId", grantId);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<NodeGrantSeedManifestEntity> findAllByCompanyAndState(
            UUID companyId, NodeGrantSeedManifestState state) {
        TypedQuery<NodeGrantSeedManifestEntity> query = entityManager.createQuery(
                "SELECT m FROM NodeGrantSeedManifestEntity m "
                        + "WHERE m.companyId = :companyId AND m.state = :state ORDER BY m.createdAt ASC",
                NodeGrantSeedManifestEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("state", state);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<NodeGrantSeedManifestEntity> findAllByCompanyAndResource(
            UUID companyId, ResourceType resourceType, UUID resourceId) {
        TypedQuery<NodeGrantSeedManifestEntity> query = entityManager.createQuery(
                "SELECT m FROM NodeGrantSeedManifestEntity m "
                        + "WHERE m.companyId = :companyId AND m.resourceType = :resourceType "
                        + "AND m.resourceId = :resourceId ORDER BY m.createdAt ASC",
                NodeGrantSeedManifestEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("resourceType", resourceType);
        query.setParameter("resourceId", resourceId);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int insertIfAbsent(NodeGrantSeedManifestEntity manifest) {
        Objects.requireNonNull(manifest, "manifest is required");
        return entityManager.createNativeQuery(
                        "INSERT INTO node_grant_seed_manifest "
                                + "(grant_id, company_id, resource_type, resource_id, subject_everyone, "
                                + "level, source_migration, state, created_at, captured_at, restored_at) "
                                + "VALUES (:grantId, :companyId, :resourceType, :resourceId, "
                                + ":subjectEveryone, :level, :sourceMigration, :state, :createdAt, "
                                + ":capturedAt, :restoredAt) ON CONFLICT (grant_id) DO NOTHING")
                .setParameter("grantId", manifest.getGrantId())
                .setParameter("companyId", manifest.getCompanyId())
                .setParameter("resourceType", manifest.getResourceType().name())
                .setParameter("resourceId", manifest.getResourceId())
                .setParameter("subjectEveryone", manifest.isSubjectEveryone())
                .setParameter("level", manifest.getLevel())
                .setParameter("sourceMigration", manifest.getSourceMigration())
                .setParameter("state", manifest.getState().name())
                .setParameter("createdAt", manifest.getCreatedAt())
                .setParameter("capturedAt", manifest.getCapturedAt())
                .setParameter("restoredAt", manifest.getRestoredAt())
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int transitionState(UUID companyId,
                               UUID grantId,
                               NodeGrantSeedManifestState expectedState,
                               NodeGrantSeedManifestState targetState,
                               LocalDateTime restoredAt) {
        if (expectedState == targetState) {
            return 0;
        }
        if (!expectedState.canTransitionTo(targetState)) {
            throw new DomainException("Invalid seed manifest transition: "
                    + expectedState + " -> " + targetState);
        }
        if (targetState == NodeGrantSeedManifestState.RESTORED && restoredAt == null) {
            throw new DomainException("Restored timestamp is required");
        }
        return entityManager.createQuery(
                        "UPDATE NodeGrantSeedManifestEntity m SET m.state = :targetState, "
                                + "m.restoredAt = CASE WHEN :targetState = :restoredState "
                                + "THEN :restoredAt ELSE m.restoredAt END "
                                + "WHERE m.companyId = :companyId AND m.grantId = :grantId "
                                + "AND m.state = :expectedState")
                .setParameter("targetState", targetState)
                .setParameter("restoredState", NodeGrantSeedManifestState.RESTORED)
                .setParameter("restoredAt", restoredAt)
                .setParameter("companyId", companyId)
                .setParameter("grantId", grantId)
                .setParameter("expectedState", expectedState)
                .executeUpdate();
    }
}
