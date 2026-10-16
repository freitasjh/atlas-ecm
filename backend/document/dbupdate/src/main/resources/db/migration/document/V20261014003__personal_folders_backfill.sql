-- M3 (ADR-022 rev.3 / RF-08) — backfill "Meus Documentos" for every ACTIVE membership.
--
-- Why this migration exists
-- ------------------------
-- A personal folder ("Meus Documentos") is materialised per ACTIVE membership by the runtime event
-- listener (BE-08). Memberships that already existed when the feature landed have no such row, so
-- they would have a Drive without their area until the next membership event — which may never come.
-- This migration repairs that data: one personal folder + one owner grant for every ACTIVE
-- membership, plus a convergence check that fails closed naming the tenant.
--
-- Shape (agrees with the runtime provisioner and with V20260928001)
-- -----------------------------------------------------------------
--   * folder: parent = the tenant root, code = 'CUSTOM', owner_company_user_id = the membership,
--     inherit_permissions = FALSE (the corporate tree never reaches inside the area).
--   * name: 'Meus Documentos · ' || membership id — unique per (company, parent=root), the
--     derivation the runtime uses (SPEC G8), so uq_folders_company_parent_name holds.
--   * grant: the owner's MANAGE, grant_origin = NULL (the runtime shape of ensureCreatorManage,
--     SPEC §12.5) — never ROOT_SEEDER/PERSONAL_FOLDER_SEEDER, which M1 does not admit.
--
-- Idempotent: the folder insert is scoped to memberships with no personal folder yet, the grant
-- insert is ON CONFLICT DO NOTHING, and the path fix-up only touches the placeholder '/pending/'.
-- Re-running is a no-op (the convergence check stays green).

-- 1. One personal folder per ACTIVE membership that has none. The JOIN on the root drops a tenant
--    with no root; that case is caught by the convergence check below, naming the tenant.
INSERT INTO folders (company_id, parent_id, code, name, path, depth, owner_company_user_id,
                     inherit_permissions)
SELECT cu.company_id, r.id, 'CUSTOM', 'Meus Documentos · ' || cu.id, '/pending/', 1, cu.id, FALSE
FROM company_user cu
JOIN folders r ON r.company_id = cu.company_id AND r.code = 'ROOT'
WHERE cu.status = 'ACTIVE'
  AND NOT EXISTS (
      SELECT 1 FROM folders f
      WHERE f.company_id = cu.company_id
        AND f.owner_company_user_id = cu.id
  );

-- 2. Canonical path '/<rootPath>/<folderId>/' for the folders just created (id is DB-generated).
UPDATE folders f
SET path = r.path || f.id || '/', updated_at = CURRENT_TIMESTAMP
FROM folders r
WHERE f.owner_company_user_id IS NOT NULL
  AND f.path = '/pending/'
  AND r.id = f.parent_id
  AND r.code = 'ROOT';

-- 3. The single owner MANAGE grant (origin NULL, the runtime shape), idempotent.
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, subject_everyone,
                        level, granted_by, grant_origin)
SELECT f.company_id, 'FOLDER', f.id, f.owner_company_user_id, FALSE, 4, NULL, NULL
FROM folders f
WHERE f.owner_company_user_id IS NOT NULL
ON CONFLICT (resource_type, resource_id, subject_user_id)
    WHERE subject_user_id IS NOT NULL DO NOTHING;

-- 4. Convergence contract — every ACTIVE membership must end with exactly one personal folder and
--    its owner grant. Fails closed, naming the tenant, so a half-backfilled database never passes CI
--    (mirrors V20260927001). A tenant with no root is caught here too (zero folders).
DO $converge$
DECLARE
    offender RECORD;
BEGIN
    FOR offender IN
        SELECT cu.company_id, c.slug, cu.id AS company_user_id, COUNT(f.id) AS personal_count
        FROM company_user cu
        JOIN company c ON c.id = cu.company_id
        LEFT JOIN folders f
               ON f.company_id = cu.company_id
              AND f.owner_company_user_id = cu.id
        WHERE cu.status = 'ACTIVE'
        GROUP BY cu.company_id, c.slug, cu.id
        HAVING COUNT(f.id) <> 1
        LIMIT 50
    LOOP
        RAISE EXCEPTION
            'PERSONAL_FOLDER_BACKFILL_FAILED: company % (%) has an ACTIVE membership % without exactly one personal folder (found %)',
            offender.slug, offender.company_id, offender.company_user_id, offender.personal_count;
    END LOOP;

    IF EXISTS (
        SELECT 1
        FROM folders f
        WHERE f.owner_company_user_id IS NOT NULL
          AND NOT EXISTS (
              SELECT 1 FROM node_grant g
              WHERE g.company_id = f.company_id
                AND g.resource_type = 'FOLDER'
                AND g.resource_id = f.id
                AND g.subject_user_id = f.owner_company_user_id
                AND g.level = 4
                AND g.subject_everyone = FALSE
          )
    ) THEN
        RAISE EXCEPTION
            'PERSONAL_FOLDER_BACKFILL_FAILED: a personal folder is missing its owner MANAGE grant';
    END IF;
END
$converge$;
