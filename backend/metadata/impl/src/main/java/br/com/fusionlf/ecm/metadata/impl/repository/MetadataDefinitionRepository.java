package br.com.fusionlf.ecm.metadata.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
public class MetadataDefinitionRepository extends AbstractRepository<MetadataDefinitionEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<MetadataDefinitionEntity> findByType(UUID typeId) {
        TypedQuery<MetadataDefinitionEntity> query = entityManager.createQuery(
                "SELECT d FROM MetadataDefinitionEntity d WHERE d.documentTypeId = :typeId "
                        + "ORDER BY d.ordinal ASC, d.key ASC",
                MetadataDefinitionEntity.class);
        query.setParameter("typeId", typeId);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<MetadataDefinitionEntity> findByTypeAndKey(UUID typeId, String key) {
        TypedQuery<MetadataDefinitionEntity> query = entityManager.createQuery(
                "SELECT d FROM MetadataDefinitionEntity d WHERE d.documentTypeId = :typeId AND d.key = :key",
                MetadataDefinitionEntity.class);
        query.setParameter("typeId", typeId);
        query.setParameter("key", key);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByTypeAndKey(UUID typeId, String key) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(d) FROM MetadataDefinitionEntity d WHERE d.documentTypeId = :typeId AND d.key = :key",
                Long.class);
        query.setParameter("typeId", typeId);
        query.setParameter("key", key);
        Long count = query.getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countByType(UUID typeId) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(d) FROM MetadataDefinitionEntity d WHERE d.documentTypeId = :typeId",
                Long.class);
        query.setParameter("typeId", typeId);
        Long count = query.getSingleResult();
        return count == null ? 0 : count;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Map<UUID, Long> countByTypeIds(List<UUID> typeIds) {
        if (typeIds == null || typeIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = entityManager.createQuery(
                "SELECT d.documentTypeId, COUNT(d) FROM MetadataDefinitionEntity d "
                        + "WHERE d.documentTypeId IN :ids GROUP BY d.documentTypeId",
                Object[].class)
                .setParameter("ids", typeIds)
                .getResultList();
        return rows.stream().collect(Collectors.toMap(
                row -> (UUID) row[0],
                row -> (Long) row[1]));
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByLookupTypeId(UUID typeId) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(d) FROM MetadataDefinitionEntity d WHERE d.lookupTypeId = :typeId",
                Long.class);
        query.setParameter("typeId", typeId);
        Long count = query.getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteByType(UUID typeId) {
        entityManager.createQuery("DELETE FROM MetadataDefinitionEntity d WHERE d.documentTypeId = :typeId")
                .setParameter("typeId", typeId)
                .executeUpdate();
    }
}
