package br.com.fusionlf.ecm.accesscontrol.impl.seed;

import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class RootGrantSeederImpl implements RootGrantSeeder {

    private static final Logger log = LoggerFactory.getLogger(RootGrantSeederImpl.class);

    private static final String ADMIN_ROLE = "COMPANY_ADMIN";

    private final EntityManager entityManager;
    private final RootFolderWriter rootFolderWriter;

    public RootGrantSeederImpl(EntityManager entityManager, RootFolderWriter rootFolderWriter) {
        this.entityManager = entityManager;
        this.rootFolderWriter = rootFolderWriter;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void seedRoot(UUID companyId, UUID rootFolderId, UUID creatorCompanyUserId) {
        seedRootInternal(companyId, rootFolderId, creatorCompanyUserId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void seedRoot(UUID companyId, UUID creatorCompanyUserId) {
        seedRootInternal(companyId, null, creatorCompanyUserId);
    }

    private void seedRootInternal(UUID companyId, UUID requestedRootId, UUID creatorCompanyUserId) {
        try {
            validateInputs(companyId, requestedRootId, creatorCompanyUserId);
            requireValidCreator(companyId, creatorCompanyUserId);
            long activeAdminCount = countActiveAdmins(companyId);
            if (activeAdminCount == 0) {
                throw new DomainException("Root seed requires an active company administrator");
            }

            UUID rootId = requestedRootId;
            if (rootId == null) {
                insertRoot(companyId, creatorCompanyUserId);
                rootId = findRootId(companyId);
            }
            closeRoot(companyId, rootId);
            grantActiveAdmins(companyId, rootId, activeAdminCount);
            grantCreator(companyId, rootId, creatorCompanyUserId);
            log.info("Root seed completed companyId={} rootId={} activeAdminCount={}",
                    companyId, rootId, activeAdminCount);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Root seed failed", e);
        }
    }

    private void validateInputs(UUID companyId, UUID rootFolderId, UUID creatorCompanyUserId) {
        if (companyId == null) {
            throw new DomainException("Root seed requires companyId");
        }
        if (creatorCompanyUserId == null) {
            throw new DomainException("Root seed requires creator company user");
        }
    }

    private void requireValidCreator(UUID companyId, UUID creatorCompanyUserId) {
        String sql = "SELECT COUNT(*) "
                + "FROM company c "
                + "JOIN company_user cu ON cu.company_id = c.id AND cu.id = :creator "
                + "JOIN app_user u ON u.id = cu.user_id "
                + "WHERE c.id = :companyId AND c.status = 'ACTIVE' "
                + "AND cu.status = 'ACTIVE' AND u.status = 'ACTIVE'";
        long count = count(sql, companyId, creatorCompanyUserId);
        if (count != 1) {
            throw new DomainException("Root seed requires an active creator in the same company");
        }
    }

    private long countActiveAdmins(UUID companyId) {
        String sql = "SELECT COUNT(DISTINCT cu.id) "
                + "FROM company_user cu "
                + "JOIN app_user u ON u.id = cu.user_id "
                + "JOIN company_user_role cur ON cur.company_user_id = cu.id "
                + "JOIN role r ON r.id = cur.role_id "
                + "WHERE cu.company_id = :companyId AND cu.status = 'ACTIVE' "
                + "AND u.status = 'ACTIVE' AND r.code = :adminRole";
        Query query = entityManager.createNativeQuery(sql)
                .setParameter("companyId", companyId)
                .setParameter("adminRole", ADMIN_ROLE);
        return ((Number) query.getSingleResult()).longValue();
    }

    private long count(String sql, UUID companyId, UUID creatorCompanyUserId) {
        Query query = entityManager.createNativeQuery(sql)
                .setParameter("companyId", companyId)
                .setParameter("creator", creatorCompanyUserId);
        return ((Number) query.getSingleResult()).longValue();
    }

    private void insertRoot(UUID companyId, UUID creatorCompanyUserId) {
        rootFolderWriter.insertRootIfAbsent(companyId, creatorCompanyUserId);
    }

    private UUID findRootId(UUID companyId) {
        return rootFolderWriter.findRootId(companyId);
    }

    private void closeRoot(UUID companyId, UUID rootId) {
        rootFolderWriter.closeRoot(companyId, rootId);
    }

    private void grantActiveAdmins(UUID companyId, UUID rootId, long expectedCount) {
        String sql = "INSERT INTO node_grant "
                + "(company_id, resource_type, resource_id, subject_user_id, subject_everyone, level, granted_by, grant_origin) "
                + "SELECT f.company_id, 'FOLDER', f.id, cu.id, FALSE, 4, u.id, 'ROOT_SEEDER' "
                + "FROM folders f "
                + "JOIN company_user cu ON cu.company_id = f.company_id AND cu.status = 'ACTIVE' "
                + "JOIN app_user u ON u.id = cu.user_id AND u.status = 'ACTIVE' "
                + "JOIN company_user_role cur ON cur.company_user_id = cu.id "
                + "JOIN role r ON r.id = cur.role_id AND r.code = :adminRole "
                + "WHERE f.company_id = :companyId AND f.id = :rootId AND f.code = 'ROOT' "
                + "ON CONFLICT (resource_type, resource_id, subject_user_id) "
                + "WHERE subject_user_id IS NOT NULL DO UPDATE SET level = 4";
        int updated = entityManager.createNativeQuery(sql)
                .setParameter("companyId", companyId)
                .setParameter("rootId", rootId)
                .setParameter("adminRole", ADMIN_ROLE)
                .executeUpdate();
        if (updated != expectedCount) {
            throw new DomainException("Root seed could not grant every active administrator");
        }
    }

    private void grantCreator(UUID companyId, UUID rootId, UUID creatorCompanyUserId) {
        String sql = "INSERT INTO node_grant "
                + "(company_id, resource_type, resource_id, subject_user_id, subject_everyone, level, granted_by, grant_origin) "
                + "SELECT f.company_id, 'FOLDER', f.id, cu.id, FALSE, 4, u.id, 'ROOT_SEEDER' "
                + "FROM folders f "
                + "JOIN company_user cu ON cu.company_id = f.company_id AND cu.id = :creator "
                + "JOIN app_user u ON u.id = cu.user_id "
                + "WHERE f.company_id = :companyId AND f.id = :rootId AND f.code = 'ROOT' "
                + "AND cu.status = 'ACTIVE' AND u.status = 'ACTIVE' "
                + "ON CONFLICT (resource_type, resource_id, subject_user_id) "
                + "WHERE subject_user_id IS NOT NULL DO UPDATE SET level = 4";
        int updated = entityManager.createNativeQuery(sql)
                .setParameter("companyId", companyId)
                .setParameter("rootId", rootId)
                .setParameter("creator", creatorCompanyUserId)
                .executeUpdate();
        if (updated != 1) {
            throw new DomainException("Root seed could not grant creator");
        }
    }
}
