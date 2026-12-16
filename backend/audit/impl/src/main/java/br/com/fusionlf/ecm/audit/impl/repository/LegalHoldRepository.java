package br.com.fusionlf.ecm.audit.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.audit.impl.entity.LegalHoldEntity;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Repository for {@code legal_hold} (SPEC §5.5). Extends the house
 * {@link AbstractRepository} for {@code save}/{@code flush}/{@code findById}/
 * {@code findAll}; the active-hold predicates live in SQL (the trail function
 * and the purge port mirrors), never duplicated here.
 */
@Repository
public class LegalHoldRepository extends AbstractRepository<LegalHoldEntity, UUID> {
}
