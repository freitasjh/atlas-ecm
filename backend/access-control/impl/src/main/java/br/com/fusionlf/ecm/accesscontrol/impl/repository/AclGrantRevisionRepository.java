package br.com.fusionlf.ecm.accesscontrol.impl.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Access to {@code acl_grant_revision}, the single authority for "did the logical grant state of
 * this tenant move".
 *
 * <p>The table has no entity on purpose: it is a counter, never part of an aggregate and never
 * loaded into the persistence context. Both statements are native and fully parameterized, and the
 * increment is an atomic {@code revision = revision + 1} evaluated by PostgreSQL, so concurrent
 * grant mutations in different sessions cannot lose an update and cannot observe a value the
 * counter never held.</p>
 */
@Repository
public class AclGrantRevisionRepository {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Atomic monotonic increment inside the caller's grant mutation transaction. On first use for
     * a tenant the row is inserted at 1; afterwards it is bumped. A rolled back transaction leaves
     * the counter exactly as it was, which is what makes the snapshot fail-closed contract honest.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public long advance(UUID companyId) {
        entityManager.createNativeQuery("INSERT INTO acl_grant_revision (company_id, revision, updated_at) "
                        + "VALUES (:companyId, 1, :now) "
                        + "ON CONFLICT (company_id) DO UPDATE "
                        + "SET revision = acl_grant_revision.revision + 1, updated_at = :now")
                .setParameter("companyId", companyId)
                .setParameter("now", OffsetDateTime.now())
                .executeUpdate();
        return current(companyId);
    }

    /**
     * Read-only view of the counter. A tenant with no row has never had a grant mutation, so its
     * logical revision is 0 — the read path never writes.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long current(UUID companyId) {
        List<?> rows = entityManager.createNativeQuery("SELECT revision FROM acl_grant_revision "
                        + "WHERE company_id = :companyId")
                .setParameter("companyId", companyId)
                .getResultList();
        return rows.isEmpty() ? 0L : ((Number) rows.get(0)).longValue();
    }
}
