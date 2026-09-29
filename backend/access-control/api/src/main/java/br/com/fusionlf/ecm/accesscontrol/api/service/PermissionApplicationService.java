package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionDeleteCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceResult;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;

/**
 * The single application service of ACL writes (B6.1). Every {@code node_grant} mutation of the
 * bounded context goes through it, so no controller or collaborator can create a mutation without
 * the matching {@code acl_audit_operation} plus child events.
 *
 * <p>Precedence follows ADR-018: {@code 400} structural, {@code 401} handled by security,
 * {@code 404} anti-oracle, {@code 403} authorization, {@code 422} semantic,
 * {@code 409} serialized conflict, {@code 503} audit/grant infrastructure failure. A structural
 * failure never reserves the idempotency key nor writes audit; a semantic failure reserves the key
 * when free and writes a {@code REJECTED} audit-only operation; a success commits operation,
 * events, grant mutation and grant revision in one transaction.</p>
 */
public interface PermissionApplicationService {

    /**
     * Replaces the complete grant set of one node (C7). Serialized per company/type/resource by an
     * advisory lock held for the whole transaction.
     */
    PermissionReplaceResult replaceAll(PermissionReplaceCommand command) throws BaseException;

    /** Removes a single grant under the same transaction and audit guarantees. */
    void deleteGrant(PermissionDeleteCommand command) throws BaseException;
}
