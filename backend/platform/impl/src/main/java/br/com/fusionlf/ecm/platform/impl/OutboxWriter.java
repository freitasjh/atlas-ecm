package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.AsyncDomainEventPublisher;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import br.com.fusionlf.ecm.platform.impl.repository.OutboxEventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;

@Service
public class OutboxWriter implements AsyncDomainEventPublisher {

    public static final String ROWS_WRITTEN_METRIC = "outbox_rows_written";

    private final OutboxEventRepository repository;
    private final MeterRegistry meterRegistry;

    public OutboxWriter(OutboxEventRepository repository, MeterRegistry meterRegistry) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.meterRegistry = Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");
    }

    @Override
    public void publish(OutboundEvent event) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("outbox publish requires an active transaction");
        }
        if (event == null || event.companyId() == null) {
            throw new IllegalStateException("companyId is required for outbox publish");
        }
        if (repository.insertIfAbsent(event) > 0) {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        meterRegistry.counter(ROWS_WRITTEN_METRIC).increment();
                    }
                });
            } else {
                meterRegistry.counter(ROWS_WRITTEN_METRIC).increment();
            }
        }
    }
}
