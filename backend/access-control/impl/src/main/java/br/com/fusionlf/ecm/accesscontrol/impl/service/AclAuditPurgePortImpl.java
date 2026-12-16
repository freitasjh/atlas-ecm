package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditPurgePort;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditPurgeResult;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclAuditPurgeRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * {@link AclAuditPurgePort} adapter (RT-006, C-11/ADR-001, SPEC section 5.5):
 * one batch = one short {@code REQUIRES_NEW} transaction on this port bean —
 * never the caller's ambient transaction — so a failed run step rolls back
 * only its own batch and committed batches stay committed (restart converges
 * by recomputing the keyset from the oldest row). Child-first ordering and
 * the eligibility predicate live in {@link AclAuditPurgeRepository} (native
 * SQL mirrors of the guarded trail function); this bean only owns the
 * transaction boundary and the result projection.
 */
@Service
public class AclAuditPurgePortImpl implements AclAuditPurgePort {

    private final AclAuditPurgeRepository repository;

    @Autowired
    public AclAuditPurgePortImpl(AclAuditPurgeRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AclAuditPurgeResult purgeExpiredBatch(OffsetDateTime now, UUID companyId, int batchLimit) {
        Objects.requireNonNull(now, "now must not be null");
        AclAuditPurgeRepository.DeletedCounts counts =
                repository.deleteExpiredBatch(now, companyId, batchLimit);
        return new AclAuditPurgeResult(counts.eventsDeleted(), counts.operationsDeleted());
    }

    @Override
    public long countExpirable(OffsetDateTime now, UUID companyId) {
        Objects.requireNonNull(now, "now must not be null");
        return repository.countExpirable(now, companyId);
    }
}
