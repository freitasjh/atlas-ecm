package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.EventSink;
import br.com.fusionlf.ecm.platform.impl.repository.OutboxEventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Relay beans are always present: BE-04 may supply the broker sink and dead-letter
 * hook later, and the relay stays idle until a sink is available.
 */
@Configuration
public class OutboxRelayConfiguration {

    @Bean
    public OutboxRelayService outboxRelayService(
            OutboxEventRepository repository,
            ObjectProvider<EventSink> eventSinkProvider,
            ObjectProvider<DeadLetterPublisher> deadLetterPublisherProvider,
            MeterRegistry meterRegistry,
            @Value("${atlas.outbox.batch-size:50}") int batchSize,
            @Value("${atlas.outbox.max-attempts:5}") int maxAttempts,
            @Value("${atlas.outbox.dlq-retry-delay-ms:3600000}") long dlqRetryDelayMs) {
        return new OutboxRelayService(repository, eventSinkProvider.getIfAvailable(),
                deadLetterPublisherProvider.getIfAvailable(), meterRegistry,
                batchSize, maxAttempts, dlqRetryDelayMs);
    }

    @Bean
    public OutboxRelayScheduler outboxRelayScheduler(
            OutboxRelayService relayService,
            @Value("${atlas.outbox.enabled:true}") boolean enabled) {
        return new OutboxRelayScheduler(relayService, enabled);
    }
}
