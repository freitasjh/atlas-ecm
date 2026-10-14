package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;

import java.util.UUID;

public interface TenantAdminRecoveryPort {

    CompanyUser nominate(UUID companyId, UUID nomineeUserId, UUID recoveredBy) throws BaseException;
}
