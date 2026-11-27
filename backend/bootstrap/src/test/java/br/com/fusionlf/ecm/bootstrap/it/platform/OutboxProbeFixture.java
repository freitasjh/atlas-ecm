package br.com.fusionlf.ecm.bootstrap.it.platform;

import br.com.fusionlf.ecm.platform.api.OutboundEvent;

import java.time.Instant;
import java.util.UUID;

/** Controlled producer event for C-08; no domain event is migrated to the outbox. */
final class OutboxProbeFixture {

    static final String EVENT_TYPE = "atlas.platform.test.probe.v1";
    static final Instant OCCURRED_AT = Instant.parse("2026-12-03T10:15:30Z");

    private OutboxProbeFixture() {
    }

    static OutboundEvent event(UUID companyId, String idempotencyKey) {
        return event(UUID.randomUUID(), companyId, idempotencyKey);
    }

    static OutboundEvent event(UUID id, UUID companyId, String idempotencyKey) {
        return new OutboundEvent(id, companyId, EVENT_TYPE, "Probe", id.toString(), idempotencyKey,
                "{\"note\":\"probe\"}", OCCURRED_AT);
    }
}
