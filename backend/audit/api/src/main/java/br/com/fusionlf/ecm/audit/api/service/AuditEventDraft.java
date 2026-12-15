package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Caller-owned facts of one audit event (ADR-002 section 3.1). Actor, IP,
 * hashes and retention are NOT components by construction: the recorder impl
 * derives them, so a caller cannot supply them at all.
 *
 * @param action         literal of {@link AuditAction} -- the only vocabulary
 * @param resourceType   target type; must match the DB CHECK (uppercase)
 * @param resourceId     target id, or {@code null} when the operation has no
 *                       single target (batch ids then travel in {@code details})
 * @param outcome        {@code SUCCESS} on committed writes; {@code REJECTED}
 *                       only where the caller already models a recorded refusal
 * @param correlationId  request/operation correlation
 * @param idempotencyKey stable operation key; a replay never duplicates
 * @param requestPayload canonical operation payload (string/JSON), nullable;
 *                       the impl derives the fingerprint/hash from it
 * @param details        caller JSON object, nullable ({@code "{}"} when absent);
 *                       forbidden anti-PII keys are rejected here and by the CHECK
 * @param companyId      override present ONLY when there is no valid company
 *                       context (registration/onboarding); comes from the
 *                       persisted result, never from client input
 */
public record AuditEventDraft(AuditAction action,
                              String resourceType,
                              UUID resourceId,
                              AuditOutcome outcome,
                              UUID correlationId,
                              String idempotencyKey,
                              String requestPayload,
                              String details,
                              UUID companyId) {

    private static final Pattern RESOURCE_TYPE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{0,63}$");
    private static final Pattern FORBIDDEN_DETAILS_KEY = Pattern.compile(
            "\\\"(email|name|path|password|secret|token|payload)\\\"\\s*:");

    public AuditEventDraft {
        require(action != null, "Audit action is required");
        require(resourceType != null && RESOURCE_TYPE_PATTERN.matcher(resourceType).matches(),
                "Audit resourceType must match ^[A-Z][A-Z0-9_]{0,63}$");
        require(outcome != null, "Audit outcome is required");
        require(correlationId != null, "Audit correlationId is required");
        require(idempotencyKey != null && !idempotencyKey.isBlank() && idempotencyKey.length() <= 255,
                "Audit idempotencyKey is required and must not exceed 255 characters");
        if (details == null) {
            details = "{}";
        }
        require(isJsonObject(details), "Audit details must be a JSON object");
        require(!FORBIDDEN_DETAILS_KEY.matcher(details).find(),
                "Audit details contains a forbidden anti-PII key");
    }

    private static boolean isJsonObject(String value) {
        String trimmed = value.trim();
        return trimmed.startsWith("{") && trimmed.endsWith("}");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new DomainException(message);
        }
    }
}
