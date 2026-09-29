package br.com.fusionlf.ecm.accesscontrol.impl.seed;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Single owner of the physical tenant root write ({@code folders.code = 'ROOT'}).
 *
 * <p>Extracted from {@link RootGrantSeederImpl} so that the tenant creation path
 * (BE-04) and the ACL onboarding path provision the root through the <em>same</em>
 * statements instead of duplicating SQL or opening a third creation path.</p>
 *
 * <p>Invariants kept identical to the original implementation:</p>
 * <ul>
 *   <li>insert is conflict-safe ({@code ON CONFLICT (company_id) WHERE code = 'ROOT' DO NOTHING}),
 *       so a re-run never duplicates the root;</li>
 *   <li>when a creator membership is supplied, the root is created only from an
 *       ACTIVE user holding an ACTIVE membership in that same company (the seeder
 *       additionally fails closed on its own count preflight);</li>
 *   <li>closing is the root-immutability state: canonical path {@code /<rootId>/}
 *       and {@code inherit_permissions = FALSE}; a root that does not belong to the
 *       company fails closed.</li>
 * </ul>
 */
@Component
public class RootFolderWriter {

    private static final String INSERT_ROOT = """
            INSERT INTO folders (company_id, parent_id, code, name, path, depth, created_by, inherit_permissions)
            SELECT c.id, NULL, 'ROOT', 'Raiz', '/', 0, NULL, FALSE
            FROM company c
            WHERE c.id = :companyId
            ON CONFLICT (company_id) WHERE code = 'ROOT' DO NOTHING
            """;

    private static final String INSERT_ROOT_WITH_CREATOR = """
            INSERT INTO folders (company_id, parent_id, code, name, path, depth, created_by, inherit_permissions)
            SELECT c.id, NULL, 'ROOT', 'Raiz', '/', 0, u.id, FALSE
            FROM company c
            JOIN company_user cu ON cu.company_id = c.id AND cu.id = :creator
            JOIN app_user u ON u.id = cu.user_id
            WHERE c.id = :companyId
              AND cu.status = 'ACTIVE'
              AND u.status = 'ACTIVE'
            ON CONFLICT (company_id) WHERE code = 'ROOT' DO NOTHING
            """;

    private static final String FIND_ROOT_ID = """
            SELECT id FROM folders WHERE company_id = :companyId AND code = 'ROOT'
            """;

    private static final String CLOSE_ROOT = """
            UPDATE folders
            SET path = '/' || id || '/', inherit_permissions = FALSE, updated_at = CURRENT_TIMESTAMP
            WHERE id = :rootId AND company_id = :companyId AND code = 'ROOT'
            """;

    private final EntityManager entityManager;

    public RootFolderWriter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * Creates the root when the tenant has none. Idempotent: an existing root is
     * left untouched.
     *
     * @param creatorCompanyUserId membership recorded in
     *                            {@code folders.created_by}; {@code null} when the
     *                            tenant has no membership yet (tenant creation
     *                            path), in which case {@code created_by} stays null
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void insertRootIfAbsent(UUID companyId, UUID creatorCompanyUserId) {
        if (creatorCompanyUserId == null) {
            entityManager.createNativeQuery(INSERT_ROOT)
                    .setParameter("companyId", companyId)
                    .executeUpdate();
            return;
        }
        entityManager.createNativeQuery(INSERT_ROOT_WITH_CREATOR)
                .setParameter("companyId", companyId)
                .setParameter("creator", creatorCompanyUserId)
                .executeUpdate();
    }

    /** Resolves the single root of the tenant, failing closed when it is not unique. */
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public UUID findRootId(UUID companyId) {
        @SuppressWarnings("unchecked")
        List<UUID> roots = entityManager.createNativeQuery(FIND_ROOT_ID, UUID.class)
                .setParameter("companyId", companyId)
                .getResultList();
        if (roots.size() != 1) {
            throw new DomainException("Root seed could not resolve exactly one root");
        }
        return roots.get(0);
    }

    /** Closes the root (canonical path, no inheritance) or fails closed. */
    @Transactional(propagation = Propagation.REQUIRED)
    public void closeRoot(UUID companyId, UUID rootId) {
        int updated = entityManager.createNativeQuery(CLOSE_ROOT)
                .setParameter("companyId", companyId)
                .setParameter("rootId", rootId)
                .executeUpdate();
        if (updated != 1) {
            throw new DomainException("Root seed root does not belong to company");
        }
    }
}
