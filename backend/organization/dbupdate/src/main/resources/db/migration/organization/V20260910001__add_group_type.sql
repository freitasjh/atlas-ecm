-- Organization amend 001 — group type discriminator (BE-03/BE-04)
-- Base V20260909001 approved; never edit applied migrations.
-- Adds SYSTEM/CUSTOM type + widens status to allow BLOCKED (SPEC §5/§7).

ALTER TABLE IF EXISTS organization_group
    ADD COLUMN IF NOT EXISTS type VARCHAR(20) NOT NULL DEFAULT 'CUSTOM';

-- Widen status CHECK to include BLOCKED (keep ACTIVE/INACTIVE for compat).
ALTER TABLE IF EXISTS organization_group DROP CONSTRAINT IF EXISTS organization_group_status_check;
ALTER TABLE IF EXISTS organization_group
    ADD CONSTRAINT organization_group_status_check CHECK (status IN ('ACTIVE', 'INACTIVE', 'BLOCKED'));
ALTER TABLE IF EXISTS organization_group DROP CONSTRAINT IF EXISTS chk_organization_group_status;
ALTER TABLE IF EXISTS organization_group
    ADD CONSTRAINT chk_organization_group_type CHECK (type IN ('SYSTEM', 'CUSTOM'));

CREATE INDEX idx_organization_group_type ON organization_group(type);
CREATE INDEX idx_organization_group_company_type ON organization_group(company_id, type);
