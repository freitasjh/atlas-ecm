package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.OutboundEvent;

/**
 * Hook for the BE-04 RabbitMQ dead-letter topology. No production implementation
 * exists in batch 1; the relay receives an injected instance.
 */
public interface DeadLetterPublisher {

    void publish(OutboundEvent event, int attempt, String failure);
}
