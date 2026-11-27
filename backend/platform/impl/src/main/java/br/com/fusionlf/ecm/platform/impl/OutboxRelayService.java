package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.EventDeliveryException;
import br.com.fusionlf.ecm.platform.api.EventSink;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import br.com.fusionlf.ecm.platform.impl.entity.OutboxEventEntity;
import br.com.fusionlf.ecm.platform.impl.repository.OutboxEventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;

public class OutboxRelayService {

    public static final String DELIVERY_SUCCESS_METRIC = "outbox_delivery_success";
    public static final String DELIVERY_FAILED_METRIC = "outbox_delivery_failed";
    public static final String DEAD_LETTERS_METRIC = "outbox_dead_letters";

    private static final long[] BACKOFF_SECONDS = {1L, 2L, 4L, 8L, 16L};
    private static final Logger log = LoggerFactory.getLogger(OutboxRelayService.class);

    private final OutboxEventRepository repository;
    private final EventSink eventSink;
    private final DeadLetterPublisher deadLetterPublisher;
    private final MeterRegistry meterRegistry;
    private final int batchSize;
    private final int maxAttempts;
    private final long dlqRetryDelayMs;

    public OutboxRelayService(OutboxEventRepository repository, EventSink eventSink,
                              DeadLetterPublisher deadLetterPublisher, MeterRegistry meterRegistry,
                              @Value("${atlas.outbox.batch-size:50}") int batchSize,
                              @Value("${atlas.outbox.max-attempts:5}") int maxAttempts,
                              @Value("${atlas.outbox.dlq-retry-delay-ms:3600000}") long dlqRetryDelayMs) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        // BE-04 may not have supplied the broker beans yet; the relay stays idle without a sink.
        this.eventSink = eventSink;
        this.deadLetterPublisher = deadLetterPublisher;
        this.meterRegistry = Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
        this.dlqRetryDelayMs = dlqRetryDelayMs;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void relayBatch() {
        if (eventSink == null) {
            return;
        }
        for (OutboxEventEntity row : repository.claim(batchSize)) {
            deliver(row);
        }
    }

    private void deliver(OutboxEventEntity row) {
        OutboundEvent event = row.toOutboundEvent();
        int attempt = row.getAttempts() + 1;
        try {
            eventSink.send(event, attempt);
            repository.markDelivered(row.getId(), Instant.now());
            meterRegistry.counter(DELIVERY_SUCCESS_METRIC).increment();
            log.info("outbox delivered eventType={} eventId={} attempt={}",
                    event.eventType(), event.id(), attempt);
        } catch (EventDeliveryException failure) {
            String failureType = failure.getClass().getSimpleName();
            meterRegistry.counter(DELIVERY_FAILED_METRIC).increment();
            log.warn("outbox delivery failed eventType={} eventId={} attempt={} exception={}",
                    event.eventType(), event.id(), attempt, failureType);
            if (attempt >= maxAttempts) {
                deadLetter(event, row.getId(), attempt, failureType);
                return;
            }
            Instant nextAttemptAt = Instant.now()
                    .plusSeconds(BACKOFF_SECONDS[Math.min(attempt - 1, BACKOFF_SECONDS.length - 1)]);
            repository.markPendingWithBackoff(row.getId(), attempt, nextAttemptAt, failureType);
        }
    }

    private void deadLetter(OutboundEvent event, java.util.UUID id, int attempt, String failureType) {
        if (deadLetterPublisher == null) {
            repository.markDeadLetterFailure(id, attempt,
                    Instant.now().plusMillis(dlqRetryDelayMs), failureType);
            return;
        }
        try {
            deadLetterPublisher.publish(event, attempt, failureType);
            repository.markDead(id, attempt);
            meterRegistry.counter(DEAD_LETTERS_METRIC).increment();
        } catch (RuntimeException dlqFailure) {
            log.warn("outbox dead-letter failed eventType={} eventId={} attempt={} exception={}",
                    event.eventType(), event.id(), attempt, dlqFailure.getClass().getSimpleName());
            repository.markDeadLetterFailure(id, attempt,
                    Instant.now().plusMillis(dlqRetryDelayMs), failureType);
        }
    }
}
