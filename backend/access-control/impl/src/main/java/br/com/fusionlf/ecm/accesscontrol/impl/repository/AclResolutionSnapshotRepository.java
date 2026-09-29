package br.com.fusionlf.ecm.accesscontrol.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclResolutionSnapshotEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Access to the persisted resolution snapshot. Every query is tenant-scoped on {@code company_id}
 * and parameterized; no identifier ever reaches SQL through string concatenation.
 */
@Repository
public class AclResolutionSnapshotRepository extends AbstractRepository<AclResolutionSnapshotEntity, UUID> {

    /**
     * The single logical row of a (tenant, filter, revision, page boundary). The {@code null}
     * boundary is the open page, matched with {@code IS NULL} so JPQL stays portable.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<AclResolutionSnapshotEntity> findSnapshot(UUID companyId, String filterHash,
                                                             long grantRevision, String lastSortKey) {
        StringBuilder jpql = new StringBuilder("SELECT s FROM AclResolutionSnapshotEntity s "
                + "WHERE s.companyId = :companyId AND s.filterHash = :filterHash "
                + "AND s.grantRevision = :grantRevision");
        if (lastSortKey == null) {
            jpql.append(" AND s.lastSortKey IS NULL");
        } else {
            jpql.append(" AND s.lastSortKey = :lastSortKey");
        }
        TypedQuery<AclResolutionSnapshotEntity> query = entityManager.createQuery(jpql.toString(),
                AclResolutionSnapshotEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("filterHash", filterHash);
        query.setParameter("grantRevision", grantRevision);
        if (lastSortKey != null) {
            query.setParameter("lastSortKey", lastSortKey);
        }
        return query.getResultList().stream().findFirst();
    }

    /** Extends the lifetime of one snapshot without touching its revision or page boundary. */
    @Transactional(propagation = Propagation.REQUIRED)
    public int refreshLifetime(UUID snapshotId, OffsetDateTime refreshedAt, OffsetDateTime expiresAt) {
        return entityManager.createQuery("UPDATE AclResolutionSnapshotEntity s SET s.refreshedAt = :refreshedAt, "
                        + "s.expiresAt = :expiresAt WHERE s.snapshotId = :snapshotId")
                .setParameter("refreshedAt", refreshedAt)
                .setParameter("expiresAt", expiresAt)
                .setParameter("snapshotId", snapshotId)
                .executeUpdate();
    }

    /** Purge of everything past its TTL. Idempotent: a replayed purge simply matches zero rows. */
    @Transactional(propagation = Propagation.REQUIRED)
    public int deleteExpired(OffsetDateTime now) {
        return entityManager.createQuery("DELETE FROM AclResolutionSnapshotEntity s WHERE s.expiresAt <= :now")
                .setParameter("now", now)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<AclResolutionSnapshotEntity> findAllByCompany(UUID companyId) {
        TypedQuery<AclResolutionSnapshotEntity> query = entityManager.createQuery(
                "SELECT s FROM AclResolutionSnapshotEntity s WHERE s.companyId = :companyId",
                AclResolutionSnapshotEntity.class);
        query.setParameter("companyId", companyId);
        return query.getResultList();
    }
}
