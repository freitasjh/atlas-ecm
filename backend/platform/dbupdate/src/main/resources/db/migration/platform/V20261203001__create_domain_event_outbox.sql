CREATE TABLE IF NOT EXISTS domain_event_outbox (
    id UUID NOT NULL,
    company_id UUID NOT NULL,
    event_type VARCHAR(120) NOT NULL,
    aggregate_type VARCHAR(80) NOT NULL,
    aggregate_id VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    payload_json JSONB NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    occurred_at TIMESTAMPTZ NOT NULL,
    delivered_at TIMESTAMPTZ NULL,
    last_error VARCHAR(500) NULL,
    CONSTRAINT pk_domain_event_outbox PRIMARY KEY (id),
    CONSTRAINT uq_domain_event_outbox_company_idem UNIQUE (company_id, idempotency_key),
    CONSTRAINT ck_domain_event_outbox_status CHECK (status IN ('PENDING', 'DELIVERED', 'DEAD'))
);

CREATE INDEX IF NOT EXISTS idx_domain_event_outbox_claim
    ON domain_event_outbox (status, next_attempt_at, created_at);
