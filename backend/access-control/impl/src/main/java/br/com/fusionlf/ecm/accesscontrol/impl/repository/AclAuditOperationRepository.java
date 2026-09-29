package br.com.fusionlf.ecm.accesscontrol.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditOperationEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Repository
public class AclAuditOperationRepository extends AbstractRepository<AclAuditOperationEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<AclAuditOperationEntity> findByCompanyIdAndIdempotencyKey(
            UUID companyId, String idempotencyKey) {
        TypedQuery<AclAuditOperationEntity> query = entityManager.createQuery(
                "SELECT o FROM AclAuditOperationEntity o "
                        + "WHERE o.companyId = :companyId AND o.idempotencyKey = :idempotencyKey",
                AclAuditOperationEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("idempotencyKey", idempotencyKey);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<AclAuditOperationEntity> findByOperationIdAndCompany(
            UUID operationId, UUID companyId) {
        TypedQuery<AclAuditOperationEntity> query = entityManager.createQuery(
                "SELECT o FROM AclAuditOperationEntity o "
                        + "WHERE o.operationId = :operationId AND o.companyId = :companyId",
                AclAuditOperationEntity.class);
        query.setParameter("operationId", operationId);
        query.setParameter("companyId", companyId);
        return query.getResultList().stream().findFirst();
    }
}
