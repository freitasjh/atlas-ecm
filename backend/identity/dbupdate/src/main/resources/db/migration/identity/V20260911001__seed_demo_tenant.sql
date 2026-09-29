-- Demo tenant for greenfield harness (B-003 option A).
-- Greenfield DBs contain only the internal 'atlas-platform' company, which
-- CompanySpecification excludes from listings by default (BE-04). Without a
-- real tenant, admin filter returns empty and the folder-harness UI stalls.
-- This seed inserts one real tenant ('atlas-demo') plus an ACTIVE membership
-- for admin@atlas.local so PLATFORM_ADMIN can list it and operate inside it.
-- Idempotent: every statement is guarded, safe to re-run on every migrate.

-- 1. Real demo tenant (never flagged platform_owned).
INSERT INTO company (id, legal_name, trade_name, document, slug, status, type,
                     main_email, address_json, timezone, locale, settings)
SELECT gen_random_uuid(), 'Atlas Demo Ltda', 'Atlas Demo', '22255588846',
       'atlas-demo', 'ACTIVE', 'LEGAL_ENTITY',
       'demo@atlas.local',
       '{"street":"Av. Paulista","number":"1000","complement":null,"neighborhood":"Bela Vista","city":"Sao Paulo","state":"SP","zipCode":"01310100"}'::jsonb,
       'America/Sao_Paulo', 'pt_BR',
       '{}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM company WHERE slug = 'atlas-demo');

-- 2. Membership admin <-> demo company (ACTIVE so login passes the status gate).
INSERT INTO company_user (id, company_id, user_id, status)
SELECT gen_random_uuid(), c.id, u.id, 'ACTIVE'
FROM company c
CROSS JOIN app_user u
WHERE c.slug = 'atlas-demo'
  AND lower(u.email) = 'admin@atlas.local'
  AND NOT EXISTS (SELECT 1 FROM company_user cu
                  WHERE cu.company_id = c.id AND cu.user_id = u.id);

-- 3. Role grant: COMPANY_ADMIN on the demo membership (tenant-level ops).
INSERT INTO company_user_role (company_user_id, role_id)
SELECT cu.id, r.id
FROM company_user cu
JOIN app_user u ON u.id = cu.user_id
JOIN company c ON c.id = cu.company_id
JOIN role r ON r.code = 'COMPANY_ADMIN'
WHERE c.slug = 'atlas-demo'
  AND lower(u.email) = 'admin@atlas.local'
ON CONFLICT DO NOTHING;
