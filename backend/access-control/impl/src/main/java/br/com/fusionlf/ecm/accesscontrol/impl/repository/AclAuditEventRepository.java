package br.com.fusionlf.ecm.accesscontrol.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditEventEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AclAuditEventRepository extends AbstractRepository<AclAuditEventEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<AclAuditEventEntity> findByOperationIdAndCompanyOrderByOccurredAt(
            UUID operationId, UUID companyId) {
        TypedQuery<AclAuditEventEntity> query = entityManager.createQuery(
                "SELECT e FROM AclAuditEventEntity e "
                        + "WHERE e.operationId = :operationId AND e.companyId = :companyId "
                        + "ORDER BY e.occurredAt ASC, e.eventId ASC",
                AclAuditEventEntity.class);
        query.setParameter("operationId", operationId);
        query.setParameter("companyId", companyId);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<AclAuditEventEntity> findByEventIdAndCompany(UUID eventId, UUID companyId) {
        TypedQuery<AclAuditEventEntity> query = entityManager.createQuery(
                "SELECT e FROM AclAuditEventEntity e "
                        + "WHERE e.eventId = :eventId AND e.companyId = :companyId",
                AclAuditEventEntity.class);
        query.setParameter("eventId", eventId);
        query.setParameter("companyId", companyId);
        return query.getResultList().stream().findFirst();
    }
}
