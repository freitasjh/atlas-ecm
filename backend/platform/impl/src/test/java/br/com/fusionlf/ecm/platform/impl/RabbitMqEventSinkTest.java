package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.EventDeliveryException;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.core.RabbitTemplate.ReturnsCallback;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class RabbitMqEventSinkTest {

    private static final UUID ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID COMPANY_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String EVENT_TYPE = "atlas.platform.test.probe.v1";
    private static final String KEY = "probe-11111111-1111-4111-8111-111111111111";
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-03T10:15:30Z");

    @Test
    void publishesEnvelopeWithStoredOccurredAtAndExactHeaders() {
        RabbitTemplate template = ackTemplate();
        AmqpAdmin admin = mock(AmqpAdmin.class);

        new RabbitMqEventSink(template, admin, 500L).send(event(), 3);

        ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
        verify(template).send(eq(RabbitMqEventSink.EVENTS_EXCHANGE), eq(EVENT_TYPE),
                sent.capture(), any(CorrelationData.class));
        String body = new String(sent.getValue().getBody(), StandardCharsets.UTF_8);
        assertThat(body)
                .contains("\"eventId\":\"" + ID + "\"")
                .contains("\"companyId\":\"" + COMPANY_ID + "\"")
                .contains("\"eventType\":\"" + EVENT_TYPE + "\"")
                .contains("\"aggregateType\":\"Probe\"")
                .contains("\"aggregateId\":\"probe-1\"")
                .contains("\"occurredAt\":\"" + OCCURRED_AT + "\"")
                .contains("\"payload\":{\"note\":\"probe\"}")
                .doesNotContain("createdAt");
        assertThat(sent.getValue().getMessageProperties().getHeaders())
                .containsEntry("x-atlas-idempotency-key", KEY)
                .containsEntry("x-atlas-event-id", ID.toString())
                .containsEntry("x-atlas-attempt", 3);
    }

    @Test
    void confirmFailureThrowsEventDeliveryException() {
        RabbitTemplate template = confirmTemplate(false);

        assertThatThrownBy(() -> new RabbitMqEventSink(template, mock(AmqpAdmin.class), 500L)
                .send(event(), 1))
                .isInstanceOf(EventDeliveryException.class);
    }

    @Test
    void confirmTimeoutIsTreatedAsFailure() {
        RabbitTemplate template = mock(RabbitTemplate.class);

        assertThatThrownBy(() -> new RabbitMqEventSink(template, mock(AmqpAdmin.class), 20L)
                .send(event(), 1))
                .isInstanceOf(EventDeliveryException.class)
                .hasCauseInstanceOf(TimeoutException.class);
    }

    @Test
    void returnedCorrelationFailsEvenWhenBrokerAcks() {
        RabbitTemplate template = mock(RabbitTemplate.class);
        RabbitMqEventSink sink = new RabbitMqEventSink(template, mock(AmqpAdmin.class), 500L);
        ArgumentCaptor<ReturnsCallback> returnsCallback = ArgumentCaptor.forClass(ReturnsCallback.class);
        verify(template).setReturnsCallback(returnsCallback.capture());
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            Message returned = MessageBuilder.withBody(new byte[0])
                    .setHeader("spring_returned_message_correlation", correlation.getId()).build();
            returnsCallback.getValue().returnedMessage(new ReturnedMessage(returned, 312, "NO_ROUTE",
                    RabbitMqEventSink.EVENTS_EXCHANGE, EVENT_TYPE));
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(template).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        assertThatThrownBy(() -> sink.send(event(), 1))
                .isInstanceOf(EventDeliveryException.class)
                .hasMessageContaining("unroutable");
    }

    @Test
    void envelopeHasNoSecrets() {
        RabbitTemplate template = ackTemplate();

        new RabbitMqEventSink(template, mock(AmqpAdmin.class), 500L).send(event(), 1);

        ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
        verify(template).send(eq(RabbitMqEventSink.EVENTS_EXCHANGE), eq(EVENT_TYPE),
                sent.capture(), any(CorrelationData.class));
        String body = new String(sent.getValue().getBody(), StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("password", "Authorization", "guest");
        assertThat(sent.getValue().getMessageProperties().getHeaders().keySet())
                .containsExactlyInAnyOrder("x-atlas-idempotency-key", "x-atlas-event-id", "x-atlas-attempt");
    }

    @Test
    void declaresEventsExchangeAndDurableCaptureAllQueue() {
        AmqpAdmin admin = mock(AmqpAdmin.class);

        new RabbitMqEventSink(mock(RabbitTemplate.class), admin, 500L).declareTopology();

        ArgumentCaptor<Exchange> exchanges = ArgumentCaptor.forClass(Exchange.class);
        ArgumentCaptor<Queue> queues = ArgumentCaptor.forClass(Queue.class);
        ArgumentCaptor<Binding> bindings = ArgumentCaptor.forClass(Binding.class);
        verify(admin, times(2)).declareExchange(exchanges.capture());
        verify(admin, times(2)).declareQueue(queues.capture());
        verify(admin, times(2)).declareBinding(bindings.capture());
        assertThat(exchanges.getAllValues()).extracting(Exchange::getName)
                .containsExactly(RabbitMqEventSink.EVENTS_EXCHANGE, RabbitMqEventSink.DEAD_LETTER_EXCHANGE);
        assertThat(exchanges.getAllValues()).allSatisfy(exchange -> {
            assertThat(exchange.getType()).isEqualTo("topic");
            assertThat(exchange.isDurable()).isTrue();
        });
        assertThat(queues.getAllValues()).extracting(Queue::getName)
                .containsExactly(RabbitMqEventSink.CAPTURE_ALL_QUEUE, RabbitMqEventSink.DEAD_LETTER_QUEUE);
        assertThat(queues.getAllValues()).allSatisfy(queue -> assertThat(queue.isDurable()).isTrue());
        assertThat(bindings.getAllValues()).extracting(Binding::getRoutingKey)
                .containsExactly("#", "#");
        assertThat(bindings.getAllValues()).extracting(Binding::getDestination)
                .containsExactly(RabbitMqEventSink.CAPTURE_ALL_QUEUE, RabbitMqEventSink.DEAD_LETTER_QUEUE);
    }

    @Test
    void connectTimeoutIsTwoSeconds() {
        CachingConnectionFactory connectionFactory = new CachingConnectionFactory("localhost");

        new RabbitMqEventSink(new RabbitTemplate(connectionFactory), mock(AmqpAdmin.class), 500L);

        assertThat(connectionFactory.getRabbitConnectionFactory().getConnectionTimeout()).isEqualTo(2000);
    }

    @Test
    void socketTimeoutIsThreeSeconds() throws IOException {
        CachingConnectionFactory connectionFactory = new CachingConnectionFactory("localhost");

        new RabbitMqEventSink(new RabbitTemplate(connectionFactory), mock(AmqpAdmin.class), 3000L);

        Socket socket = mock(Socket.class);
        connectionFactory.getRabbitConnectionFactory().getSocketConfigurator().configure(socket);

        verify(socket).setSoTimeout(3000);
    }

    private static OutboundEvent event() {
        return new OutboundEvent(ID, COMPANY_ID, EVENT_TYPE, "Probe", "probe-1", KEY,
                "{\"note\":\"probe\"}", OCCURRED_AT);
    }

    private static RabbitTemplate ackTemplate() {
        return confirmTemplate(true);
    }

    private static RabbitTemplate confirmTemplate(boolean ack) {
        RabbitTemplate template = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(ack, null));
            return null;
        }).when(template).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        return template;
    }
}
