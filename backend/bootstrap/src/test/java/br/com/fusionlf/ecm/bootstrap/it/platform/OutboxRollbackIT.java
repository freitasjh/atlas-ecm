package br.com.fusionlf.ecm.bootstrap.it.platform;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.platform.api.AsyncDomainEventPublisher;
import br.com.fusionlf.ecm.platform.api.EventSink;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import br.com.fusionlf.ecm.platform.impl.DeadLetterPublisher;
import br.com.fusionlf.ecm.platform.impl.OutboxRelayService;
import br.com.fusionlf.ecm.platform.impl.repository.OutboxEventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@DisplayName("C-08: rollback do produtor nao deixa linha nem entrega")
class OutboxRollbackIT extends AbstractIT implements ApplicationContextAware {

    private ApplicationContext applicationContext;
    private AsyncDomainEventPublisher publisher;
    private OutboxEventRepository repository;
    private DeadLetterPublisher deadLetterPublisher;
    private MeterRegistry meterRegistry;
    private PlatformTransactionManager transactionManager;

    @DynamicPropertySource
    static void rabbitProperties(DynamicPropertyRegistry registry) {
        PlatformRabbitContainer.register(registry);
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
        deadLetterPublisher = applicationContext.getBean(DeadLetterPublisher.class);
        meterRegistry = applicationContext.getBean(MeterRegistry.class);
        transactionManager = applicationContext.getBean(PlatformTransactionManager.class);
        resetDatabase();
    }

    @Test
    @DisplayName("excecao depois de publish desfaz a linha e o relay nao chama o sink")
    void rollbackRemovesRowAndSkipsSink() {
        OutboundEvent event = OutboxProbeFixture.event(FIXTURE_COMPANY, "probe-" + UUID.randomUUID());

        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            publisher.publish(event);
            throw new IllegalStateException("producer failed after publish");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM domain_event_outbox WHERE id = ?", Integer.class, event.id())).isZero();

        EventSink sink = mock(EventSink.class);
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                new OutboxRelayService(repository, sink, deadLetterPublisher, meterRegistry,
                        50, 5, 3_600_000L).relayBatch());
        verifyNoInteractions(sink);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM domain_event_outbox", Integer.class)).isZero();
    }
}
