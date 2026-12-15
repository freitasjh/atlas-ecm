-- C-10 / ADR-001: create the append-only audit_event trail (go-forward, no backfill).
-- Flyway executes PostgreSQL migrations transactionally. Re-running this file is safe.
-- Immutability in two independent layers (ADR-001 §3.3): privilege REVOKE (42501) and
-- a BEFORE UPDATE/DELETE row trigger raising P0001. No BEFORE TRUNCATE trigger: the
-- IT DatabaseCleaner truncates as superuser between tests.
-- C-10 batch 2 correction (AU-006, review item 3): the app role is resolved
-- dynamically instead of naming atlas_ecm literally. In production the Flyway
-- user IS atlas_ecm (spring.datasource.username), so EXECUTE targets exactly the
-- same role as before. In Testcontainers the datasource user is the container
-- superuser postgres and atlas_ecm does not exist; naming it would make Flyway
-- fail. Revoking from the superuser is a no-op in PostgreSQL (superusers ignore
-- table privileges), so the IT still proves layer 1 through a real restricted
-- role created below, which is also the role production must use to write.
-- This file was never applied in production (discardable spike lineage), so editing
-- it here still lands as the first applied form of V20261217001.
CREATE TABLE IF NOT EXISTS audit_event (
    event_id UUID NOT NULL DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL,
    actor_user_id UUID,
    actor_company_user_id UUID,
    action VARCHAR(64) NOT NULL,
    resource_type VARCHAR(64) NOT NULL,
    resource_id UUID,
    outcome VARCHAR(16) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    correlation_id UUID NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    request_fingerprint CHAR(64) NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    client_ip INET,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    retention_until TIMESTAMPTZ NOT NULL DEFAULT (CURRENT_TIMESTAMP + INTERVAL '7 years'),
    CONSTRAINT pk_audit_event PRIMARY KEY (event_id),
    CONSTRAINT fk_audit_event_company FOREIGN KEY (company_id)
        REFERENCES company (id) ON DELETE RESTRICT,
    CONSTRAINT uq_audit_event_company_idempotency UNIQUE (company_id, idempotency_key),
    CONSTRAINT ck_audit_event_action CHECK (
        action ~ '^[A-Z][A-Z0-9_]{0,63}$'
    ),
    CONSTRAINT ck_audit_event_resource_type CHECK (
        resource_type ~ '^[A-Z][A-Z0-9_]{0,63}$'
    ),
    CONSTRAINT ck_audit_event_outcome CHECK (
        outcome IN ('SUCCESS', 'REJECTED', 'FAILED')
    ),
    CONSTRAINT ck_audit_event_idempotency_key CHECK (
        BTRIM(idempotency_key) <> ''
    ),
    CONSTRAINT ck_audit_event_request_fingerprint CHECK (
        request_fingerprint ~ '^[a-f0-9]{64}$'
    ),
    CONSTRAINT ck_audit_event_payload_hash CHECK (
        payload_hash ~ '^[a-f0-9]{64}$'
    ),
    CONSTRAINT ck_audit_event_details CHECK (
        jsonb_typeof(details) = 'object'
        AND NOT details ?| ARRAY[
            'email', 'name', 'path', 'password', 'secret', 'token', 'payload'
        ]
    ),
    CONSTRAINT ck_audit_event_retention_until CHECK (
        retention_until = occurred_at + INTERVAL '7 years'
    )
);

CREATE INDEX IF NOT EXISTS idx_audit_event_company_resource_occurred
    ON audit_event (company_id, resource_type, resource_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_event_company_actor_occurred
    ON audit_event (company_id, actor_company_user_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_event_company_occurred
    ON audit_event (company_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_event_retention_until
    ON audit_event (retention_until);

CREATE OR REPLACE FUNCTION audit_event_append_only() RETURNS trigger
    LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'audit_event is append-only'; END; $$;
CREATE TRIGGER trg_audit_event_append_only
    BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION audit_event_append_only();

-- <app_role> = current_user of the Flyway connection. Production runs Flyway as
-- atlas_ecm, so this resolves to the same role the frozen DDL names; in
-- Testcontainers it resolves to postgres (superuser: REVOKE is a no-op there, the
-- two append-only layers are then proven via the restricted role below and the
-- trigger). The restricted check role is created only when missing and always
-- receives exactly INSERT/SELECT, so the privilege layer keeps a real subject
-- in every environment instead of depending on a pre-provisioned atlas_ecm.
DO $$ BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'audit_event_writer') THEN
        CREATE ROLE audit_event_writer;
    END IF;
END $$;
DO $$ BEGIN
    EXECUTE format('REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM %I', current_user);
    EXECUTE format('GRANT INSERT, SELECT ON audit_event TO %I', current_user);
    REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM audit_event_writer;
    GRANT INSERT, SELECT ON audit_event TO audit_event_writer;
END $$;
