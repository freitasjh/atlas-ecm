package br.com.fusionlf.ecm.accesscontrol.api.service;

import java.util.UUID;

/**
 * Tenant-scoped monotonic grant revision hook. The application service calls it inside the grant
 * mutation transaction, so operation, child events, grants and the revision commit or roll back
 * together (ADR-017). The revision is never supplied by a client.
 */
@FunctionalInterface
public interface GrantRevisionAdvancer {

    void advance(UUID companyId);
}
