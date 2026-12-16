package br.com.fusionlf.ecm.document.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.document.impl.entity.DocumentLockEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Atomic primitives only. Acquisition, renewal, takeover and removal carry their compare-and-set
 * predicate in SQL; the service decides what a zero-row result means.
 */
@Repository
public class DocumentLockRepository extends AbstractRepository<DocumentLockEntity, UUID> {

    private static final String INSERT_IF_ABSENT = """
            INSERT INTO document_lock (document_id, company_id, holder_company_user_id, lock_token,
                                       base_version_id, comment, acquired_at, expires_at, reason)
            VALUES (:documentId, :companyId, :holderCompanyUserId, :lockToken,
                    :baseVersionId, :comment, :acquiredAt, :expiresAt, :reason)
            ON CONFLICT (document_id) DO NOTHING
            """;

    private static final String RENEW = """
            UPDATE document_lock SET expires_at = :expiresAt
            WHERE document_id = :documentId AND lock_token = :lockToken
              AND holder_company_user_id = :holderCompanyUserId
            """;

    private static final String TAKE_OVER = """
            UPDATE document_lock
            SET holder_company_user_id = :holderCompanyUserId, lock_token = :lockToken,
                base_version_id = :baseVersionId, comment = :comment,
                acquired_at = :acquiredAt, expires_at = :expiresAt, reason = NULL
            WHERE document_id = :documentId AND lock_token = :previousToken AND expires_at <= :now
            """;

    private static final String DELETE_BY_TOKEN = """
            DELETE FROM document_lock
            WHERE document_id = :documentId AND lock_token = :lockToken
            """;

    public DocumentLockRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int insertIfAbsent(DocumentLockEntity lock) {
        return entityManager.createNativeQuery(INSERT_IF_ABSENT)
                .setParameter("documentId", lock.getDocumentId())
                .setParameter("companyId", lock.getCompanyId())
                .setParameter("holderCompanyUserId", lock.getHolderCompanyUserId())
                .setParameter("lockToken", lock.getLockToken())
                .setParameter("baseVersionId", lock.getBaseVersionId())
                .setParameter("comment", lock.getComment())
                .setParameter("acquiredAt", Timestamp.from(lock.getAcquiredAt()))
                .setParameter("expiresAt", Timestamp.from(lock.getExpiresAt()))
                .setParameter("reason", lock.getReason())
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<DocumentLockEntity> findByDocumentAndCompany(UUID documentId, UUID companyId) {
        TypedQuery<DocumentLockEntity> query = entityManager.createQuery(
                "SELECT l FROM DocumentLockEntity l WHERE l.documentId = :documentId "
                        + "AND l.companyId = :companyId", DocumentLockEntity.class);
        query.setParameter("documentId", documentId);
        query.setParameter("companyId", companyId);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<UUID> findActiveHolder(UUID documentId, UUID companyId, Instant now) {
        TypedQuery<UUID> query = entityManager.createQuery(
                "SELECT l.holderCompanyUserId FROM DocumentLockEntity l WHERE l.documentId = :documentId "
                        + "AND l.companyId = :companyId AND l.expiresAt > :now", UUID.class);
        query.setParameter("documentId", documentId);
        query.setParameter("companyId", companyId);
        query.setParameter("now", now);
        query.setMaxResults(1);
        List<UUID> holders = query.getResultList();
        return holders.stream().findFirst();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public boolean renew(UUID documentId, UUID lockToken, UUID holderCompanyUserId, Instant expiresAt) {
        return entityManager.createNativeQuery(RENEW)
                .setParameter("documentId", documentId)
                .setParameter("lockToken", lockToken)
                .setParameter("holderCompanyUserId", holderCompanyUserId)
                .setParameter("expiresAt", Timestamp.from(expiresAt))
                .executeUpdate() > 0;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public boolean takeOver(UUID documentId, UUID previousToken, UUID holderCompanyUserId,
                            UUID newToken, UUID baseVersionId, String comment,
                            Instant acquiredAt, Instant expiresAt, Instant now) {
        return entityManager.createNativeQuery(TAKE_OVER)
                .setParameter("documentId", documentId)
                .setParameter("previousToken", previousToken)
                .setParameter("holderCompanyUserId", holderCompanyUserId)
                .setParameter("lockToken", newToken)
                .setParameter("baseVersionId", baseVersionId)
                .setParameter("comment", comment)
                .setParameter("acquiredAt", Timestamp.from(acquiredAt))
                .setParameter("expiresAt", Timestamp.from(expiresAt))
                .setParameter("now", Timestamp.from(now))
                .executeUpdate() > 0;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public boolean deleteByDocumentAndToken(UUID documentId, UUID lockToken) {
        return entityManager.createNativeQuery(DELETE_BY_TOKEN)
                .setParameter("documentId", documentId)
                .setParameter("lockToken", lockToken)
                .executeUpdate() > 0;
    }

    /**
     * C-11/RT-005 (§5.5 step 6): purge deletes the batch's locks BEFORE its
     * versions — {@code base_version_id} is RESTRICT (V20261216001:8), so this
     * order is what unblocks the version delete.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public int deleteByDocumentsForPurge(List<UUID> documentIds) {
        if (documentIds == null || documentIds.isEmpty()) {
            return 0;
        }
        return entityManager.createNativeQuery("DELETE FROM document_lock WHERE document_id IN :ids")
                .setParameter("ids", documentIds)
                .executeUpdate();
    }
}
