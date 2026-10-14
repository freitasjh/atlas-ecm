-- SPEC B — durable audit of the global-block cascade (`IDENTITY_GLOBAL_BLOCK`).
--
-- What this migration does
-- ------------------------
-- Creates `identity_global_block_audit`: one append-only row per effectively transitioned
-- membership, identifying the user, the tenant (`company_id`) and the producer (`origin`:
-- `RUNTIME` for a live platform decision via `UserService.blockGlobal`, `BACKFILL` for the
-- historical convergence via `GlobalBlockBackfillService`). `acted_by` is the platform actor
-- for runtime rows and NULL for backfill rows — a convergence has no human behind it, and a
-- guessed actor would be fabricated provenance.
--
-- WHY A TABLE AND NOT JUST A DOMAIN EVENT
-- ---------------------------------------
-- The event (`IdentityGlobalBlock`, identity/api) is a transient signal with no consumer in
-- scope; the audit row is the durable proof an auditor queries. Both are written in the same
-- transaction as the suspension, so a committed cascade always has its audit and a rolled
-- back one never does. Rows are never updated and never deleted by the application
-- (append-only); user deletion cascades (the membership rows cascade the same way),
-- company deletion is RESTRICT like the ACL audit tables.
--
-- Idempotent: `CREATE TABLE IF NOT EXISTS` + `CREATE INDEX IF NOT EXISTS`.

CREATE TABLE IF NOT EXISTS identity_global_block_audit (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE RESTRICT,
    action VARCHAR(32) NOT NULL CHECK (action = 'IDENTITY_GLOBAL_BLOCK'),
    origin VARCHAR(16) NOT NULL CHECK (origin IN ('RUNTIME', 'BACKFILL')),
    acted_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_identity_global_block_audit_user
    ON identity_global_block_audit (user_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_identity_global_block_audit_company
    ON identity_global_block_audit (company_id, occurred_at DESC);
