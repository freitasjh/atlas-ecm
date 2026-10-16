package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;

import java.util.UUID;

public interface RootGrantSeeder {

    void seedRoot(UUID companyId, UUID rootFolderId, UUID creatorCompanyUserId) throws BaseException;

    void seedRoot(UUID companyId, UUID creatorCompanyUserId) throws BaseException;

    /**
     * BE-03 / ADR-024: ensures the tenant root carries the system-owned {@code EVERYONE WRITE}
     * baseline ({@code grant_origin = 'ROOT_BASELINE'}). Idempotent
     * ({@code ON CONFLICT ... DO NOTHING}); it requires no subject, so it also covers a tenant that
     * has a root but no membership yet (the tenant-creation provisioner path).
     */
    void seedRootBaseline(UUID companyId, UUID rootFolderId) throws BaseException;
}
