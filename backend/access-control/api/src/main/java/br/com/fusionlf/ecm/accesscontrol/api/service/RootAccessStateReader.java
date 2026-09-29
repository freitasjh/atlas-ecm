package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.RootAccessState;

import java.util.UUID;

/**
 * Internal read port for root readiness. It validates a closed root's manager
 * state without authorizing the current reader. Deliberately separate from
 * {@link AclGate}; no controller or public permission operation
 * is added by this boundary.
 */
public interface RootAccessStateReader {

    RootAccessState read(UUID companyId, UUID rootFolderId);
}
