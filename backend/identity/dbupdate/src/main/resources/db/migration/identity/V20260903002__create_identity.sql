-- Identity greenfield creation — Atlas ECM
-- Depends on V20260903001 (company)
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ---------------------------------------------------------------------------
-- app_user — global identity (one row per human email)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS app_user (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL,
    username VARCHAR(64),
    name VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255),
    status VARCHAR(32) NOT NULL CHECK (status IN ('ACTIVE','INVITED','BLOCKED_GLOBAL')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Expression unique indexes for case-insensitive uniqueness (PostgreSQL)
CREATE UNIQUE INDEX IF NOT EXISTS uq_app_user_email_lower ON app_user (LOWER(email));
CREATE UNIQUE INDEX IF NOT EXISTS uq_app_user_username_lower ON app_user (LOWER(username)) WHERE username IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_app_user_status ON app_user(status);
CREATE INDEX IF NOT EXISTS idx_app_user_created_at ON app_user(created_at);

-- ---------------------------------------------------------------------------
-- role — RBAC catalog (PLATFORM vs COMPANY)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS role (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(64) NOT NULL,
    type VARCHAR(32) NOT NULL CHECK (type IN ('PLATFORM','COMPANY')),
    description VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_role_code UNIQUE (code),
    CONSTRAINT chk_role_type CHECK (type IN ('PLATFORM','COMPANY'))
);

CREATE INDEX IF NOT EXISTS idx_role_type ON role(type);
CREATE INDEX IF NOT EXISTS idx_role_code ON role(code);

-- Seed 4 canonical roles — idempotent
INSERT INTO role (id, code, type, description) VALUES
    (gen_random_uuid(), 'PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator — full cross-tenant access'),
    (gen_random_uuid(), 'PLATFORM_SUPPORT', 'PLATFORM', 'Platform support — read-only cross-tenant'),
    (gen_random_uuid(), 'COMPANY_ADMIN', 'COMPANY', 'Company administrator — full tenant access'),
    (gen_random_uuid(), 'COMPANY_MEMBER', 'COMPANY', 'Company member — standard tenant access')
ON CONFLICT (code) DO NOTHING;

-- ---------------------------------------------------------------------------
-- company_user — membership per-tenant (company_id FK company.id)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS company_user (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE RESTRICT,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    status VARCHAR(32) NOT NULL CHECK (status IN ('PENDING_INVITE','ACTIVE','BLOCKED','REMOVED','SUSPENDED')),
    invite_token_hash VARCHAR(64) UNIQUE CHECK (invite_token_hash IS NULL OR invite_token_hash ~ '^[a-f0-9]{64}$'),
    invite_expires_at TIMESTAMPTZ,
    blocked_at TIMESTAMPTZ,
    invited_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_company_user_company_user UNIQUE (company_id, user_id)
);

-- Partial unique already on column; add expression helper for invite lookup
CREATE UNIQUE INDEX IF NOT EXISTS uq_company_user_invite_token_hash ON company_user (invite_token_hash) WHERE invite_token_hash IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_company_user_company_id ON company_user(company_id);
CREATE INDEX IF NOT EXISTS idx_company_user_user_id ON company_user(user_id);
CREATE INDEX IF NOT EXISTS idx_company_user_status ON company_user(status);
CREATE INDEX IF NOT EXISTS idx_company_user_invite_expires_at ON company_user(invite_expires_at) WHERE invite_expires_at IS NOT NULL;

-- ---------------------------------------------------------------------------
-- company_user_role — N:N membership <-> role
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS company_user_role (
    company_user_id UUID NOT NULL REFERENCES company_user(id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES role(id) ON DELETE RESTRICT,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (company_user_id, role_id)
);

CREATE INDEX IF NOT EXISTS idx_company_user_role_role_id ON company_user_role(role_id);
CREATE INDEX IF NOT EXISTS idx_company_user_role_company_user_id ON company_user_role(company_user_id);
