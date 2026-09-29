package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantRequest;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantView;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface NodeGrantService {

    List<GrantView> list(UUID companyId, ResourceType type, UUID resourceId, UUID actor) throws BaseException;

    List<GrantView> replace(UUID companyId, ResourceType type, UUID resourceId, List<GrantRequest> grants,
                            UUID actor) throws BaseException;

    void deleteGrant(UUID companyId, ResourceType type, UUID resourceId, UUID grantId,
                     UUID actor) throws BaseException;

    void setInheritance(UUID companyId, ResourceType type, UUID resourceId, boolean inherit,
                        UUID actor) throws BaseException;

    void deleteAllForResources(UUID companyId, ResourceType type, Collection<UUID> resourceIds)
            throws BaseException;

    /**
     * Idempotent creator auto-grant (F4 BE-30b/BE-31b): ensures the creator holds
     * {@code MANAGE} on a freshly created node within the creation transaction.
     * Unlike {@link #replace}, it does not require pre-existing {@code MANAGE}.
     */
    void ensureCreatorManage(UUID companyId, ResourceType type, UUID resourceId,
                             UUID creatorCompanyUserId, UUID actor) throws BaseException;
}
