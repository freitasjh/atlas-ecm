package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.EventDeliveryException;
import br.com.fusionlf.ecm.platform.api.EventSink;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import com.rabbitmq.client.SocketConfigurator;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.AbstractConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class RabbitMqEventSink implements EventSink {

    public static final String EVENTS_EXCHANGE = "atlas.events";
    public static final String CAPTURE_ALL_QUEUE = "atlas.events.capture-all";
    public static final String DEAD_LETTER_EXCHANGE = "atlas.events.dlx";
    public static final String DEAD_LETTER_QUEUE = "atlas.events.dlq";
    public static final String IDEMPOTENCY_HEADER = "x-atlas-idempotency-key";
    public static final String EVENT_ID_HEADER = "x-atlas-event-id";
    public static final String ATTEMPT_HEADER = "x-atlas-attempt";
    public static final String FAILURE_HEADER = "x-atlas-failure";

    private static final int CONNECT_TIMEOUT_MS = 2000;
    private static final int SOCKET_TIMEOUT_MS = 3000;
    // Spring Rabbit writes this header when a send has correlation data.
    private static final String RETURN_CORRELATION_HEADER = "spring_returned_message_correlation";
    private static final Map<String, CorrelationData> PENDING_RETURNS = new ConcurrentHashMap<>();

    private final RabbitTemplate template;
    private final AmqpAdmin admin;
    private final long confirmTimeoutMs;
    private final AtomicBoolean topologyDeclared = new AtomicBoolean();

    public RabbitMqEventSink(RabbitTemplate template, AmqpAdmin admin,
                             @Value("${atlas.outbox.confirm-timeout-ms:3000}") long confirmTimeoutMs) {
        this.template = Objects.requireNonNull(template, "template must not be null");
        this.admin = Objects.requireNonNull(admin, "admin must not be null");
        this.confirmTimeoutMs = confirmTimeoutMs;
        ConnectionFactory connectionFactory = template.getConnectionFactory();
        if (connectionFactory instanceof AbstractConnectionFactory factory) {
            factory.setConnectionTimeout(CONNECT_TIMEOUT_MS);
            int socketTimeout = (int) Math.max(1, Math.min(confirmTimeoutMs, SOCKET_TIMEOUT_MS));
            SocketConfigurator existing = factory.getRabbitConnectionFactory().getSocketConfigurator();
            factory.getRabbitConnectionFactory().setSocketConfigurator(
                    existing.andThen(socket -> socket.setSoTimeout(socketTimeout)));
        }
        template.setReturnsCallback(returned -> {
            Object correlationId = returned.getMessage().getMessageProperties().getHeaders()
                    .get(RETURN_CORRELATION_HEADER);
            if (correlationId != null) {
                CorrelationData correlation = PENDING_RETURNS.get(correlationId.toString());
                if (correlation != null) {
                    correlation.setReturned(returned);
                }
            }
        });
    }

    @Override
    public void send(OutboundEvent event, int attempt) {
        declareTopology();
        sendConfirmed(template, EVENTS_EXCHANGE, event.eventType(), envelope(event, null, attempt),
                confirmTimeoutMs);
    }

    /** Declares the topology lazily so an empty outbox never connects to a broker at startup. */
    void declareTopology() {
        if (!topologyDeclared.compareAndSet(false, true)) {
            return;
        }
        try {
            TopicExchange events = new TopicExchange(EVENTS_EXCHANGE, true, false);
            Queue captureAll = new Queue(CAPTURE_ALL_QUEUE, true, false, false);
            TopicExchange deadLetters = new TopicExchange(DEAD_LETTER_EXCHANGE, true, false);
            Queue dlq = new Queue(DEAD_LETTER_QUEUE, true, false, false);
            admin.declareExchange(events);
            admin.declareQueue(captureAll);
            admin.declareBinding(BindingBuilder.bind(captureAll).to(events).with("#"));
            admin.declareExchange(deadLetters);
            admin.declareQueue(dlq);
            admin.declareBinding(BindingBuilder.bind(dlq).to(deadLetters).with("#"));
        } catch (AmqpException failure) {
            topologyDeclared.set(false);
            throw new EventDeliveryException("could not declare outbox topology", failure);
        }
    }

    static void sendConfirmed(RabbitTemplate template, String exchange, String routingKey,
                              Message message, long confirmTimeoutMs) {
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(confirmTimeoutMs);
        try {
            PENDING_RETURNS.put(correlation.getId(), correlation);
            template.send(exchange, routingKey, message, correlation);
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0) {
                throw new EventDeliveryException("publisher confirm timeout");
            }
            CorrelationData.Confirm confirm = correlation.getFuture().get(remainingNanos, TimeUnit.NANOSECONDS);
            if (!confirm.ack()) {
                throw new EventDeliveryException("broker rejected message");
            }
            if (correlation.getReturned() != null) {
                throw new EventDeliveryException("broker returned message as unroutable");
            }
        } catch (EventDeliveryException failure) {
            throw failure;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new EventDeliveryException("interrupted while waiting for publisher confirm", failure);
        } catch (AmqpException | ExecutionException | TimeoutException failure) {
            throw new EventDeliveryException("publisher confirm failed", failure);
        } finally {
            PENDING_RETURNS.remove(correlation.getId());
        }
    }

    static Message envelope(OutboundEvent event, String failure, int attempt) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setHeader(IDEMPOTENCY_HEADER, event.idempotencyKey());
        properties.setHeader(EVENT_ID_HEADER, event.id().toString());
        properties.setHeader(ATTEMPT_HEADER, attempt);
        if (failure != null) {
            properties.setHeader(FAILURE_HEADER, failure);
        }
        String envelope = "{\"eventId\":" + text(event.id().toString())
                + ",\"eventType\":" + text(event.eventType())
                + ",\"companyId\":" + text(event.companyId().toString())
                + ",\"aggregateType\":" + text(event.aggregateType())
                + ",\"aggregateId\":" + text(event.aggregateId())
                // occurred_at is the producer instant; created_at is only an outbox audit column.
                + ",\"occurredAt\":" + text(event.occurredAt().toString())
                + ",\"payload\":" + event.payloadJson() + "}";
        return MessageBuilder.withBody(envelope.getBytes(StandardCharsets.UTF_8))
                .andProperties(properties).build();
    }

    private static String text(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
    }
}
