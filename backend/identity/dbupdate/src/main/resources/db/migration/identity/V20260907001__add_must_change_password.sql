-- Tenant user management (BE-01): per-membership forced password change flag.
-- Idempotent: safe to re-run on every migrate (IF NOT EXISTS guards).
-- Existing rows keep FALSE (no forced change); new direct creates set TRUE (BE-07).

ALTER TABLE company_user ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN NOT NULL DEFAULT FALSE;

-- Backfill guard (no-op when DEFAULT already applied; keeps legacy rows FALSE).
UPDATE company_user SET must_change_password = FALSE WHERE must_change_password IS NULL;

-- Partial index: only rows requiring a forced change are indexed.
CREATE INDEX idx_company_user_mcp ON company_user (company_id) WHERE must_change_password = TRUE;

COMMENT ON COLUMN company_user.must_change_password IS 'Per-membership forced password change flag (isolated per tenant; default FALSE)';
