package br.com.fusionlf.ecm.metadata.impl.repository;

import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeSchemaHistoryEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Repository
public class DocumentTypeSchemaHistoryRepository {

    private final jakarta.persistence.EntityManager entityManager;

    public DocumentTypeSchemaHistoryRepository(jakarta.persistence.EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<DocumentTypeSchemaHistoryEntity> findByTypeAndVersion(UUID typeId, int version) {
        TypedQuery<DocumentTypeSchemaHistoryEntity> q = entityManager.createQuery(
                "SELECT h FROM DocumentTypeSchemaHistoryEntity h "
                        + "WHERE h.documentTypeId = :typeId AND h.schemaVersion = :version",
                DocumentTypeSchemaHistoryEntity.class);
        q.setParameter("typeId", typeId);
        q.setParameter("version", version);
        q.setMaxResults(1);
        return q.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void save(DocumentTypeSchemaHistoryEntity entity) {
        entityManager.persist(entity);
    }
}