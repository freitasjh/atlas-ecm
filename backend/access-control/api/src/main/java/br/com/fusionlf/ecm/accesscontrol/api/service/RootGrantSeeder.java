package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;

import java.util.UUID;

public interface RootGrantSeeder {

    void seedRoot(UUID companyId, UUID rootFolderId, UUID creatorCompanyUserId) throws BaseException;

    void seedRoot(UUID companyId, UUID creatorCompanyUserId) throws BaseException;
}
