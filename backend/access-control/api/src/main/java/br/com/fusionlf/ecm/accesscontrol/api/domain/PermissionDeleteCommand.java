package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.UUID;

/**
 * Command of the single permission application service to remove one grant. Same transaction and
 * audit guarantees as {@link PermissionReplaceCommand}.
 */
public record PermissionDeleteCommand(UUID companyId,
                                       ResourceType resourceType,
                                       UUID resourceId,
                                       UUID grantId,
                                       UUID actorCompanyUserId,
                                       String idempotencyKey,
                                       AclPayloadContract contract) {

    public PermissionDeleteCommand {
        if (companyId == null) {
            throw new IllegalArgumentException("PermissionDeleteCommand companyId is required");
        }
        if (resourceType == null) {
            throw new IllegalArgumentException("PermissionDeleteCommand resourceType is required");
        }
        if (resourceId == null) {
            throw new IllegalArgumentException("PermissionDeleteCommand resourceId is required");
        }
        if (grantId == null) {
            throw new IllegalArgumentException("PermissionDeleteCommand grantId is required");
        }
        if (actorCompanyUserId == null) {
            throw new IllegalArgumentException("PermissionDeleteCommand actorCompanyUserId is required");
        }
        if (contract == null) {
            throw new IllegalArgumentException("PermissionDeleteCommand contract is required");
        }
    }
}
