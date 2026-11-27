-- C-09 / BE-02: collaborative edit lock, separate aggregate. documents gains no lock column.
-- The holder FK is composite so a lock can never point to a membership of another tenant.
CREATE TABLE IF NOT EXISTS document_lock (
    document_id UUID PRIMARY KEY REFERENCES documents(id) ON DELETE CASCADE,
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    holder_company_user_id UUID NOT NULL,
    lock_token UUID NOT NULL,
    base_version_id UUID NOT NULL REFERENCES document_versions(id) ON DELETE RESTRICT,
    comment VARCHAR(1000) NULL,
    acquired_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(255) NULL,
    CONSTRAINT chk_document_lock_expiry CHECK (expires_at > acquired_at),
    CONSTRAINT fk_document_lock_holder_same_tenant
        FOREIGN KEY (company_id, holder_company_user_id)
        REFERENCES company_user (company_id, id) ON DELETE RESTRICT,
    UNIQUE (lock_token)
);

CREATE INDEX IF NOT EXISTS idx_document_lock_tenant_expiry
    ON document_lock (company_id, expires_at);
