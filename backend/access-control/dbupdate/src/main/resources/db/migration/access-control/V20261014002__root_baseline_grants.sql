-- M2 (ADR-024): converge the tenant root baseline (EVERYONE -> WRITE, ROOT_BASELINE).
--
-- The product requires every member to read/navigate the tenant root and create a
-- folder in it, WITHOUT exposing the corporate content. The mechanism is a
-- system-owned EVERYONE grant evaluated node-local (the root alone), so the
-- baseline is a plain node_grant row with grant_origin = 'ROOT_BASELINE'.
--
-- Existing tenants may carry an EVERYONE row on the root from the historical
-- backfill V20260912006 (level 1 READ, grant_origin NULL — not removed by
-- V20260924004, which only deletes LEGACY_SEED). That row must be NORMALISED, not
-- skipped: `ON CONFLICT DO NOTHING` would leave a propagant READ on the root and
-- violate ADR-024 (baseline must never propagate). uq_node_grant_everyone admits at
-- most one EVERYONE row per resource, so the upsert is deterministic.
--
-- Governance / G10: normalising a live row is a declared data change, so it is
-- logged (RAISE NOTICE) before the upsert runs.
--
-- Idempotent: re-running updates the same row to the same values (no-op observed),
-- inserts nothing when already present, and the convergence check stays green.

-- 1. Log the normalisation of any pre-existing EVERYONE row on a root that is not
--    already the canonical baseline (different level or different origin).
DO $normalise_log$
DECLARE
    r RECORD;
BEGIN
    FOR r IN
        SELECT g.company_id, g.resource_id, g.level, g.grant_origin
        FROM node_grant g
        JOIN folders f
          ON f.id = g.resource_id
         AND f.company_id = g.company_id
         AND f.code = 'ROOT'
        WHERE g.resource_type = 'FOLDER'
          AND g.subject_everyone = TRUE
          AND (g.grant_origin IS DISTINCT FROM 'ROOT_BASELINE' OR g.level <> 2)
    LOOP
        RAISE NOTICE
            'acl_root_baseline_normalised company_id=% root_id=% previous_level=% previous_origin=% -> level=2 origin=ROOT_BASELINE',
            r.company_id, r.resource_id, r.level, r.grant_origin;
    END LOOP;
END
$normalise_log$;

-- 2. Upsert the baseline for every tenant root: respect uq_node_grant_everyone,
--    promote any pre-existing EVERYONE row to the canonical baseline.
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_everyone,
                        level, granted_by, grant_origin)
SELECT f.company_id, 'FOLDER', f.id, TRUE, 2, NULL, 'ROOT_BASELINE'
FROM folders f
WHERE f.code = 'ROOT'
ON CONFLICT (resource_type, resource_id) WHERE subject_everyone
DO UPDATE SET level = 2,
              granted_by = NULL,
              grant_origin = 'ROOT_BASELINE',
              updated_at = CURRENT_TIMESTAMP;

-- 3. Convergence contract: every root must end with exactly the canonical baseline.
--    Fails closed, naming the tenant, so a half-converged database never passes CI
--    (mirrors V20260927001). A root that is missing the baseline is a broken tenant,
--    not a warning.
DO $converge$
DECLARE
    missing RECORD;
BEGIN
    FOR missing IN
        SELECT f.company_id
        FROM folders f
        WHERE f.code = 'ROOT'
          AND NOT EXISTS (
              SELECT 1
              FROM node_grant g
              WHERE g.company_id = f.company_id
                AND g.resource_type = 'FOLDER'
                AND g.resource_id = f.id
                AND g.subject_everyone = TRUE
                AND g.level = 2
                AND g.grant_origin = 'ROOT_BASELINE'
          )
    LOOP
        RAISE EXCEPTION
            'ROOT_BASELINE_CONVERGENCE_FAILED: tenant % has a root without the ROOT_BASELINE grant',
            missing.company_id;
    END LOOP;
END
$converge$;
