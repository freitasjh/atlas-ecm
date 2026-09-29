package br.com.fusionlf.ecm.document.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.document.impl.entity.ContentEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Repository
public class ContentRepository extends AbstractRepository<ContentEntity, ContentEntity.ContentId> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<ContentEntity> findByCompanyAndHash(UUID companyId, String hash) {
        TypedQuery<ContentEntity> query = entityManager.createQuery(
                "SELECT c FROM ContentEntity c WHERE c.companyId = :companyId AND c.contentHash = :hash",
                ContentEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("hash", hash);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void incrementRefCount(UUID companyId, String hash) {
        entityManager.createQuery(
                "UPDATE ContentEntity c SET c.refCount = c.refCount + 1 WHERE c.companyId = :companyId AND c.contentHash = :hash")
                .setParameter("companyId", companyId)
                .setParameter("hash", hash)
                .executeUpdate();
    }

    /**
     * Atomic dedup insert: INSERT ref_count=1 directly, ON CONFLICT DO NOTHING
     * then a single atomic +1. Never persists a transient ref_count=0 row, so no
     * window exists where a concurrent transaction or crash leaves a zero-count
     * orphan. Returns true when the bytes already existed (deduped).
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public boolean storeReference(UUID companyId, String hash, long sizeBytes, String mimeType,
                                  String storageKey) {
        int inserted = entityManager.createNativeQuery(
                "INSERT INTO contents (company_id, content_hash, size_bytes, mime_type, storage_key, ref_count, created_at)"
                        + " VALUES (:companyId, :hash, :size, :mime, :key, 1, NOW())"
                        + " ON CONFLICT (company_id, content_hash) DO NOTHING")
                .setParameter("companyId", companyId)
                .setParameter("hash", hash)
                .setParameter("size", sizeBytes)
                .setParameter("mime", mimeType)
                .setParameter("key", storageKey)
                .executeUpdate();
        if (inserted == 1) {
            return false;
        }
        incrementRefCount(companyId, hash);
        return true;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void decrementRefCount(UUID companyId, String hash) {
        entityManager.createQuery(
                "UPDATE ContentEntity c SET c.refCount = c.refCount - 1 WHERE c.companyId = :companyId AND c.contentHash = :hash")
                .setParameter("companyId", companyId)
                .setParameter("hash", hash)
                .executeUpdate();
    }
}
