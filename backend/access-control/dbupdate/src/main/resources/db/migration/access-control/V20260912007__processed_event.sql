-- E1 access-control: idempotency store for domain event consumers (A3/BE-39).
-- A duplicate delivery (same consumer + idempotency_key) is a no-op enforced by
-- the primary key and ON CONFLICT DO NOTHING.
CREATE TABLE IF NOT EXISTS processed_event (
    consumer VARCHAR(120) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    event_id UUID,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_processed_event PRIMARY KEY (consumer, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_processed_event_event_id ON processed_event (event_id);
