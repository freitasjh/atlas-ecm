package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.EventSink;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import br.com.fusionlf.ecm.platform.impl.entity.OutboxEventEntity;
import br.com.fusionlf.ecm.platform.impl.repository.OutboxEventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayConfigurationTest {

    private static final UUID ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID COMPANY_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-03T10:15:30Z");

    @Mock
    private OutboxEventRepository repository;
    @Mock
    private EventSink eventSink;
    @Mock
    private DeadLetterPublisher deadLetterPublisher;

    @Test
    void whenBrokerBeansAbsent_thenRelayBeansStartAndStayIdle() {
        runner().run(context -> {
            assertThat(context).hasNotFailed()
                    .hasSingleBean(OutboxRelayService.class)
                    .hasSingleBean(OutboxRelayScheduler.class);
            context.getBean(OutboxRelayService.class).relayBatch();
            verify(repository, never()).claim(anyInt());
        });
    }

    @Test
    void whenBrokerBeansPresent_thenRelayUsesThem() {
        when(repository.claim(50)).thenReturn(List.of(pending()));
        runner()
                .withBean(EventSink.class, () -> eventSink)
                .withBean(DeadLetterPublisher.class, () -> deadLetterPublisher)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(OutboxRelayService.class);
                    context.getBean(OutboxRelayService.class).relayBatch();
                    verify(eventSink).send(any(OutboundEvent.class), eq(1));
                    verify(repository).markDelivered(eq(ID), any(Instant.class));
                });
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(OutboxRelayConfiguration.class)
                .withBean(OutboxEventRepository.class, () -> repository)
                .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                .withPropertyValues("atlas.outbox.batch-size=50", "atlas.outbox.max-attempts=5",
                        "atlas.outbox.dlq-retry-delay-ms=3600000");
    }

    private static OutboxEventEntity pending() {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setId(ID);
        entity.setCompanyId(COMPANY_ID);
        entity.setEventType("atlas.platform.test.probe.v1");
        entity.setAggregateType("Probe");
        entity.setAggregateId("probe-1");
        entity.setIdempotencyKey("probe-1");
        entity.setPayloadJson("{}");
        entity.setOccurredAt(OCCURRED_AT);
        entity.setStatus(OutboxEventEntity.PENDING);
        entity.setNextAttemptAt(Instant.EPOCH);
        entity.setCreatedAt(OCCURRED_AT);
        return entity;
    }
}
