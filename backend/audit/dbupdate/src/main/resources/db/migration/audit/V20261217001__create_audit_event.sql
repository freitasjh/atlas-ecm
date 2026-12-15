-- C-10 / ADR-001: create the append-only audit_event trail (go-forward, no backfill).
-- Flyway executes PostgreSQL migrations transactionally and Flyway runs this
-- file exactly once, so re-running it is supported only as a manual repair
-- convenience (batch 2.1 made the trigger step idempotent with DROP TRIGGER
-- IF EXISTS before it; PG16 CREATE TRIGGER has no IF NOT EXISTS). No other
-- re-run guarantee is claimed.
-- Immutability in two layers (ADR-001 §3.3): privilege REVOKE (42501) and a
-- BEFORE UPDATE/DELETE row trigger raising P0001. No BEFORE TRUNCATE trigger:
-- the IT DatabaseCleaner truncates as superuser between tests.
-- HONEST SCOPE OF LAYER 1 (batch 2.1, after review + PG16 probes): layer 1
-- bites only for a NON-superuser subject the REVOKE/GRANT actually governs.
-- * Superusers bypass table privileges entirely: REVOKE from the owner
--   superuser is a no-op there (its ACL stays arxt), so in Testcontainers
--   (superuser postgres) layer 1 is proved only through the restricted
--   audit_event_writer role below, never through the migration user itself.
-- * The versioned on-prem deployment (docker/docker-compose.onprem.yml:
--   POSTGRES_USER=atlas, the postgres image superuser, also the Flyway/
--   datasource user) is likewise superuser today, so its immutability proof
--   is TRIGGER-ONLY until role separation exists (a non-superuser
--   migration/app role distinct from the bootstrap superuser). The same
--   holds for any deployment whose Flyway user is a superuser.
-- * When the migration user is a non-superuser table owner without
--   CREATEROLE (production atlas_ecm, application.properties:10), REVOKE
--   against that owner does bite with 42501 — but the owner can always
--   GRANT the privilege back to itself, so layer 1 is a speed bump for the
--   owner and the trigger remains the hard layer underneath it.
-- audit_event_writer is a NOLOGIN restricted role and an IT proof subject
-- (SET LOCAL ROLE): it is NOT a production writer. Production writes as the
-- datasource role (atlas_ecm), whose INSERT/SELECT surface is granted below.
-- C-10 batch 2 correction (AU-006, review item 3): the app role is resolved
-- dynamically instead of naming atlas_ecm literally. In production the Flyway
-- user IS atlas_ecm (spring.datasource.username), so EXECUTE targets exactly the
-- same role as before. In Testcontainers the datasource user is the container
-- superuser postgres and atlas_ecm does not exist; naming it would make Flyway
-- fail.
-- C-10 batch 2.1 correction: creating audit_event_writer needs CREATEROLE,
-- which production atlas_ecm does not have — unguarded, CREATE ROLE fails
-- with 42501 and Flyway aborts on first application. The creation below is
-- therefore guarded (WARNING + DBA provisioning when the role is missing);
-- the REVOKE/GRANT to the migration user is NOT guarded and runs always.
-- This file was never applied in production (discardable spike lineage; the
-- batch-2 form ran only in Testcontainers/spike), so editing it here still
-- lands as the first applied form of V20261217001.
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
DROP TRIGGER IF EXISTS trg_audit_event_append_only ON audit_event;
CREATE TRIGGER trg_audit_event_append_only
    BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION audit_event_append_only();

-- <app_role> = current_user of the Flyway connection. Production runs Flyway as
-- atlas_ecm, so this resolves to the same role the frozen DDL names; in
-- Testcontainers it resolves to postgres (superuser: REVOKE is a no-op there;
-- see the honest-scope header). audit_event_writer is created only when
-- missing and only when the migration user holds CREATEROLE — without it the
-- block below raises a WARNING and leaves the role to DBA provisioning,
-- instead of aborting the migration (batch 2.1). The grants on
-- audit_event_writer run only when the role exists (Testcontainers here,
-- DBA-provisioned elsewhere); the grants/revokes on current_user always run.
DO $$ BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'audit_event_writer') THEN
        BEGIN
            CREATE ROLE audit_event_writer;
        EXCEPTION WHEN insufficient_privilege THEN
            RAISE WARNING 'audit_event_writer not created: migration user % lacks CREATEROLE; provision the role as DBA (NOLOGIN, INSERT/SELECT on audit_event only)', current_user;
        END;
    END IF;
END $$;
DO $$ BEGIN
    EXECUTE format('REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM %I', current_user);
    EXECUTE format('GRANT INSERT, SELECT ON audit_event TO %I', current_user);
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'audit_event_writer') THEN
        REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM audit_event_writer;
        GRANT INSERT, SELECT ON audit_event TO audit_event_writer;
    END IF;
END $$;
