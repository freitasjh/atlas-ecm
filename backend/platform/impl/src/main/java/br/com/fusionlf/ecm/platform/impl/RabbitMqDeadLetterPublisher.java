package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.EventDeliveryException;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class RabbitMqDeadLetterPublisher implements DeadLetterPublisher {

    private final RabbitTemplate template;
    private final AmqpAdmin admin;
    private final long confirmTimeoutMs;
    private final AtomicBoolean topologyDeclared = new AtomicBoolean();

    public RabbitMqDeadLetterPublisher(RabbitTemplate template, AmqpAdmin admin,
                                       @Value("${atlas.outbox.confirm-timeout-ms:3000}") long confirmTimeoutMs) {
        this.template = Objects.requireNonNull(template, "template must not be null");
        this.admin = Objects.requireNonNull(admin, "admin must not be null");
        this.confirmTimeoutMs = confirmTimeoutMs;
    }

    @Override
    public void publish(OutboundEvent event, int attempt, String failure) {
        declareTopology();
        RabbitMqEventSink.sendConfirmed(template, RabbitMqEventSink.DEAD_LETTER_EXCHANGE,
                event.eventType(), RabbitMqEventSink.envelope(event, failure, attempt), confirmTimeoutMs);
    }

    /** Idempotent declaration; a failed declaration is retried on the next dead-letter attempt. */
    void declareTopology() {
        if (!topologyDeclared.compareAndSet(false, true)) {
            return;
        }
        try {
            TopicExchange exchange = new TopicExchange(RabbitMqEventSink.DEAD_LETTER_EXCHANGE, true, false);
            Queue queue = new Queue(RabbitMqEventSink.DEAD_LETTER_QUEUE, true, false, false);
            admin.declareExchange(exchange);
            admin.declareQueue(queue);
            admin.declareBinding(BindingBuilder.bind(queue).to(exchange).with("#"));
        } catch (AmqpException failure) {
            topologyDeclared.set(false);
            throw new EventDeliveryException("could not declare dead-letter topology", failure);
        }
    }
}
