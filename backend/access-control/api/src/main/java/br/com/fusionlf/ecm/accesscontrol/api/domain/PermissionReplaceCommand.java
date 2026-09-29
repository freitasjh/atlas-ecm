package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.List;
import java.util.UUID;

/**
 * Command of the single permission application service: the complete replace-set of one node
 * (C7). One command produces exactly one audit operation, its child events, the grant mutation
 * and the grant revision, all in the same transaction.
 *
 * <p>{@code nonCanonicalShape} marks a payload that arrived through the legacy
 * {@code level}/{@code read}/{@code write} fields. The web mapper never rejects it, so the
 * application service can answer {@code 404}/{@code 403} (resource and {@code MANAGE}) before the
 * {@code 422} semantic outcome (ADR-018 precedence) and so a legacy shape can never be converted
 * into an authorization (B6.2 fix).</p>
 */
public record PermissionReplaceCommand(UUID companyId,
                                       ResourceType resourceType,
                                       UUID resourceId,
                                       UUID actorCompanyUserId,
                                       String idempotencyKey,
                                       AclPayloadContract contract,
                                       Boolean confirmPublicExposure,
                                       List<GrantCommand> grants,
                                       boolean nonCanonicalShape) {

    public PermissionReplaceCommand {
        if (companyId == null) {
            throw new IllegalArgumentException("PermissionReplaceCommand companyId is required");
        }
        if (resourceType == null) {
            throw new IllegalArgumentException("PermissionReplaceCommand resourceType is required");
        }
        if (resourceId == null) {
            throw new IllegalArgumentException("PermissionReplaceCommand resourceId is required");
        }
        if (actorCompanyUserId == null) {
            throw new IllegalArgumentException("PermissionReplaceCommand actorCompanyUserId is required");
        }
        if (contract == null) {
            throw new IllegalArgumentException("PermissionReplaceCommand contract is required");
        }
        grants = grants == null ? List.of() : List.copyOf(grants);
    }

    /** Canonical shape: every grant carries an explicit capability set. */
    public PermissionReplaceCommand(UUID companyId, ResourceType resourceType, UUID resourceId,
                                    UUID actorCompanyUserId, String idempotencyKey, AclPayloadContract contract,
                                    Boolean confirmPublicExposure, List<GrantCommand> grants) {
        this(companyId, resourceType, resourceId, actorCompanyUserId, idempotencyKey, contract,
                confirmPublicExposure, grants, false);
    }

    public record GrantCommand(SubjectRef subject, AclCapabilities capabilities) {

        public static GrantCommand of(SubjectRef subject, AclCapabilities capabilities) {
            return new GrantCommand(subject, capabilities);
        }

        public GrantCommand {
            if (subject == null) {
                throw new IllegalArgumentException("GrantCommand subject is required");
            }
            if (capabilities == null) {
                throw new IllegalArgumentException("GrantCommand capabilities is required");
            }
        }
    }

    public boolean everyoneRequested() {
        return grants.stream().anyMatch(grant -> grant.subject().type() == SubjectType.EVERYONE);
    }

    public boolean publicExposureConfirmed() {
        return Boolean.TRUE.equals(confirmPublicExposure);
    }
}
