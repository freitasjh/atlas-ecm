package br.com.fusionlf.ecm.audit.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.audit.impl.entity.RetentionPolicyEntity;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Repository for {@code retention_policy} (SPEC §5.5). Extends the house
 * {@link AbstractRepository} for {@code save}/{@code flush}/{@code findById}/
 * {@code findAll}; policy resolution itself is SQL (the trail function and
 * the purge port mirrors), never a query on this repository.
 */
@Repository
public class RetentionPolicyRepository extends AbstractRepository<RetentionPolicyEntity, UUID> {
}
