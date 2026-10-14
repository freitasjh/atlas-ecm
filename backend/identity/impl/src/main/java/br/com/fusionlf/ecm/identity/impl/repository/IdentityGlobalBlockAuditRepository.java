package br.com.fusionlf.ecm.identity.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.identity.impl.entity.IdentityGlobalBlockAuditEntity;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Repository
public class IdentityGlobalBlockAuditRepository extends AbstractRepository<IdentityGlobalBlockAuditEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countByUserId(UUID userId) {
        if (userId == null) {
            return 0L;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(a) FROM IdentityGlobalBlockAuditEntity a WHERE a.userId = :userId", Long.class)
                .setParameter("userId", userId)
                .getSingleResult();
        return count != null ? count : 0L;
    }
}
