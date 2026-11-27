package br.com.fusionlf.ecm.platform.impl.repository;

import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import br.com.fusionlf.ecm.platform.impl.entity.OutboxEventEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Repository
public class OutboxEventRepository {

    private static final String INSERT_SQL =
            "INSERT INTO domain_event_outbox (id, company_id, event_type, aggregate_type, aggregate_id, "
                    + "idempotency_key, payload_json, status, attempts, next_attempt_at, created_at, occurred_at) "
                    + "VALUES (:id, :companyId, :eventType, :aggregateType, :aggregateId, :idempotencyKey, "
                    + "CAST(:payloadJson AS jsonb), 'PENDING', 0, now(), now(), :occurredAt) "
                    + "ON CONFLICT (company_id, idempotency_key) DO NOTHING";

    private static final String CLAIM_SQL =
            "SELECT * FROM domain_event_outbox "
                    + "WHERE status = 'PENDING' AND next_attempt_at <= now() "
                    + "ORDER BY next_attempt_at, created_at "
                    + "LIMIT :batch FOR UPDATE SKIP LOCKED";

    private final EntityManager entityManager;

    public OutboxEventRepository(EntityManager entityManager) {
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager must not be null");
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int insertIfAbsent(OutboundEvent event) {
        return entityManager.createNativeQuery(INSERT_SQL)
                .setParameter("id", event.id())
                .setParameter("companyId", event.companyId())
                .setParameter("eventType", event.eventType())
                .setParameter("aggregateType", event.aggregateType())
                .setParameter("aggregateId", event.aggregateId())
                .setParameter("idempotencyKey", event.idempotencyKey())
                .setParameter("payloadJson", event.payloadJson())
                .setParameter("occurredAt", event.occurredAt())
                .executeUpdate();
    }

    @SuppressWarnings("unchecked")
    @Transactional(propagation = Propagation.REQUIRED)
    public List<OutboxEventEntity> claim(int batch) {
        Query query = entityManager.createNativeQuery(CLAIM_SQL, OutboxEventEntity.class)
                .setParameter("batch", batch);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void markDelivered(UUID id, Instant deliveredAt) {
        entityManager.createNativeQuery(
                        "UPDATE domain_event_outbox SET status = 'DELIVERED', delivered_at = :deliveredAt "
                                + "WHERE id = :id AND status = 'PENDING'")
                .setParameter("id", id)
                .setParameter("deliveredAt", deliveredAt)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void markPendingWithBackoff(UUID id, int attempts, Instant nextAttemptAt, String lastError) {
        entityManager.createNativeQuery(
                        "UPDATE domain_event_outbox SET attempts = :attempts, next_attempt_at = :nextAttemptAt, "
                                + "last_error = :lastError WHERE id = :id AND status = 'PENDING'")
                .setParameter("id", id)
                .setParameter("attempts", attempts)
                .setParameter("nextAttemptAt", nextAttemptAt)
                .setParameter("lastError", lastError)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void markDead(UUID id, int attempts) {
        entityManager.createNativeQuery(
                        "UPDATE domain_event_outbox SET status = 'DEAD', attempts = :attempts "
                                + "WHERE id = :id AND status = 'PENDING'")
                .setParameter("id", id)
                .setParameter("attempts", attempts)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void markDeadLetterFailure(UUID id, int attempts, Instant nextAttemptAt, String lastError) {
        entityManager.createNativeQuery(
                        "UPDATE domain_event_outbox SET attempts = :attempts, next_attempt_at = :nextAttemptAt, "
                                + "last_error = :lastError WHERE id = :id AND status = 'PENDING'")
                .setParameter("id", id)
                .setParameter("attempts", attempts)
                .setParameter("nextAttemptAt", nextAttemptAt)
                .setParameter("lastError", lastError)
                .executeUpdate();
    }
}
