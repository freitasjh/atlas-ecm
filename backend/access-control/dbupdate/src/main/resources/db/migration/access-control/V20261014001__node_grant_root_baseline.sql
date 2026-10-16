-- M1 (ADR-024): the node_grant origin catalog admits the system-owned ROOT_BASELINE.
--
-- The provenance CHECK was created in V20260924001 with the closed catalog
-- (MANUAL, ROOT_SEEDER, LEGACY_SEED). PostgreSQL does not support
-- `ADD CONSTRAINT IF NOT EXISTS` for a CHECK, and the constraint already exists,
-- so the hardening is a DROP + ADD in the repo's established form (V20260924001).
-- Never edit the applied V20260924001: a migration already executed on a live
-- database must not be rewritten.
--
-- This migration MUST precede any write of ROOT_BASELINE (M2 convergence and the
-- runtime provisioner/seeder), otherwise the INSERT is rejected with SQLSTATE 23514.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'chk_node_grant_origin'
          AND conrelid = 'node_grant'::regclass
    ) THEN
        ALTER TABLE node_grant DROP CONSTRAINT chk_node_grant_origin;
    END IF;
END $$;

ALTER TABLE node_grant
    ADD CONSTRAINT chk_node_grant_origin CHECK (
        grant_origin IS NULL
        OR grant_origin IN ('MANUAL', 'ROOT_SEEDER', 'LEGACY_SEED', 'ROOT_BASELINE')
    );
