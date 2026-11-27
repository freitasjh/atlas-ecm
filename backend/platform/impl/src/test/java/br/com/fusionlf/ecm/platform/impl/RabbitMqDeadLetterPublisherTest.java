package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.EventDeliveryException;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RabbitMqDeadLetterPublisherTest {

    private static final UUID ID = UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID COMPANY_ID = UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final String EVENT_TYPE = "atlas.platform.test.probe.v1";
    private static final String KEY = "probe-33333333-3333-4333-8333-333333333333";
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-03T10:15:30Z");

    @Test
    void deadLetterOnExhaustionAddsFailureHeaderAndKeepsEnvelope() {
        RabbitTemplate template = confirmingTemplate(true);

        new RabbitMqDeadLetterPublisher(template, mock(AmqpAdmin.class), 500L)
                .publish(event(), 5, "EventDeliveryException");

        ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
        verify(template).send(eq(RabbitMqEventSink.DEAD_LETTER_EXCHANGE), eq(EVENT_TYPE),
                sent.capture(), any(CorrelationData.class));
        assertThat(sent.getValue().getMessageProperties().getHeaders())
                .containsEntry("x-atlas-idempotency-key", KEY)
                .containsEntry("x-atlas-event-id", ID.toString())
                .containsEntry("x-atlas-attempt", 5)
                .containsEntry("x-atlas-failure", "EventDeliveryException");
        String body = new String(sent.getValue().getBody(), StandardCharsets.UTF_8);
        assertThat(body).contains("\"occurredAt\":\"" + OCCURRED_AT + "\"").doesNotContain("createdAt");
    }

    @Test
    void dlqFailureIsReportedSoRelayKeepsRowPending() {
        RabbitTemplate template = confirmingTemplate(false);

        assertThatThrownBy(() -> new RabbitMqDeadLetterPublisher(template, mock(AmqpAdmin.class), 500L)
                .publish(event(), 5, "EventDeliveryException"))
                .isInstanceOf(EventDeliveryException.class);
    }

    @Test
    void declaresDlqTopology() {
        AmqpAdmin admin = mock(AmqpAdmin.class);

        new RabbitMqDeadLetterPublisher(mock(RabbitTemplate.class), admin, 500L).declareTopology();

        ArgumentCaptor<Exchange> exchange = ArgumentCaptor.forClass(Exchange.class);
        ArgumentCaptor<Queue> queue = ArgumentCaptor.forClass(Queue.class);
        ArgumentCaptor<Binding> binding = ArgumentCaptor.forClass(Binding.class);
        verify(admin).declareExchange(exchange.capture());
        verify(admin).declareQueue(queue.capture());
        verify(admin).declareBinding(binding.capture());
        assertThat(exchange.getValue().getName()).isEqualTo(RabbitMqEventSink.DEAD_LETTER_EXCHANGE);
        assertThat(exchange.getValue().getType()).isEqualTo("topic");
        assertThat(queue.getValue().getName()).isEqualTo(RabbitMqEventSink.DEAD_LETTER_QUEUE);
        assertThat(queue.getValue().isDurable()).isTrue();
        assertThat(binding.getValue().getRoutingKey()).isEqualTo("#");
        assertThat(binding.getValue().getDestination()).isEqualTo(RabbitMqEventSink.DEAD_LETTER_QUEUE);
    }

    private static OutboundEvent event() {
        return new OutboundEvent(ID, COMPANY_ID, EVENT_TYPE, "Probe", "probe-1", KEY,
                "{\"note\":\"probe\"}", OCCURRED_AT);
    }

    private static RabbitTemplate confirmingTemplate(boolean ack) {
        RabbitTemplate template = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(ack, null));
            return null;
        }).when(template).send(eq(RabbitMqEventSink.DEAD_LETTER_EXCHANGE), eq(EVENT_TYPE),
                any(Message.class), any(CorrelationData.class));
        return template;
    }
}
