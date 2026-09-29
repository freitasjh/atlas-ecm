-- Organization greenfield creation — Atlas ECM
-- Depends on V20260903001 (company) + V20260903002 (identity)
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ---------------------------------------------------------------------------
-- organization_group — groups per-tenant (company_id FK company.id)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS organization_group (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE RESTRICT,
    code VARCHAR(64) NOT NULL CHECK (code ~ '^[A-Z0-9_]{2,64}$'),
    name VARCHAR(255) NOT NULL CHECK (char_length(name) BETWEEN 2 AND 255),
    description VARCHAR(1000),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    CONSTRAINT uq_organization_group_company_code UNIQUE (company_id, code)
);

CREATE INDEX idx_organization_group_company_id ON organization_group(company_id);
CREATE INDEX idx_organization_group_status ON organization_group(status);
CREATE INDEX idx_organization_group_created_at ON organization_group(created_at);

-- ---------------------------------------------------------------------------
-- group_member — N:N organization_group <-> company_user
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS group_member (
    group_id UUID NOT NULL REFERENCES organization_group(id) ON DELETE CASCADE,
    company_user_id UUID NOT NULL REFERENCES company_user(id) ON DELETE CASCADE,
    added_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    added_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    PRIMARY KEY (group_id, company_user_id)
);

CREATE INDEX idx_group_member_group_id ON group_member(group_id);
CREATE INDEX idx_group_member_company_user_id ON group_member(company_user_id);
