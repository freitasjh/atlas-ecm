-- B2.2 ACL-REV: remove only legacy seed grants proven by the captured manifest.
-- Capture is performed before deletion, either by the lifecycle service or by
-- this migration for the known historical root backfill.
-- A manifest row is durable evidence and deliberately has no FK to node_grant.
-- Flyway executes this migration transactionally; locks serialize the preflight,
-- capture, delete, and state transition with concurrent ACL writes.
SET LOCAL lock_timeout = '10s';
LOCK TABLE node_grant IN SHARE ROW EXCLUSIVE MODE;
LOCK TABLE node_grant_seed_manifest IN SHARE ROW EXCLUSIVE MODE;

-- Capture the only known historical seed class before any delete. Origin and
-- tenant must be explicit; the known source migration is the proof. Existing
-- CONFLICT/AMBIGUOUS/restored manifest rows are never overwritten.
INSERT INTO node_grant_seed_manifest (
    grant_id, company_id, resource_type, resource_id, subject_everyone,
    level, source_migration, state, created_at, captured_at, restored_at
)
SELECT g.id, g.company_id, g.resource_type, g.resource_id, g.subject_everyone,
       g.level, 'V20260912006__backfill_root_grants.sql', 'CAPTURED',
       CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL
FROM node_grant g
JOIN folders root
  ON root.id = g.resource_id
 AND root.company_id = g.company_id
 AND root.code = 'ROOT'
WHERE g.resource_type = 'FOLDER'
  AND g.grant_origin = 'LEGACY_SEED'
  AND g.subject_everyone = TRUE
ON CONFLICT (grant_id) DO NOTHING;

-- AMBIGUOUS evidence blocks the whole transaction before any delete.
DO $$
DECLARE
    tenant_id UUID;
    ambiguous_count BIGINT;
BEGIN
    FOR tenant_id IN
        SELECT DISTINCT m.company_id
        FROM node_grant_seed_manifest m
    LOOP
        SELECT COUNT(*)
        INTO ambiguous_count
        FROM node_grant_seed_manifest m
        WHERE m.company_id = tenant_id
          AND m.state = 'AMBIGUOUS';

        IF ambiguous_count > 0 THEN
            RAISE EXCEPTION
                'ACL_REV_PREFLIGHT_FAILED: AMBIGUOUS manifest evidence in company %', tenant_id;
        END IF;
    END LOOP;
END
$$;

-- The DELETE is keyed by both manifest grant_id and manifest company_id.
-- MANUAL, ROOT_SEEDER, null-origin, ambiguous, missing, and non-EVERYONE rows
-- are excluded. No broad subject_everyone delete is permitted.
WITH deleted AS (
    DELETE FROM node_grant g
    USING node_grant_seed_manifest m
    WHERE g.company_id = m.company_id
      AND g.id = m.grant_id
      AND m.state = 'CAPTURED'
      AND m.source_migration IS NOT NULL
      AND BTRIM(m.source_migration) <> ''
      AND m.captured_at IS NOT NULL
      AND g.grant_origin = 'LEGACY_SEED'
      AND g.subject_everyone = TRUE
      AND g.subject_everyone = m.subject_everyone
      AND g.resource_type = m.resource_type
      AND g.resource_id = m.resource_id
      AND g.level = m.level
    RETURNING g.company_id, g.id
)
UPDATE node_grant_seed_manifest m
SET state = 'REVOKED'
FROM deleted
WHERE m.company_id = deleted.company_id
  AND m.grant_id = deleted.id
  AND m.state = 'CAPTURED';
