package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AclMembershipStatusProvider {

    private static final Logger log = LoggerFactory.getLogger(AclMembershipStatusProvider.class);
    private static final String ACTIVE_MEMBERSHIP_QUERY = """
            SELECT COUNT(*)
            FROM company_user cu
            JOIN app_user u ON u.id = cu.user_id
            WHERE cu.company_id = :companyId
              AND cu.id = :companyUserId
              AND cu.status = 'ACTIVE'
              AND u.status = 'ACTIVE'
            """;

    private final EntityManager entityManager;

    public AclMembershipStatusProvider(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean isActive(UUID companyId, UUID companyUserId) {
        if (companyId == null || companyUserId == null) {
            return false;
        }
        if (entityManager == null) {
            throw unavailable();
        }
        try {
            Query query = entityManager.createNativeQuery(ACTIVE_MEMBERSHIP_QUERY)
                    .setParameter("companyId", companyId)
                    .setParameter("companyUserId", companyUserId);
            Object result = query.getSingleResult();
            long count = result instanceof Number number ? number.longValue() : 0L;
            return count == 1L;
        } catch (Exception e) {
            log.error("ACL membership status dependency unavailable");
            throw unavailable();
        }
    }

    private BaseException unavailable() {
        return new BaseException("ACL membership status is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
