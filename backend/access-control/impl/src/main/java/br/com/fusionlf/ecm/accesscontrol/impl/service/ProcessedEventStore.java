package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.impl.repository.ProcessedEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Idempotency gate for event consumers (A3/BE-39). A consumer calls
 * {@link #markProcessed}; {@code true} means "first delivery, do the work",
 * {@code false} means "duplicate, skip".
 */
@Service
public class ProcessedEventStore {

    private final ProcessedEventRepository repository;

    public ProcessedEventStore(ProcessedEventRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public boolean markProcessed(String consumer, String idempotencyKey, UUID eventId) {
        if (consumer == null || consumer.isBlank() || idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("consumer and idempotencyKey are required");
        }
        return repository.insertIfAbsent(consumer, idempotencyKey, eventId) > 0;
    }

    /**
     * Idempotent "mark then act" helper: marks the event as processed and, only
     * on the first delivery, runs {@code action}.
     *
     * <p><b>Same-transaction semantics by design.</b> The marking row and the
     * {@code action} share the enclosing {@link Propagation#REQUIRED} transaction
     * (this method joins or starts one; {@link #markProcessed} participates in
     * it). If {@code action} throws, the marking is rolled back together with the
     * work, so a retry re-processes the event instead of being silently skipped.
     * Conversely, a successful return means both the mark and the effect are
     * committed atomically.</p>
     *
     * @return {@code true} when this was the first delivery and {@code action}
     *         ran; {@code false} when the event had already been processed.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public boolean processOnce(String consumer, String idempotencyKey, UUID eventId, Runnable action) {
        if (!markProcessed(consumer, idempotencyKey, eventId)) {
            return false;
        }
        action.run();
        return true;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean isProcessed(String consumer, String idempotencyKey) {
        return repository.existsByConsumerAndKey(consumer, idempotencyKey);
    }
}
