package br.com.fusionlf.ecm.identity.impl.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Repository
public class ActiveAdminCarrierCounter {

    private static final String ADMIN_ROLE = "COMPANY_ADMIN";

    @PersistenceContext
    private EntityManager entityManager;

    public ActiveAdminCarrierCounter() {
    }

    ActiveAdminCarrierCounter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countActiveAdmins(UUID companyId) {
        if (companyId == null) {
            return 0L;
        }
        Number count = (Number) entityManager.createNativeQuery(
                        "SELECT COUNT(DISTINCT cu.id) "
                                + "FROM company_user cu "
                                + "JOIN app_user u ON u.id = cu.user_id "
                                + "JOIN company_user_role cur ON cur.company_user_id = cu.id "
                                + "JOIN role r ON r.id = cur.role_id "
                                + "WHERE cu.company_id = :companyId AND cu.status = 'ACTIVE' "
                                + "AND u.status = 'ACTIVE' AND r.code = :adminRole")
                .setParameter("companyId", companyId)
                .setParameter("adminRole", ADMIN_ROLE)
                .getSingleResult();
        return count == null ? 0L : count.longValue();
    }
}
