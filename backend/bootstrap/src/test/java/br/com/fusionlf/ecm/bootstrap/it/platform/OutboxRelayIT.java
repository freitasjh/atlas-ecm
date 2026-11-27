package br.com.fusionlf.ecm.bootstrap.it.platform;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.platform.api.AsyncDomainEventPublisher;
import br.com.fusionlf.ecm.platform.api.EventDeliveryException;
import br.com.fusionlf.ecm.platform.api.EventSink;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import br.com.fusionlf.ecm.platform.impl.DeadLetterPublisher;
import br.com.fusionlf.ecm.platform.impl.OutboxRelayService;
import br.com.fusionlf.ecm.platform.impl.RabbitMqEventSink;
import br.com.fusionlf.ecm.platform.impl.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("C-08: outbox relay com PostgreSQL e RabbitMQ reais")
class OutboxRelayIT extends AbstractIT implements ApplicationContextAware {

    private static final UUID OTHER_COMPANY = UUID.fromString("c0000000-0000-4000-8000-000000000001");

    private ApplicationContext applicationContext;
    private AsyncDomainEventPublisher publisher;
    private OutboxEventRepository repository;
    private OutboxRelayService relayService;
    private DeadLetterPublisher deadLetterPublisher;
    private MeterRegistry meterRegistry;
    private PlatformTransactionManager transactionManager;
    private RabbitTemplate rabbitTemplate;
    private ObjectMapper objectMapper = new ObjectMapper();

    @DynamicPropertySource
    static void rabbitProperties(DynamicPropertyRegistry registry) {
        PlatformRabbitContainer.register(registry);
        // The tests drive the relay synchronously; the background poller must not race them.
        registry.add("atlas.outbox.enabled", () -> "false");
    }

    @Override
    public void setApplicationContext(ApplicationContext context) {
        super.setApplicationContext(context);
        this.applicationContext = context;
    }

    @BeforeEach
    void initPlatformFixture() {
        publisher = applicationContext.getBean(AsyncDomainEventPublisher.class);
        repository = applicationContext.getBean(OutboxEventRepository.class);
        relayService = applicationContext.getBean(OutboxRelayService.class);
        deadLetterPublisher = applicationContext.getBean(DeadLetterPublisher.class);
        meterRegistry = applicationContext.getBean(MeterRegistry.class);
        transactionManager = applicationContext.getBean(PlatformTransactionManager.class);
        rabbitTemplate = applicationContext.getBean(RabbitTemplate.class);

        AmqpAdmin admin = applicationContext.getBean(AmqpAdmin.class);
        admin.declareQueue(new Queue(RabbitMqEventSink.CAPTURE_ALL_QUEUE, true, false, false));
        admin.declareQueue(new Queue(RabbitMqEventSink.DEAD_LETTER_QUEUE, true, false, false));
        admin.purgeQueue(RabbitMqEventSink.CAPTURE_ALL_QUEUE, false);
        admin.purgeQueue(RabbitMqEventSink.DEAD_LETTER_QUEUE, false);
        resetDatabase();
    }

