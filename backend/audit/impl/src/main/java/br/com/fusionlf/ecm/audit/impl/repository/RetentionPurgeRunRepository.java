package br.com.fusionlf.ecm.audit.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.audit.impl.entity.RetentionPurgeRunEntity;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Repository for {@code retention_purge_run} (SPEC §5.5). Extends the house
 * {@link AbstractRepository} for {@code save}/{@code flush}/{@code findById}/
 * {@code findAll}; the only write path to this table is the
 * {@code RetentionRunPort} impl (RT-006), which consumes this repository.
 */
@Repository
public class RetentionPurgeRunRepository extends AbstractRepository<RetentionPurgeRunEntity, UUID> {
}
