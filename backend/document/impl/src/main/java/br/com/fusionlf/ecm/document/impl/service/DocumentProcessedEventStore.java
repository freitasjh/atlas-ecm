package br.com.fusionlf.ecm.document.impl.service;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Idempotency gate for the {@code document} event consumers (BE-08).
 *
 * <p>It writes the same shared {@code processed_event} table used by the {@code access-control}
 * consumers ({@code V20260912007}), but owns its own access here on purpose: {@code document/impl}
 * must not import {@code access-control/impl} (ADR-022 boundary), so the table is the contract and
 * the marker is written directly and conflict-safely. A duplicate delivery (same consumer + key) is
 * a no-op enforced by the primary key.</p>
 *
 * <p>{@link #processOnce} is same-transaction by design: the marker and the action share the
 * enclosing transaction, so a provisioning failure rolls the marker back with the work and a retry
 * re-processes the event instead of being silently skipped.</p>
 */
@Service
public class DocumentProcessedEventStore {

    private final EntityManager entityManager;

    public DocumentProcessedEventStore(EntityManager entityManager) {
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager must not be null");
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public boolean processOnce(String consumer, String idempotencyKey, UUID eventId, Runnable action) {
        if (consumer == null || consumer.isBlank() || idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("consumer and idempotencyKey are required");
        }
        int inserted = entityManager.createNativeQuery(
                        "INSERT INTO processed_event (consumer, idempotency_key, event_id, processed_at) "
                                + "VALUES (:consumer, :idempotencyKey, :eventId, NOW()) "
                                + "ON CONFLICT (consumer, idempotency_key) DO NOTHING")
                .setParameter("consumer", consumer)
                .setParameter("idempotencyKey", idempotencyKey)
                .setParameter("eventId", eventId)
                .executeUpdate();
        if (inserted == 0) {
            return false;
        }
        action.run();
        return true;
    }
}
