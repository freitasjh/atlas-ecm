package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.RootAccessState;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootAccessStateReader;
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

/**
 * Read-only adapter for the internal root-readiness port. The query is
 * tenant-scoped and validates the document-owned ROOT coordinate; document
 * remains owner of folder writes. No controller or AclGate surface is added.
 * surface is added.
 */
@Service
public class RootAccessStateReaderImpl implements RootAccessStateReader {

    private static final Logger log = LoggerFactory.getLogger(RootAccessStateReaderImpl.class);

    private static final String VALID_MANAGE_QUERY = """
            SELECT COUNT(*)
            FROM node_grant g
            JOIN folders f
              ON f.id = g.resource_id
             AND f.company_id = g.company_id
             AND f.id = :rootFolderId
             AND f.code = 'ROOT'
            LEFT JOIN company_user cu
              ON cu.id = g.subject_user_id
             AND cu.company_id = g.company_id
            LEFT JOIN app_user u
              ON u.id = cu.user_id
            LEFT JOIN organization_group og
              ON og.id = g.subject_group_id
             AND og.company_id = g.company_id
            WHERE g.company_id = :companyId
              AND f.company_id = :companyId
              AND g.resource_type = 'FOLDER'
              AND g.level = 4
              AND g.subject_everyone = FALSE
              AND (
                    (g.subject_user_id IS NOT NULL
                     AND g.subject_group_id IS NULL
                     AND cu.status = 'ACTIVE'
                     AND u.status = 'ACTIVE')
                 OR (g.subject_user_id IS NULL
                     AND g.subject_group_id IS NOT NULL
                     AND og.status = 'ACTIVE')
              )
            """;

    private final EntityManager entityManager;

    public RootAccessStateReaderImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public RootAccessState read(UUID companyId, UUID rootFolderId) {
        if (companyId == null || rootFolderId == null || entityManager == null) {
            throw unavailable(null);
        }
        try {
            Query query = entityManager.createNativeQuery(VALID_MANAGE_QUERY)
                    .setParameter("companyId", companyId)
                    .setParameter("rootFolderId", rootFolderId);
            Object result = query.getSingleResult();
            long validManageCount = result instanceof Number number ? number.longValue() : 0L;
            return validManageCount > 0 ? RootAccessState.ready() : RootAccessState.noValidManage();
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Root access state lookup unavailable");
            throw unavailable(e);
        }
    }

    private BaseException unavailable(Throwable cause) {
        if (cause == null) {
            return new BaseException("Root access state is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return new BaseException("Root access state is unavailable", cause, HttpStatus.SERVICE_UNAVAILABLE);
    }
}
