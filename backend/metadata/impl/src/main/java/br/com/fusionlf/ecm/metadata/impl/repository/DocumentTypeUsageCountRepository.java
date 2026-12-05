package br.com.fusionlf.ecm.metadata.impl.repository;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Leitura derivada de {@code documents} na fronteira de infraestrutura de metadata/impl.
 * O predicado de tenant e o soft-delete vivem no SQL: contar sem eles devolveria
 * documentos de outro tenant e faria um {@code 409 TYPE_IN_USE} mentiroso.
 */
@Repository
public class DocumentTypeUsageCountRepository {

    private static final String COUNT_ACTIVE = "SELECT COUNT(*) FROM documents "
            + "WHERE document_type_id = :typeId AND company_id = :companyId AND deleted_at IS NULL";
    private static final String COUNT_ALL = "SELECT COUNT(*) FROM documents "
            + "WHERE document_type_id = :typeId AND company_id = :companyId";

    private final EntityManager entityManager;

    public DocumentTypeUsageCountRepository(EntityManager entityManager) {
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager must not be null");
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countActiveDocuments(UUID typeId, UUID companyId) {
        return count(COUNT_ACTIVE, typeId, companyId);
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countAllDocuments(UUID typeId, UUID companyId) {
        return count(COUNT_ALL, typeId, companyId);
    }

    private long count(String sql, UUID typeId, UUID companyId) {
        Object count = entityManager.createNativeQuery(sql)
                .setParameter("typeId", typeId)
                .setParameter("companyId", companyId)
                .getSingleResult();
        return count instanceof Number number ? number.longValue() : 0L;
    }
}
