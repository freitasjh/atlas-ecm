package br.com.fusionlf.ecm.platform.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable envelope handed to the durable async publisher. Pure Java by design:
 * this module has no framework, persistence or broker dependency.
 */
public record OutboundEvent(
        UUID id,
        UUID companyId,
        String eventType,
        String aggregateType,
        String aggregateId,
        String idempotencyKey,
        String payloadJson,
        Instant occurredAt) {

    public OutboundEvent {
        require(id, "id");
        require(companyId, "companyId");
        requireText(eventType, "eventType");
        requireText(aggregateType, "aggregateType");
        requireText(aggregateId, "aggregateId");
        requireText(idempotencyKey, "idempotencyKey");
        requireText(payloadJson, "payloadJson");
        require(occurredAt, "occurredAt");
    }

    private static void require(Object value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " is required");
        }
    }

    private static void requireText(String value, String name) {
        require(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
    }
}
