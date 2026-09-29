-- Folder Management F0 (FM-BE-01) — Atlas ECM
-- Depends on V20260903001 (company) + V20260903002 (identity: app_user)
-- Creates folders (materialized path tree, physical root per tenant) + seeds root per company.
-- documents.parent_folder_id lives in V20260910006 (2-step nullable -> backfill -> NOT NULL).
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ---------------------------------------------------------------------------
-- folders — tree 1-N per tenant; root fisica por company (code='ROOT')
-- path server-computed '/<rootId>/<id>/.../', depth 0..20
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS folders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    parent_id UUID REFERENCES folders(id) ON DELETE RESTRICT,
    code VARCHAR(32) NOT NULL DEFAULT 'CUSTOM' CHECK (code IN ('ROOT', 'CUSTOM')),
    name VARCHAR(120) NOT NULL CHECK (char_length(name) BETWEEN 2 AND 120),
    path TEXT NOT NULL,
    depth INT NOT NULL CHECK (depth BETWEEN 0 AND 20),
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_folders_company_parent_name UNIQUE (company_id, parent_id, name),
    CONSTRAINT chk_root_parent CHECK ((code = 'ROOT' AND parent_id IS NULL) OR (code = 'CUSTOM'))
);

-- Postgres NULL semantics: UNIQUE (company_id, parent_id, name) nao barra
-- duas roots do mesmo tenant (parent_id NULL distintos) — root unica via partial UQ.
CREATE UNIQUE INDEX uq_folders_root ON folders(company_id) WHERE code = 'ROOT';

CREATE INDEX idx_folders_company_parent ON folders(company_id, parent_id);
CREATE INDEX idx_folders_company_path ON folders(company_id, path text_pattern_ops);

-- ---------------------------------------------------------------------------
-- seed: 1 root fisica por company existente (idempotente, re-aplicavel)
-- insert com path temporario + update para '/<rootId>/' (id gerado no insert)
-- ---------------------------------------------------------------------------
INSERT INTO folders (company_id, parent_id, code, name, path, depth)
SELECT c.id, NULL, 'ROOT', 'Raiz', '/', 0
FROM company c
WHERE NOT EXISTS (
    SELECT 1 FROM folders f WHERE f.company_id = c.id AND f.code = 'ROOT'
);

UPDATE folders SET path = '/' || id || '/'
WHERE code = 'ROOT' AND path <> '/' || id || '/';