    @Test
    @DisplayName("evento escrito na transacao fica PENDING apos commit e e entregue com confirm e headers reais")
    void eventIsPendingAfterCommitAndDeliveredByRelay() throws Exception {
        OutboundEvent event = publish(FIXTURE_COMPANY, "probe-" + UUID.randomUUID());

        assertThat(status(event.id())).isEqualTo("PENDING");
        assertThat(attempts(event.id())).isZero();
        assertThat(occurredAt(event.id())).isEqualTo(OutboxProbeFixture.OCCURRED_AT);

        relay();

        assertThat(status(event.id())).isEqualTo("DELIVERED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT delivered_at FROM domain_event_outbox WHERE id = ?", Timestamp.class, event.id())).isNotNull();
        Message delivered = receive(RabbitMqEventSink.CAPTURE_ALL_QUEUE, 5000L);
        assertThat(delivered).isNotNull();
        assertThat(delivered.getMessageProperties().getHeaders())
                .containsEntry("x-atlas-idempotency-key", event.idempotencyKey())
                .containsEntry("x-atlas-event-id", event.id().toString())
                .containsEntry("x-atlas-attempt", 1);
        JsonNode envelope = envelope(delivered);
        assertThat(envelope.get("occurredAt").asText()).isEqualTo(OutboxProbeFixture.OCCURRED_AT.toString());
        assertThat(envelope.get("companyId").asText()).isEqualTo(FIXTURE_COMPANY.toString());
    }

    @Test
    @DisplayName("broker indisponivel mantem linha PENDING com tentativa incremental e reentrega pela chave")
    void unavailableSinkKeepsRowPendingThenRecovers() throws Exception {
        OutboundEvent event = publish(FIXTURE_COMPANY, "probe-" + UUID.randomUUID());

        relayWith(unavailableSink(), deadLetterPublisher);

        assertThat(status(event.id())).isEqualTo("PENDING");
        assertThat(attempts(event.id())).isEqualTo(1);
        assertThat(nextAttemptAt(event.id())).isAfter(Instant.now());
        assertThat(receive(RabbitMqEventSink.CAPTURE_ALL_QUEUE, 300L)).isNull();

        // Fast-forward the backoff through the database instead of sleeping in the test.
        jdbcTemplate.update("UPDATE domain_event_outbox SET next_attempt_at = now() WHERE id = ?", event.id());
        relay();

        assertThat(status(event.id())).isEqualTo("DELIVERED");
        assertThat(attempts(event.id())).isEqualTo(1);
        Message delivered = receive(RabbitMqEventSink.CAPTURE_ALL_QUEUE, 5000L);
        assertThat(delivered).isNotNull();
        assertThat((Object) delivered.getMessageProperties().getHeader("x-atlas-idempotency-key"))
                .isEqualTo(event.idempotencyKey());
    }

    @Test
    @DisplayName("publicacao duplicada e reentrega pela mesma chave nao criam linha nem mensagem extra")
    void duplicatePublishAndRedeliveryAreNoOps() {
        String key = "probe-" + UUID.randomUUID();
        OutboundEvent first = publish(FIXTURE_COMPANY, key);

        transactions().executeWithoutResult(ignored -> publisher.publish(
                OutboxProbeFixture.event(UUID.randomUUID(), FIXTURE_COMPANY, key)));
        assertThat(rowCount(key)).isEqualTo(1);

        relay();
        assertThat(receive(RabbitMqEventSink.CAPTURE_ALL_QUEUE, 5000L)).isNotNull();
        assertThat(receive(RabbitMqEventSink.CAPTURE_ALL_QUEUE, 500L)).isNull();

        transactions().executeWithoutResult(ignored -> publisher.publish(
                OutboxProbeFixture.event(UUID.randomUUID(), FIXTURE_COMPANY, key)));
        relay();

        assertThat(rowCount(key)).isEqualTo(1);
        assertThat(status(first.id())).isEqualTo("DELIVERED");
        assertThat(receive(RabbitMqEventSink.CAPTURE_ALL_QUEUE, 500L)).isNull();
    }

    @Test
    @DisplayName("dois tenants entregues no mesmo lote nao cruzam company_id")
    void tenantIsolation() throws Exception {
        OutboundEvent first = publish(FIXTURE_COMPANY, "probe-" + UUID.randomUUID());
        OutboundEvent second = publish(OTHER_COMPANY, "probe-" + UUID.randomUUID());

        relay();

        assertThat(status(first.id())).isEqualTo("DELIVERED");
        assertThat(status(second.id())).isEqualTo("DELIVERED");
        assertThat(rowsForCompany(FIXTURE_COMPANY)).isEqualTo(1);
        assertThat(rowsForCompany(OTHER_COMPANY)).isEqualTo(1);
        List<Message> messages = List.of(
                receive(RabbitMqEventSink.CAPTURE_ALL_QUEUE, 5000L),
                receive(RabbitMqEventSink.CAPTURE_ALL_QUEUE, 5000L));
        assertThat(messages).allSatisfy(message -> assertThat(message).isNotNull());
        assertThat(messages).extracting(message -> envelope(message).get("companyId").asText())
                .containsExactlyInAnyOrder(FIXTURE_COMPANY.toString(), OTHER_COMPANY.toString());
    }

    @Test
    @DisplayName("apos cinco falhas a mensagem vai para DLQ com x-atlas-failure e a linha vira DEAD")
    void deadLetterOnExhaustion() throws Exception {
        OutboundEvent event = publish(FIXTURE_COMPANY, "probe-" + UUID.randomUUID());
        jdbcTemplate.update("UPDATE domain_event_outbox SET attempts = 4 WHERE id = ?", event.id());

        relayWith(unavailableSink(), deadLetterPublisher);

        assertThat(status(event.id())).isEqualTo("DEAD");
        assertThat(attempts(event.id())).isEqualTo(5);
        Message deadLettered = receive(RabbitMqEventSink.DEAD_LETTER_QUEUE, 5000L);
        assertThat(deadLettered).isNotNull();
        assertThat(deadLettered.getMessageProperties().getHeaders())
                .containsEntry("x-atlas-idempotency-key", event.idempotencyKey())
                .containsEntry("x-atlas-event-id", event.id().toString())
                .containsEntry("x-atlas-attempt", 5)
                .containsEntry("x-atlas-failure", "EventDeliveryException");
        assertThat(envelope(deadLettered).get("occurredAt").asText())
                .isEqualTo(OutboxProbeFixture.OCCURRED_AT.toString());
        assertThat(receive(RabbitMqEventSink.CAPTURE_ALL_QUEUE, 500L)).isNull();
    }

    private OutboundEvent publish(UUID companyId, String key) {
        OutboundEvent event = OutboxProbeFixture.event(companyId, key);
        transactions().executeWithoutResult(ignored -> publisher.publish(event));
        return event;
    }

    private void relay() {
        transactions().executeWithoutResult(ignored -> relayService.relayBatch());
    }

    private void relayWith(EventSink sink, DeadLetterPublisher dlq) {
        transactions().executeWithoutResult(ignored -> new OutboxRelayService(
                repository, sink, dlq, meterRegistry, 50, 5, 3_600_000L).relayBatch());
    }

    private static EventSink unavailableSink() {
        return (event, attempt) -> {
            throw new EventDeliveryException("broker unavailable");
        };
    }

    private TransactionTemplate transactions() {
        return new TransactionTemplate(transactionManager);
    }

    private Message receive(String queue, long timeoutMs) {
        return rabbitTemplate.receive(queue, timeoutMs);
    }

    private JsonNode envelope(Message message) {
        try {
            return objectMapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
        } catch (Exception failure) {
            throw new IllegalStateException("invalid outbox envelope", failure);
        }
    }

    private String status(UUID id) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM domain_event_outbox WHERE id = ?", String.class, id);
    }

    private int attempts(UUID id) {
        return jdbcTemplate.queryForObject(
                "SELECT attempts FROM domain_event_outbox WHERE id = ?", Integer.class, id);
    }

    private Instant occurredAt(UUID id) {
        return jdbcTemplate.queryForObject(
                "SELECT occurred_at FROM domain_event_outbox WHERE id = ?", Timestamp.class, id).toInstant();
    }

    private Instant nextAttemptAt(UUID id) {
        return jdbcTemplate.queryForObject(
                "SELECT next_attempt_at FROM domain_event_outbox WHERE id = ?", Timestamp.class, id).toInstant();
    }

    private int rowCount(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM domain_event_outbox WHERE idempotency_key = ?", Integer.class, key);
    }

    private int rowsForCompany(UUID companyId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM domain_event_outbox WHERE company_id = ?", Integer.class, companyId);
    }
}
