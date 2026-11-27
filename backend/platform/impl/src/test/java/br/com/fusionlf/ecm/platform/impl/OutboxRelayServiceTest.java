package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.EventDeliveryException;
import br.com.fusionlf.ecm.platform.api.EventSink;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import br.com.fusionlf.ecm.platform.impl.entity.OutboxEventEntity;
import br.com.fusionlf.ecm.platform.impl.repository.OutboxEventRepository;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayServiceTest {

    private static final UUID ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID COMPANY_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String EVENT_TYPE = "atlas.platform.test.probe.v1";
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-03T10:15:30Z");

    @Mock
    private OutboxEventRepository repository;
    @Mock
    private EventSink eventSink;
    @Mock
    private DeadLetterPublisher deadLetterPublisher;
    @Mock
    private OutboxRelayService relayService;

    private SimpleMeterRegistry meterRegistry;
    private OutboxRelayService service;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        service = new OutboxRelayService(repository, eventSink, deadLetterPublisher, meterRegistry,
                50, 5, 3_600_000L);
    }

    @Test
    void claimSkipsLockedRows() {
        EntityManager entityManager = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString(), eq(OutboxEventEntity.class))).thenReturn(query);
        when(query.setParameter("batch", 50)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(pending(0)));

        List<OutboxEventEntity> claimed = new OutboxEventRepository(entityManager).claim(50);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture(), eq(OutboxEventEntity.class));
        assertThat(sql.getValue())
                .contains("FOR UPDATE SKIP LOCKED")
                .contains("ORDER BY next_attempt_at, created_at")
                .contains("LIMIT :batch")
                .contains("status = 'PENDING'");
        verify(query).setParameter("batch", 50);
        assertThat(claimed).hasSize(1);
    }

    @Test
    void statusTransitions() {
        when(repository.claim(50)).thenReturn(List.of(pending(0)));
        Instant before = Instant.now();

        service.relayBatch();

        ArgumentCaptor<OutboundEvent> sent = ArgumentCaptor.forClass(OutboundEvent.class);
        verify(eventSink).send(sent.capture(), eq(1));
        assertThat(sent.getValue().id()).isEqualTo(ID);
        assertThat(sent.getValue().companyId()).isEqualTo(COMPANY_ID);
        assertThat(sent.getValue().eventType()).isEqualTo(EVENT_TYPE);
        assertThat(sent.getValue().occurredAt()).isEqualTo(OCCURRED_AT);
        ArgumentCaptor<Instant> deliveredAt = ArgumentCaptor.forClass(Instant.class);
        verify(repository).markDelivered(eq(ID), deliveredAt.capture());
        assertThat(deliveredAt.getValue()).isBetween(before, Instant.now().plusMillis(1000));
        verify(repository, never()).markPendingWithBackoff(any(), anyInt(), any(), any());
        verify(repository, never()).markDead(any(), anyInt());
        assertThat(meterRegistry.get("outbox_delivery_success").counter().count()).isEqualTo(1.0);
    }

    @Test
    void brokerFailureKeepsRowPending() {
        when(repository.claim(50)).thenReturn(List.of(pending(0)));
        doThrow(new EventDeliveryException("broker unavailable"))
                .when(eventSink).send(any(OutboundEvent.class), anyInt());
        Instant before = Instant.now();

        service.relayBatch();

        ArgumentCaptor<Instant> nextAttemptAt = ArgumentCaptor.forClass(Instant.class);
        verify(repository).markPendingWithBackoff(eq(ID), eq(1), nextAttemptAt.capture(),
                eq("EventDeliveryException"));
        assertThat(nextAttemptAt.getValue())
                .isAfterOrEqualTo(before.plusSeconds(1))
                .isBeforeOrEqualTo(Instant.now().plusSeconds(1).plusMillis(1000));
        verify(repository, never()).markDelivered(any(), any());
        verify(repository, never()).markDead(any(), anyInt());
        verifyNoInteractions(deadLetterPublisher);
        assertThat(meterRegistry.get("outbox_delivery_failed").counter().count()).isEqualTo(1.0);
    }

    @Test
    void deadRowsAreNotRetried() {
        when(repository.claim(50)).thenReturn(List.of(pending(4)));
        doThrow(new EventDeliveryException("broker unavailable"))
                .when(eventSink).send(any(OutboundEvent.class), anyInt());

        service.relayBatch();

        verify(deadLetterPublisher).publish(any(OutboundEvent.class), eq(5), eq("EventDeliveryException"));
        verify(repository).markDead(eq(ID), eq(5));
        verify(repository, never()).markPendingWithBackoff(any(), anyInt(), any(), any());
        assertThat(meterRegistry.get("outbox_dead_letters").counter().count()).isEqualTo(1.0);
    }

    @Test
    void dlqFailureKeepsPendingWithHourRetry() {
        when(repository.claim(50)).thenReturn(List.of(pending(4)));
        doThrow(new EventDeliveryException("broker unavailable"))
                .when(eventSink).send(any(OutboundEvent.class), anyInt());
        doThrow(new IllegalStateException("dlq unavailable"))
                .when(deadLetterPublisher).publish(any(OutboundEvent.class), anyInt(), anyString());
        Instant before = Instant.now();

        service.relayBatch();

        ArgumentCaptor<Instant> nextAttemptAt = ArgumentCaptor.forClass(Instant.class);
        verify(repository).markDeadLetterFailure(eq(ID), eq(5), nextAttemptAt.capture(),
                eq("EventDeliveryException"));
        assertThat(nextAttemptAt.getValue())
                .isAfterOrEqualTo(before.plusMillis(3_600_000L))
                .isBeforeOrEqualTo(Instant.now().plusMillis(3_600_000L).plusMillis(1000));
        verify(repository, never()).markDead(any(), anyInt());
        assertThat(meterRegistry.find("outbox_dead_letters").counter()).isNull();
    }

    @Test
    void absentDeadLetterPublisherKeepsRowPending() {
        OutboxRelayService noDlq = new OutboxRelayService(repository, eventSink, null, meterRegistry,
                50, 5, 3_600_000L);
        when(repository.claim(50)).thenReturn(List.of(pending(4)));
        doThrow(new EventDeliveryException("broker unavailable"))
                .when(eventSink).send(any(OutboundEvent.class), anyInt());
        Instant before = Instant.now();

        noDlq.relayBatch();

        ArgumentCaptor<Instant> nextAttemptAt = ArgumentCaptor.forClass(Instant.class);
        verify(repository).markDeadLetterFailure(eq(ID), eq(5), nextAttemptAt.capture(),
                eq("EventDeliveryException"));
        assertThat(nextAttemptAt.getValue()).isAfterOrEqualTo(before.plusMillis(3_600_000L));
        verify(repository, never()).markDead(any(), anyInt());
    }

    @Test
    void metricsAndLogsAreSanitized() {
        OutboxEventEntity row = pending(0);
        when(repository.claim(50)).thenReturn(List.of(row));
        doThrow(new EventDeliveryException("broker unavailable"))
                .when(eventSink).send(any(OutboundEvent.class), anyInt());

        Logger logger = (Logger) LoggerFactory.getLogger(OutboxRelayService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            service.relayBatch();
        } finally {
            logger.detachAppender(appender);
        }

        String logs = appender.list.stream().map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining(" "));
        assertThat(logs)
                .contains(EVENT_TYPE, ID.toString(), "attempt=1", "EventDeliveryException")
                .doesNotContain(row.getPayloadJson(), "secret", "password", "Authorization");
        assertThat(meterRegistry.getMeters().stream().map(meter -> meter.getId().getName()))
                .contains("outbox_delivery_failed")
                .doesNotContain(row.getPayloadJson());
    }

    @Test
    void schedulerHonoursEnabledFlagAndFixedDelay() throws Exception {
        new OutboxRelayScheduler(relayService, false).relayScheduledBatch();
        verifyNoInteractions(relayService);

        new OutboxRelayScheduler(relayService, true).relayScheduledBatch();
        verify(relayService).relayBatch();

        Method method = OutboxRelayScheduler.class.getDeclaredMethod("relayScheduledBatch");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.fixedDelayString()).isEqualTo("${atlas.outbox.poll-interval-ms:5000}");
    }

    private static OutboxEventEntity pending(int attempts) {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setId(ID);
        entity.setCompanyId(COMPANY_ID);
        entity.setEventType(EVENT_TYPE);
        entity.setAggregateType("Probe");
        entity.setAggregateId("probe-1");
        entity.setIdempotencyKey("probe-1");
        entity.setPayloadJson("{\"secret-token\":\"probe-payload\"}");
        entity.setOccurredAt(OCCURRED_AT);
        entity.setStatus(OutboxEventEntity.PENDING);
        entity.setAttempts(attempts);
        Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setNextAttemptAt(now);
        return entity;
    }
}
