-- ADR-015 (Batch 2) — strict platform isolation for the demo seed.
--
-- DEV-ONLY credential created here:
--   email: admin@atlas-demo.local   password: Atlas@123
-- It is the OWN tenant admin of the 'atlas-demo' client tenant. Reuses the same
-- BCrypt(strength 10) hash pattern as V20260906001__seed_platform_admin.sql.
-- Rotate/remove for any non-dev environment.
--
-- Why: admin@atlas.local is a PLATFORM_ADMIN anchored to the internal
-- 'atlas-platform' company. The demo seed (V20260911001) also granted it a
-- COMPANY_ADMIN membership on the client tenant 'atlas-demo', which let the
-- platform operator work inside client content. ADR-015 forbids that: the
-- platform operator only administers the platform-owned company, while a
-- dedicated tenant admin owns 'atlas-demo'.
--
-- Idempotent: guarded deletes/inserts, safe to re-run on every migrate.

-- (a) Remove the platform admin's membership on the client tenant (cascades the
--     COMPANY_ADMIN link via company_user_role FK ON DELETE CASCADE).
DELETE FROM company_user
WHERE company_id = (SELECT id FROM company WHERE slug = 'atlas-demo')
  AND user_id = (SELECT id FROM app_user WHERE lower(email) = 'admin@atlas.local');

-- (b) Dedicated tenant admin for 'atlas-demo' (BCrypt hash of a dev-only secret;
--     see header). Created only when it does not exist yet.
INSERT INTO app_user (id, email, name, password_hash, status)
SELECT gen_random_uuid(), 'admin@atlas-demo.local', 'Administrador Atlas Demo',
       '$2b$10$bCynmjnEWturiS3gNQsD2OM4ZmgSW.9.kin6A0MpS9JUfueee5h42', 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM app_user WHERE lower(email) = 'admin@atlas-demo.local');

-- (c) ACTIVE membership of the tenant admin on 'atlas-demo'.
INSERT INTO company_user (id, company_id, user_id, status)
SELECT gen_random_uuid(), c.id, u.id, 'ACTIVE'
FROM company c
CROSS JOIN app_user u
WHERE c.slug = 'atlas-demo'
  AND lower(u.email) = 'admin@atlas-demo.local'
  AND NOT EXISTS (SELECT 1 FROM company_user cu
                  WHERE cu.company_id = c.id AND cu.user_id = u.id);

-- (d) COMPANY_ADMIN grant for the tenant admin (PK is (company_user_id, role_id)).
INSERT INTO company_user_role (company_user_id, role_id)
SELECT cu.id, r.id
FROM company_user cu
JOIN app_user u ON u.id = cu.user_id
JOIN company c ON c.id = cu.company_id
JOIN role r ON r.code = 'COMPANY_ADMIN'
WHERE c.slug = 'atlas-demo'
  AND lower(u.email) = 'admin@atlas-demo.local'
ON CONFLICT DO NOTHING;
