-- Document 006 — Atlas ECM (BE-08)
-- Depends on V20260903001 (company) + V20260910002 (metadata)
-- Tables: documents + contents + document_versions
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ---------------------------------------------------------------------------
-- contents — deduped bytes per tenant, PK (company_id, content_hash)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS contents (
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    content_hash CHAR(64) NOT NULL CHECK (content_hash ~ '^[a-f0-9]{64}$'),
    size_bytes BIGINT NOT NULL CHECK (size_bytes >= 0),
    mime_type VARCHAR(128) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    ref_count INTEGER NOT NULL DEFAULT 1 CHECK (ref_count >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_contents PRIMARY KEY (company_id, content_hash)
);

CREATE INDEX idx_contents_storage_key ON contents(storage_key);

-- ---------------------------------------------------------------------------
-- documents — identity + status + current pointer (soft-delete via deleted_at)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS documents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    document_type_id UUID REFERENCES document_type(id) ON DELETE RESTRICT,
    title VARCHAR(200) NOT NULL CHECK (char_length(title) BETWEEN 2 AND 200),
    description VARCHAR(1000),
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'PUBLISHED', 'ACTIVE', 'ARCHIVED')),
    current_version_id UUID,
    deleted_at TIMESTAMPTZ NULL,
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_documents_company_id ON documents(company_id);
CREATE INDEX idx_documents_company_status ON documents(company_id, status);
CREATE INDEX idx_documents_type_id ON documents(document_type_id);
CREATE INDEX idx_documents_deleted_at ON documents(deleted_at);
CREATE INDEX idx_documents_created_at ON documents(created_at);

-- ---------------------------------------------------------------------------
-- document_versions — immutable, one row per version
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS document_versions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    version_number INTEGER NOT NULL CHECK (version_number >= 1),
    content_hash CHAR(64) NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes >= 0),
    mime_type VARCHAR(128) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    metadata_json JSONB NOT NULL DEFAULT '{}',
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_document_versions_doc_number UNIQUE (document_id, version_number)
);

CREATE INDEX idx_document_versions_document_id ON document_versions(document_id);
CREATE INDEX idx_document_versions_created_at ON document_versions(created_at);

-- current pointer, deferrable so INSERT doc(NULL) -> INSERT version -> UPDATE doc is atomic
ALTER TABLE documents DROP CONSTRAINT IF EXISTS fk_documents_current_version;
ALTER TABLE documents ADD CONSTRAINT fk_documents_current_version
    FOREIGN KEY (current_version_id) REFERENCES document_versions(id) ON DELETE RESTRICT
    DEFERRABLE INITIALLY DEFERRED;

-- compound uniqueness parity: one live document number scope is (company) via app;
-- hard DB pins required by delegation: UNIQUE handled at (document_id, version_number)
-- above plus (company_id, content_hash) PK on contents.
