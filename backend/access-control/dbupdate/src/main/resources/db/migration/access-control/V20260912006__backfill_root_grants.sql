-- E1 access-control (BE-26 / SPEC 10.1): backfill root grants, 3 blocks + WARN.
-- Block 1: EVERYONE -> READ on every tenant root (basic member access).
-- Block 2: COMPANY_ADMIN -> MANAGE on the root (active memberships with the role).
-- Block 3: creator fallback (company.created_by = app_user.id -> ACTIVE company_user
-- of the same tenant) when no MANAGE exists. Block 3b: WARN tenants left with
-- READ only. Everything ON CONFLICT DO NOTHING (idempotent, re-runnable).

-- Block 1: EVERYONE -> READ on the root of every tenant
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_everyone, level, granted_by)
SELECT f.company_id, 'FOLDER', f.id, TRUE, 1, NULL
FROM folders f WHERE f.code = 'ROOT'
ON CONFLICT DO NOTHING;

-- Block 2: COMPANY_ADMIN -> MANAGE on the root (active memberships with the role)
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, level, granted_by)
SELECT f.company_id, 'FOLDER', f.id, cu.id, 4, NULL
FROM folders f
JOIN company_user cu ON cu.company_id = f.company_id AND cu.status = 'ACTIVE'
JOIN company_user_role cur ON cur.company_user_id = cu.id
JOIN role r ON r.id = cur.role_id AND r.code = 'COMPANY_ADMIN'
WHERE f.code = 'ROOT'
ON CONFLICT DO NOTHING;

-- Block 3: fallback - tenant without active COMPANY_ADMIN grants MANAGE to the
-- root creator (company.created_by = app_user.id -> ACTIVE company_user of the tenant)
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, level, granted_by)
SELECT f.company_id, 'FOLDER', f.id, cu.id, 4, NULL
FROM folders f
JOIN company c  ON c.id = f.company_id AND c.created_by IS NOT NULL
JOIN company_user cu ON cu.company_id = c.id
                    AND cu.user_id = c.created_by
                    AND cu.status = 'ACTIVE'
WHERE f.code = 'ROOT'
  AND NOT EXISTS (
      SELECT 1 FROM node_grant g
      WHERE g.company_id = f.company_id
        AND g.resource_type = 'FOLDER'
        AND g.resource_id = f.id
        AND g.level = 4
  )
ON CONFLICT DO NOTHING;

-- Block 3b: WARN for tenants with no active COMPANY_ADMIN and no resolvable creator.
-- Defined outcome: keep ONLY the EVERYONE->READ from block 1 (no MANAGE created).
DO $$
DECLARE r RECORD;
BEGIN
    FOR r IN
        SELECT f.company_id, f.id AS root_id
        FROM folders f
        WHERE f.code = 'ROOT'
          AND NOT EXISTS (
              SELECT 1 FROM node_grant g
              WHERE g.company_id = f.company_id
                AND g.resource_type = 'FOLDER'
                AND g.resource_id = f.id
                AND g.level = 4
          )
    LOOP
        RAISE WARNING 'acl_seed=NO_ADMIN company_id=% root_id=% - tenant sem COMPANY_ADMIN ativo e sem criador resolvivel; mantido EVERYONE->READ', r.company_id, r.root_id;
    END LOOP;
END $$;
