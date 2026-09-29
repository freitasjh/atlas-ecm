-- Metadata catalog 005 — Atlas ECM
-- Depends on V20260903001 (company) + V20260903002 (identity)
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ---------------------------------------------------------------------------
-- document_type — document type catalog per-tenant (company_id FK company.id)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS document_type (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE RESTRICT,
    code VARCHAR(60) NOT NULL CHECK (code ~ '^[A-Z0-9_]{2,60}$'),
    name VARCHAR(255) NOT NULL CHECK (char_length(name) BETWEEN 2 AND 255),
    description VARCHAR(1000),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','BLOCKED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    CONSTRAINT uq_document_type_company_code UNIQUE (company_id, code)
);

CREATE INDEX idx_document_type_company_id ON document_type(company_id);
CREATE INDEX idx_document_type_status ON document_type(status);
CREATE INDEX idx_document_type_created_at ON document_type(created_at);

-- ---------------------------------------------------------------------------
-- metadata_definition — field definitions per document type (row-based schema)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS metadata_definition (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_type_id UUID NOT NULL REFERENCES document_type(id) ON DELETE CASCADE,
    field_key VARCHAR(80) NOT NULL CHECK (field_key ~ '^[A-Z0-9_]{2,80}$'),
    label VARCHAR(255) NOT NULL CHECK (char_length(label) BETWEEN 2 AND 255),
    field_type VARCHAR(32) NOT NULL CHECK (field_type IN ('TEXT','NUMBER','DATE','ENUM')),
    is_required BOOLEAN NOT NULL DEFAULT FALSE,
    options TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_metadata_definition_type_key UNIQUE (document_type_id, field_key)
);

CREATE INDEX idx_metadata_definition_type_id ON metadata_definition(document_type_id);
