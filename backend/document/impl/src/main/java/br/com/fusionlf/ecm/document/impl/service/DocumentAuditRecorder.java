package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;

import java.util.Collection;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Shared draft assembly for the document write services (COV-006, ADR-002
 * section 3.1): one stable idempotency key per HTTP operation, SUCCESS outcome
 * on committed writes and caller ids only in {@code details}. Actor, IP,
 * hashes and retention are never supplied here -- the recorder impl derives
 * them. Batch operations pass every affected id in {@code details} so one
 * operation writes exactly one row.
 */
final class DocumentAuditRecorder {

    private final AuditRecorder recorder;

    DocumentAuditRecorder(AuditRecorder recorder) {
        this.recorder = Objects.requireNonNull(recorder, "auditRecorder must not be null");
    }

    void record(AuditAction action, String resourceType, UUID resourceId, String operationKey,
                String requestPayload, String details) {
        recorder.record(new AuditEventDraft(action, resourceType, resourceId, AuditOutcome.SUCCESS,
                UUID.randomUUID(), operationKey, requestPayload, details, null));
    }

    /** One row for a batch operation: affected ids travel as a JSON array in details. */
    void recordBatch(AuditAction action, String resourceType, UUID resourceId, String operationKey,
                     Collection<UUID> affectedIds) {
        String ids = affectedIds.stream().map(id -> "\"" + id + "\"")
                .collect(Collectors.joining(","));
        record(action, resourceType, resourceId, operationKey, operationKey,
                "{\"affectedIds\":[" + ids + "]}");
    }
}
