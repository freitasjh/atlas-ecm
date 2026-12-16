-- C-11 / ADR-001 (RT-001): retention schema — 3 tables + 2 guarded functions + tripé grants.
-- Flyway runs PostgreSQL migrations in a single transaction, so this file applies atomically
-- (precedent V20261217001). IF NOT EXISTS on tables/indexes is a manual-repair convenience only;
-- no other re-run guarantee is claimed.
-- HONEST SCOPE: this migration does NOT deliver a purge-ready function in a role-separated world.
-- The functions are born owned by the Flyway user; the mandatory DBA deploy step (runbook
-- docs/onprem.md §14, RT-011) must CREATE ROLE purge_dba/retention_job when absent, GRANT
-- DELETE, UPDATE ON audit_event TO purge_dba, and ALTER FUNCTION ... OWNER TO purge_dba.
-- Failure mode when that step is omitted: owner = atlas_ecm under the REVOKE on audit_event
-- => calls fail with 42501 from inside the SECURITY DEFINER body => the run is recorded FAILED
-- and purge is DENIED, never opened (SPEC §5.3). In the current superuser world (Testcontainers /
-- on-prem atlas superuser) the owner is the superuser by accident of environment and it works.
-- No data UPDATE/backfill/seed lands here: retention_policy starts EMPTY (fail-closed — nothing is
-- eligible until a GLOBAL/TENANT policy row exists; the audit function falls back to the 7y floor).
-- No roles are created by this migration (SPEC §5.3: retention_job is DBA-provisioned; guarded
-- grants below only fire when the role already exists).
CREATE TABLE IF NOT EXISTS retention_policy (
    policy_id UUID NOT NULL DEFAULT gen_random_uuid(),
    company_id UUID,
    document_type_id UUID,
    scope VARCHAR(16) NOT NULL,
    retention_interval INTERVAL NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT true,
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT pk_retention_policy PRIMARY KEY (policy_id),
    CONSTRAINT fk_retention_policy_company FOREIGN KEY (company_id)
        REFERENCES company (id) ON DELETE RESTRICT,
    CONSTRAINT ck_retention_policy_scope CHECK (
        scope IN ('GLOBAL', 'TENANT', 'TYPE')
    ),
    CONSTRAINT ck_retention_policy_scope_shape CHECK (
        (scope = 'GLOBAL' AND company_id IS NULL AND document_type_id IS NULL)
        OR (scope = 'TENANT' AND company_id IS NOT NULL AND document_type_id IS NULL)
        OR (scope = 'TYPE' AND company_id IS NOT NULL AND document_type_id IS NOT NULL)
    ),
    CONSTRAINT ck_retention_policy_interval CHECK (
        retention_interval > INTERVAL '0'
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_retention_policy_scope
    ON retention_policy (scope, company_id, document_type_id) NULLS NOT DISTINCT;
CREATE INDEX IF NOT EXISTS idx_retention_policy_lookup
    ON retention_policy (company_id, document_type_id, scope);

CREATE TABLE IF NOT EXISTS legal_hold (
    hold_id UUID NOT NULL DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL,
    resource_type VARCHAR(64),
    resource_id UUID,
    document_type_id UUID,
    reason TEXT NOT NULL,
    placed_by UUID NOT NULL,
    placed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ,
    released_at TIMESTAMPTZ,
    released_by UUID,
    CONSTRAINT pk_legal_hold PRIMARY KEY (hold_id),
    CONSTRAINT fk_legal_hold_company FOREIGN KEY (company_id)
        REFERENCES company (id) ON DELETE RESTRICT,
    CONSTRAINT ck_legal_hold_reason CHECK (
        BTRIM(reason) <> ''
    )
);

CREATE INDEX IF NOT EXISTS idx_legal_hold_company_resource
    ON legal_hold (company_id, resource_type, resource_id);
CREATE INDEX IF NOT EXISTS idx_legal_hold_active
    ON legal_hold (company_id) WHERE released_at IS NULL;

CREATE TABLE IF NOT EXISTS retention_purge_run (
    run_id UUID NOT NULL DEFAULT gen_random_uuid(),
    company_id UUID,
    dry_run BOOLEAN NOT NULL DEFAULT true,
    status VARCHAR(16) NOT NULL,
    requested_by UUID,
    approved_by UUID,
    confirmation_hash CHAR(64),
    counts JSONB NOT NULL DEFAULT '{}'::jsonb,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at TIMESTAMPTZ,
    CONSTRAINT pk_retention_purge_run PRIMARY KEY (run_id),
    CONSTRAINT fk_retention_purge_run_company FOREIGN KEY (company_id)
        REFERENCES company (id) ON DELETE RESTRICT,
    CONSTRAINT ck_retention_purge_run_status CHECK (
        status IN ('RUNNING', 'COMPLETED', 'FAILED', 'REJECTED')
    ),
    CONSTRAINT ck_retention_purge_run_confirmation_hash CHECK (
        confirmation_hash IS NULL OR confirmation_hash ~ '^[0-9a-f]{64}$'
    ),
    CONSTRAINT ck_retention_purge_run_counts CHECK (
        jsonb_typeof(counts) = 'object'
    )
);

CREATE INDEX IF NOT EXISTS idx_retention_purge_run_started_at
    ON retention_purge_run (started_at DESC);

-- Guarded batch DELETE (B2/B3, ADR §3.2 verbatim predicate): statement 1 materializes eligible ids
-- (floor retention_until + resolved TENANT>GLOBAL interval, else 7y floor + no active hold;
-- TYPE scope never applies to trail rows), statement 2 deletes. No row lock, no DELETE USING/CTE.
CREATE OR REPLACE FUNCTION purge_audit_event_batch(p_batch_limit int, p_company_id uuid DEFAULT NULL)
    RETURNS bigint
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
DECLARE
    v_ids uuid[];
BEGIN
    SELECT array_agg(event_id) INTO v_ids FROM (
        SELECT e.event_id FROM audit_event e
        WHERE e.retention_until <= clock_timestamp()
          AND e.occurred_at + COALESCE(
                (SELECT p.retention_interval FROM retention_policy p
                  WHERE p.enabled
                    AND ((p.scope = 'TENANT' AND p.company_id = e.company_id)
                      OR (p.scope = 'GLOBAL' AND p.company_id IS NULL))
                  ORDER BY CASE p.scope WHEN 'TENANT' THEN 0 ELSE 1 END
                  LIMIT 1),
                INTERVAL '7 years') <= clock_timestamp()
          AND (p_company_id IS NULL OR e.company_id = p_company_id)
          AND NOT EXISTS (SELECT 1 FROM legal_hold h
                  WHERE h.company_id = e.company_id
                    AND h.released_at IS NULL
                    AND (h.expires_at IS NULL OR h.expires_at > clock_timestamp())
                    AND ((h.resource_type = 'AUDIT_EVENT' AND h.resource_id = e.event_id)
                      OR (h.document_type_id IS NULL AND h.resource_type IS NULL AND h.resource_id IS NULL)))
        ORDER BY e.retention_until, e.event_id LIMIT p_batch_limit
    ) s;
    DELETE FROM audit_event WHERE event_id = ANY(v_ids);
    RETURN COALESCE(cardinality(v_ids), 0);
END;
$$;

-- Guarded batch UPDATE (same B2/B3 two-statement form): nulls client_ip for the subject actor only.
-- Usage semantics (window-only, subject predicate) and erasure consumption belong to ADR-002;
-- SPEC §5.5 freezes no retention/hold gate on this function.
CREATE OR REPLACE FUNCTION erase_audit_client_ip_batch(p_actor_user_id uuid, p_actor_company_user_ids uuid[], p_batch_limit int)
    RETURNS bigint
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
DECLARE
    v_ids uuid[];
BEGIN
    SELECT array_agg(event_id) INTO v_ids FROM (
        SELECT e.event_id FROM audit_event e
        WHERE e.client_ip IS NOT NULL
          AND (e.actor_user_id = p_actor_user_id OR e.actor_company_user_id = ANY(p_actor_company_user_ids))
        ORDER BY e.occurred_at, e.event_id LIMIT p_batch_limit
    ) s;
    UPDATE audit_event SET client_ip = NULL WHERE event_id = ANY(v_ids);
    RETURN COALESCE(cardinality(v_ids), 0);
END;
$$;

-- Tripé skeleton (SPEC §5.3): PUBLIC loses EXECUTE on both; the migration current_user keeps it
-- (dynamic, precedent V20261217001:129-130); retention_job receives it only when the DBA already
-- provisioned the role (never created here, never aborts Flyway).
REVOKE ALL ON FUNCTION purge_audit_event_batch(int, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION erase_audit_client_ip_batch(uuid, uuid[], int) FROM PUBLIC;

DO $$ BEGIN
    EXECUTE format('GRANT EXECUTE ON FUNCTION purge_audit_event_batch(int, uuid) TO %I', current_user);
    EXECUTE format('GRANT EXECUTE ON FUNCTION erase_audit_client_ip_batch(uuid, uuid[], int) TO %I', current_user);
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'retention_job') THEN
        GRANT EXECUTE ON FUNCTION purge_audit_event_batch(int, uuid) TO retention_job;
        GRANT EXECUTE ON FUNCTION erase_audit_client_ip_batch(uuid, uuid[], int) TO retention_job;
    END IF;
END $$;

-- App roles must not create objects in public (search_path hardening, SPEC §5.3). Guarded: without
-- schema ownership the REVOKE raises insufficient_privilege — warn loudly, never abort the migration.
DO $$ BEGIN
    BEGIN
        REVOKE CREATE ON SCHEMA public FROM PUBLIC;
    EXCEPTION WHEN insufficient_privilege THEN
        RAISE WARNING 'REVOKE CREATE ON SCHEMA public FROM PUBLIC skipped: migration user % is not the schema owner; DBA must deny CREATE to application roles', current_user;
    END;
END $$;
