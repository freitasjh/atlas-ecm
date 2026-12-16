package br.com.fusionlf.ecm.identity.api.service;

import java.util.UUID;

/**
 * Erasure-request preview (SPEC §6.2). Carries only ids, counts, hash and the
 * erased marker — never the original email/name/username (anti-PII: an
 * accidental log or REST serialization must not leak the data subject).
 */
public record ErasurePreview(UUID userId,
                             UUID runId,
                             long auditEventsByActor,
                             long auditEventsByMembership,
                             long clientIpRowsToNull,
                             long membershipsCount,
                             String confirmationHash,
                             boolean alreadyErased) {
}
