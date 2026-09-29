package br.com.fusionlf.ecm.accesscontrol.api.domain.audit;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.regex.Pattern;

public record AclAuditOperation(UUID operationId,
                                UUID companyId,
                                UUID actorCompanyUserId,
                                ResourceType resourceType,
                                UUID resourceId,
                                AclOperationAction action,
                                AclAuditOutcome outcome,
                                Instant occurredAt,
                                UUID correlationId,
                                boolean confirmPublicExposure,
                                String idempotencyKey,
                                String requestFingerprint,
                                String payloadHash,
                                String errorCode) {

    private static final Pattern SHA_256_PATTERN = Pattern.compile("^[a-f0-9]{64}$");
    private static final Pattern ERROR_CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{0,99}$");

    public AclAuditOperation {
        require(operationId != null, "Audit operationId is required");
        require(companyId != null, "Audit companyId is required");
        require(actorCompanyUserId != null, "Audit actorCompanyUserId is required");
        require(resourceType != null, "Audit resourceType is required");
        require(resourceId != null, "Audit resourceId is required");
        require(action != null, "Audit action is required");
        require(outcome != null, "Audit outcome is required");
        require(occurredAt != null, "Audit occurredAt is required");
        require(correlationId != null, "Audit correlationId is required");
        require(idempotencyKey != null && !idempotencyKey.isBlank() && idempotencyKey.length() <= 255,
                "Audit idempotencyKey is required and must not exceed 255 characters");
        require(isSha256(requestFingerprint),
                "Audit requestFingerprint must be a lowercase SHA-256 hexadecimal value");
        require(isSha256(payloadHash),
                "Audit payloadHash must be a lowercase SHA-256 hexadecimal value");
        require(validateErrorCode(outcome, errorCode), "Audit errorCode is inconsistent with outcome");
        require(!confirmPublicExposure
                        || (action == AclOperationAction.GRANT_REPLACE && outcome == AclAuditOutcome.SUCCESS),
                "Public exposure can be confirmed only by a successful grant replacement");
    }

    public Instant retentionUntil() {
        return occurredAt.atZone(ZoneOffset.UTC).plusYears(7).toInstant();
    }

    private static boolean isSha256(String value) {
        return value != null && SHA_256_PATTERN.matcher(value).matches();
    }

    private static boolean validateErrorCode(AclAuditOutcome outcome, String errorCode) {
        if (outcome == AclAuditOutcome.SUCCESS) {
            return errorCode == null;
        }
        return errorCode != null && ERROR_CODE_PATTERN.matcher(errorCode).matches();
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new DomainException(message);
        }
    }
}
