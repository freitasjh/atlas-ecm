package br.com.fusionlf.ecm.accesscontrol.impl.entity;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/**
 * Composite primary key of {@link ProcessedEventEntity}:
 * {@code (consumer, idempotency_key)}.
 */
public class ProcessedEventId implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String consumer;
    private String idempotencyKey;

    public ProcessedEventId() {
    }

    public ProcessedEventId(String consumer, String idempotencyKey) {
        this.consumer = consumer;
        this.idempotencyKey = idempotencyKey;
    }

    public String getConsumer() {
        return consumer;
    }

    public void setConsumer(String consumer) {
        this.consumer = consumer;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ProcessedEventId that)) {
            return false;
        }
        return Objects.equals(consumer, that.consumer)
                && Objects.equals(idempotencyKey, that.idempotencyKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(consumer, idempotencyKey);
    }
}
