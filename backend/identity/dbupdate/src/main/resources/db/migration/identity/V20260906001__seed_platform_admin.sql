-- Seed platform superuser — Atlas ECM (single source of truth, dev AND prod).
-- Replaces the former @Profile("dev") DevAdminSeeder (removed): Flyway is the only
-- admin bootstrap, so production onboarding works without application seeders.
--
-- Idempotent: every statement is guarded (WHERE NOT EXISTS / ON CONFLICT DO NOTHING),
-- safe to re-run on every migrate.
--
-- Design decision (membership COM vinculo): AuthServiceImpl.login REQUIRES a companyId
-- and resolves a company_user membership (TenantRequiredException when null; JWT carries
-- company_id). A membership-less global admin could not log in without enlarging this
-- bugfix into an auth redesign (out of scope). The membership is anchored to a dedicated
-- INTERNAL company (slug 'atlas-platform', settings.platform_owned=true) — never to a
-- real tenant — so no tenant data is polluted and tenant listings stay clean.
--
-- SECURITY: password_hash below is BCrypt(strength 10) of the bootstrap secret.
-- NEVER commit the plain secret in SQL. Rotate immediately after first prod login:
--   UPDATE app_user SET password_hash = '<new-bcrypt>' WHERE lower(email) = 'admin@atlas.local';

-- 1. Internal platform company (not a tenant; flagged in settings).
INSERT INTO company (id, legal_name, trade_name, document, slug, status, type,
                     main_email, address_json, timezone, locale, settings)
SELECT gen_random_uuid(), 'Atlas Platform', 'Atlas Platform', '11144477735',
       'atlas-platform', 'ACTIVE', 'LEGAL_ENTITY',
       'admin@atlas.local',
       '{"street":"Av. Paulista","number":"1000","complement":null,"neighborhood":"Bela Vista","city":"Sao Paulo","state":"SP","zipCode":"01310100"}'::jsonb,
       'America/Sao_Paulo', 'pt_BR',
       '{"internal": true, "platform_owned": true}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM company WHERE slug = 'atlas-platform');

-- 2. Global admin user (BCrypt hash only — see header).
INSERT INTO app_user (id, email, name, password_hash, status)
SELECT gen_random_uuid(), 'admin@atlas.local', 'Administrador da Plataforma',
       '$2b$10$bCynmjnEWturiS3gNQsD2OM4ZmgSW.9.kin6A0MpS9JUfueee5h42', 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM app_user WHERE lower(email) = 'admin@atlas.local');

-- 3. Membership admin <-> internal company (ACTIVE so login passes the status gate).
INSERT INTO company_user (id, company_id, user_id, status)
SELECT gen_random_uuid(), c.id, u.id, 'ACTIVE'
FROM company c
CROSS JOIN app_user u
WHERE c.slug = 'atlas-platform'
  AND lower(u.email) = 'admin@atlas.local'
  AND NOT EXISTS (SELECT 1 FROM company_user cu
                  WHERE cu.company_id = c.id AND cu.user_id = u.id);

-- 4. Role grants: PLATFORM_ADMIN (cross-tenant bypass) + COMPANY_ADMIN (tenant-level ops).
-- company_user_role PK is (company_user_id, role_id) -> ON CONFLICT DO NOTHING is safe.
INSERT INTO company_user_role (company_user_id, role_id)
SELECT cu.id, r.id
FROM company_user cu
JOIN app_user u ON u.id = cu.user_id
JOIN company c ON c.id = cu.company_id
JOIN role r ON r.code IN ('PLATFORM_ADMIN', 'COMPANY_ADMIN')
WHERE c.slug = 'atlas-platform'
  AND lower(u.email) = 'admin@atlas.local'
ON CONFLICT DO NOTHING;
