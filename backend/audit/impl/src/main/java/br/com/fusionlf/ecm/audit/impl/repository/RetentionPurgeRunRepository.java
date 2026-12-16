package br.com.fusionlf.ecm.audit.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import br.com.fusionlf.ecm.audit.impl.entity.RetentionPurgeRunEntity;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.UUID;

/**
 * Repository for {@code retention_purge_run} (SPEC §5.5). Extends the house
 * {@link AbstractRepository} for {@code save}/{@code flush}/{@code findById}/
 * {@code findAll}; the only write path to this table is the
 * {@code RetentionRunPort} impl (RT-006), which consumes this repository.
 */
@Repository
public class RetentionPurgeRunRepository extends AbstractRepository<RetentionPurgeRunEntity, UUID> {

    /**
     * F1(d) narrow CAS claim: atomically move the run to {@code target} ONLY
     * while its status is in {@code allowed}. Returns the number of rows
     * updated (0 => a concurrent closer won; the caller throws a typed 409 and
     * writes nothing). The bulk update clears the persistence context so the
     * subsequent reload sees the claimed state instead of a stale entity.
     *
     * <p>This repository is a concrete {@link AbstractRepository} class (not a
     * Spring Data interface), so the guard is an explicit parameterized JPQL
     * bulk update — the house equivalent of a {@code @Modifying @Query}.</p>
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public int claimStatus(UUID runId, RunStatus target, Collection<RunStatus> allowed) {
        int updated = entityManager.createQuery(
                        "UPDATE RetentionPurgeRunEntity r SET r.status = :target "
                                + "WHERE r.runId = :runId AND r.status IN :allowed")
                .setParameter("target", target)
                .setParameter("runId", runId)
                .setParameter("allowed", allowed)
                .executeUpdate();
        entityManager.clear();
        return updated;
    }
}
