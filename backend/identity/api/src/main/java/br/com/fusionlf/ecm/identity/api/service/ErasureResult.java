package br.com.fusionlf.ecm.identity.api.service;

import java.util.UUID;

/**
 * Erasure-confirm result (SPEC §6.2). {@code clientIpRowsNulled} is the real
 * count of THIS execution (not the preview); {@code status} is
 * {@code COMPLETED} or {@code FAILED}. No original PII fields.
 */
public record ErasureResult(UUID userId,
                            UUID runId,
                            long clientIpRowsNulled,
                            boolean alreadyErased,
                            String status) {
}
