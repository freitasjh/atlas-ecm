-- document_type: schema_version + parent_type_id
ALTER TABLE document_type ADD COLUMN IF NOT EXISTS schema_version INTEGER NOT NULL DEFAULT 1;
ALTER TABLE document_type ADD COLUMN IF NOT EXISTS parent_type_id UUID;
ALTER TABLE document_type ADD CONSTRAINT chk_document_type_schema_version CHECK (schema_version >= 1);
ALTER TABLE document_type ADD CONSTRAINT fk_document_type_parent_type_id FOREIGN KEY (parent_type_id) REFERENCES document_type(id) ON DELETE RESTRICT;
ALTER TABLE document_type ADD CONSTRAINT ck_document_type_no_self_parent CHECK (parent_type_id IS NULL OR parent_type_id <> id);
CREATE INDEX IF NOT EXISTS idx_document_type_parent_type_id ON document_type(parent_type_id);

-- metadata_definition: deprecated_at
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS deprecated_at TIMESTAMPTZ;

-- document_type_schema_history (nova)
CREATE TABLE IF NOT EXISTS document_type_schema_history (
    document_type_id UUID NOT NULL REFERENCES document_type(id) ON DELETE CASCADE,
    schema_version INTEGER NOT NULL CHECK (schema_version >= 1),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE RESTRICT,
    snapshot JSONB NOT NULL,
    schema_hash CHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    PRIMARY KEY (document_type_id, schema_version),
    CONSTRAINT uq_document_type_schema_history UNIQUE (document_type_id, schema_version)
);
CREATE INDEX IF NOT EXISTS idx_document_type_schema_history_company ON document_type_schema_history(company_id);

-- backfill v1 (idempotente)
INSERT INTO document_type_schema_history (document_type_id, schema_version, company_id, snapshot, schema_hash)
SELECT id, 1, company_id, '{"schemaVersion":1,"documentTypeId":null,"parentTypeId":null,"capturedAt":null,"fields":[]}'::jsonb, '0000000000000000000000000000000000000000000000000000000000000000'
FROM document_type
WHERE NOT EXISTS (SELECT 1 FROM document_type_schema_history h WHERE h.document_type_id = document_type.id AND h.schema_version = 1)
ON CONFLICT (document_type_id, schema_version) DO NOTHING;