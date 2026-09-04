-- Company greenfield creation — Atlas ECM
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE IF NOT EXISTS company (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    legal_name VARCHAR(255) NOT NULL,
    trade_name VARCHAR(255) NOT NULL,
    document VARCHAR(14) NOT NULL,
    slug VARCHAR(64) NOT NULL CHECK (slug ~ '^[a-z0-9-]{3,64}$'),
    status VARCHAR(32) NOT NULL CHECK (status IN ('ACTIVE','INACTIVE','SUSPENDED','PENDING_APPROVAL')),
    type VARCHAR(32) NOT NULL CHECK (type IN ('LEGAL_ENTITY','INDIVIDUAL')),
    main_email VARCHAR(255) NOT NULL,
    phone VARCHAR(32),
    cell_phone VARCHAR(32),
    address_json JSONB NOT NULL,
    website VARCHAR(512) CHECK (website ~ '^https://.*'),
    description VARCHAR(1000),
    industry VARCHAR(100),
    timezone VARCHAR(64) NOT NULL DEFAULT 'America/Sao_Paulo',
    locale VARCHAR(16) NOT NULL DEFAULT 'pt_BR',
    max_users INT,
    max_documents INT,
    storage_quota_bytes BIGINT,
    logo_storage_id UUID,
    settings JSONB DEFAULT '{}'::jsonb,
    state_registration VARCHAR(32),
    municipal_registration VARCHAR(32),
    tax_regime VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by UUID
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_company_document ON company(document);
CREATE UNIQUE INDEX IF NOT EXISTS uq_company_slug ON company(slug);
CREATE INDEX IF NOT EXISTS idx_company_status ON company(status);
CREATE INDEX IF NOT EXISTS idx_company_type ON company(type);
CREATE INDEX IF NOT EXISTS idx_company_created_at ON company(created_at);
CREATE INDEX IF NOT EXISTS idx_company_address_json ON company USING GIN (address_json);
CREATE INDEX IF NOT EXISTS idx_company_settings ON company USING GIN (settings);
