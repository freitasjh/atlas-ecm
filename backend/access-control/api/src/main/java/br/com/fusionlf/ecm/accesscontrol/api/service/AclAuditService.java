package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditEvent;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOperation;

import java.util.List;

/**
 * Internal access-control audit port. B1.2 defines the contract only; persistence,
 * fingerprinting and transaction semantics belong to the B1.3 adapter.
 */
public interface AclAuditService {

    void record(AclAuditOperation operation, List<AclAuditEvent> events);
}
