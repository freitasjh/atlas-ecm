package br.com.fusionlf.ecm.platform.api;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboundEventTest {

    private static final UUID ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID COMPANY_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-03T10:15:30Z");

    @Test
    void whenEventCreated_thenAllFieldsArePreserved() {
        OutboundEvent event = new OutboundEvent(ID, COMPANY_ID, "atlas.platform.test.probe.v1",
                "Probe", "probe-1", "probe-1", "{\"k\":\"v\"}", OCCURRED_AT);

        assertThat(event.id()).isEqualTo(ID);
        assertThat(event.companyId()).isEqualTo(COMPANY_ID);
        assertThat(event.eventType()).isEqualTo("atlas.platform.test.probe.v1");
        assertThat(event.aggregateType()).isEqualTo("Probe");
        assertThat(event.aggregateId()).isEqualTo("probe-1");
        assertThat(event.idempotencyKey()).isEqualTo("probe-1");
        assertThat(event.payloadJson()).isEqualTo("{\"k\":\"v\"}");
        assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void whenEventCreated_thenItIsAnImmutableRecord() {
        assertThat(OutboundEvent.class.isRecord()).isTrue();
        for (var field : OutboundEvent.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                assertThat(Modifier.isFinal(field.getModifiers()))
                        .as("%s must be final", field.getName())
                        .isTrue();
            }
        }
    }

    @Test
    void whenRequiredFieldMissing_thenReject() {
        assertThatThrownBy(() -> new OutboundEvent(null, COMPANY_ID, "type", "Probe", "1", "key", "{}", OCCURRED_AT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboundEvent(ID, null, "type", "Probe", "1", "key", "{}", OCCURRED_AT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboundEvent(ID, COMPANY_ID, " ", "Probe", "1", "key", "{}", OCCURRED_AT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboundEvent(ID, COMPANY_ID, "type", "Probe", "1", "key", " ", OCCURRED_AT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboundEvent(ID, COMPANY_ID, "type", "Probe", "1", "key", "{}", null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
