-- BE-01 (bug acl-seed-tenant-no-root): convergence of the physical tenant root.
--
-- Why this migration exists
-- ------------------------
-- The root backfills live in V20260910005 and V20260910006, which run BEFORE
-- V20260911001__seed_demo_tenant.sql (higher version => applied later). A
-- backfill only reaches the companies that existed when it ran, so any tenant
-- seeded afterwards ('atlas-demo') never got folders.code='ROOT' and its Drive
-- answered 503 ROOT_REPAIR_REQUIRED forever. Version-order games are not a fix
-- (fragile, and the next seed repeats the class); convergence is.
--
-- Guarantees
-- ----------
--   * Idempotent: re-running is a no-op (temp set is empty, ON CONFLICT DO NOTHING,
--     and the UPDATEs are no-ops on already-closed roots).
--   * Tenant-scoped: the whole migration works from a snapshot of the companies
--     that have NO root. Tenants that already have a root are never inserted,
--     never re-closed and never granted — this migration cannot heal a root the
--     product is expected to repair by hand (root immutability, RootClosed).
--   * Audited origin: the MANAGE grant it creates is marked
--     grant_origin='ROOT_SEEDER' (never MANUAL) and granted_by = the subject's
--     app_user.id, the same provenance the runtime seeder writes.
--
-- Companion decisions: BE-04 provisions the root in the tenant creation service
-- (no new tenant is born without one) and BE-02 fails the build when a company
-- has no root. Neither alone is enough: this migration is what repairs the
-- existing data, and it is safe to re-run.

CREATE TEMP TABLE tenant_root_convergence ON COMMIT DROP AS
SELECT c.id AS company_id
FROM company c
WHERE NOT EXISTS (
    SELECT 1 FROM folders f WHERE f.company_id = c.id AND f.code = 'ROOT'
);

-- 1. One closed root for every company that has none (tenant-scoped, conflict-safe).
INSERT INTO folders (company_id, parent_id, code, name, path, depth, inherit_permissions)
SELECT c.id, NULL, 'ROOT', 'Raiz', '/', 0, FALSE
FROM company c
JOIN tenant_root_convergence t ON t.company_id = c.id
ON CONFLICT (company_id) WHERE code = 'ROOT' DO NOTHING;

-- 2. Canonical path '/<rootId>/' for the roots just created (id is DB-generated).
UPDATE folders f
SET path = '/' || f.id || '/', updated_at = CURRENT_TIMESTAMP
FROM tenant_root_convergence t
WHERE t.company_id = f.company_id
  AND f.code = 'ROOT'
  AND f.path <> '/' || f.id || '/';

-- 3. Root MANAGE for the active tenant administrators of the converged tenants, so
--    the root is usable and not merely present. Tenants with no active
--    COMPANY_ADMIN stay fail-closed by design (no subject to grant to).
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id,
                        subject_everyone, level, granted_by, grant_origin)
SELECT f.company_id, 'FOLDER', f.id, cu.id, FALSE, 4, u.id, 'ROOT_SEEDER'
FROM folders f
JOIN tenant_root_convergence t ON t.company_id = f.company_id
JOIN company_user cu ON cu.company_id = f.company_id AND cu.status = 'ACTIVE'
JOIN app_user u ON u.id = cu.user_id AND u.status = 'ACTIVE'
JOIN company_user_role cur ON cur.company_user_id = cu.id
JOIN role r ON r.id = cur.role_id AND r.code = 'COMPANY_ADMIN'
WHERE f.code = 'ROOT'
ON CONFLICT (resource_type, resource_id, subject_user_id)
    WHERE subject_user_id IS NOT NULL DO NOTHING;

-- 4. Contract of the convergence: a root of a converged tenant that is left without MANAGE
--    for one of its ACTIVE administrators is a failed convergence, not a warning. The check is
--    per administrator (not "any MANAGE grant on the root"): a grant to some other subject
--    would satisfy a weaker check and let a tenant with an unusable root pass. Fails closed so
--    CI/readiness (BE-02) never sees a half-provisioned tenant.
--
--    The active-administrator predicate appears once, as the inner set of the NOT EXISTS: the
--    "does an active administrator lack MANAGE" question already implies "this root has at least
--    one active administrator", so a separate EXISTS over the same set would be redundant.
DO $converge$
DECLARE
    unmanageable BIGINT;
BEGIN
    SELECT COUNT(*)
    INTO unmanageable
    FROM folders f
    JOIN tenant_root_convergence t ON t.company_id = f.company_id
    WHERE f.code = 'ROOT'
      AND EXISTS (
          SELECT 1
          FROM company_user cu
          JOIN app_user u ON u.id = cu.user_id
          JOIN company_user_role cur ON cur.company_user_id = cu.id
          JOIN role r ON r.id = cur.role_id
          WHERE cu.company_id = f.company_id
            AND cu.status = 'ACTIVE'
            AND u.status = 'ACTIVE'
            AND r.code = 'COMPANY_ADMIN'
            AND NOT EXISTS (
                SELECT 1
                FROM node_grant g
                WHERE g.company_id = f.company_id
                  AND g.resource_type = 'FOLDER'
                  AND g.resource_id = f.id
                  AND g.subject_user_id = cu.id
                  AND g.level = 4
                  AND g.subject_everyone = FALSE
            )
      );

    IF unmanageable > 0 THEN
        RAISE EXCEPTION
            'TENANT_ROOT_CONVERGENCE_FAILED: % converged root(s) have an active administrator without a MANAGE grant',
            unmanageable;
    END IF;
END
$converge$;
