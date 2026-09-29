package br.com.fusionlf.ecm.accesscontrol.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.ProcessedEventEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.ProcessedEventId;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Repository
public class ProcessedEventRepository extends AbstractRepository<ProcessedEventEntity, ProcessedEventId> {

    /**
     * Inserts the idempotency marker, ignoring duplicates. Returns 1 when the
     * event was newly marked, 0 when it had already been processed (no-op).
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public int insertIfAbsent(String consumer, String idempotencyKey, UUID eventId) {
        return entityManager.createNativeQuery(
                        "INSERT INTO processed_event (consumer, idempotency_key, event_id, processed_at) "
                                + "VALUES (:consumer, :idempotencyKey, :eventId, NOW()) "
                                + "ON CONFLICT (consumer, idempotency_key) DO NOTHING")
                .setParameter("consumer", consumer)
                .setParameter("idempotencyKey", idempotencyKey)
                .setParameter("eventId", eventId)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByConsumerAndKey(String consumer, String idempotencyKey) {
        Long count = entityManager.createQuery(
                        "SELECT COUNT(p) FROM ProcessedEventEntity p "
                                + "WHERE p.consumer = :consumer AND p.idempotencyKey = :idempotencyKey",
                        Long.class)
                .setParameter("consumer", consumer)
                .setParameter("idempotencyKey", idempotencyKey)
                .getSingleResult();
        return count != null && count > 0;
    }
}
