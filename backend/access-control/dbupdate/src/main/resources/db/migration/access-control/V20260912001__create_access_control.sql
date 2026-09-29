-- E1 access-control: node grant ACL table (ADR-012).
-- resource_id is polymorphic (FOLDER | DOCUMENT) with no FK: the BC boundary
-- keeps access-control decoupled from document; existence/tenancy is validated
-- by the caller before the gate (RN-12/R10).
CREATE TABLE IF NOT EXISTS node_grant (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    resource_type VARCHAR(16) NOT NULL,
    resource_id UUID NOT NULL,
    subject_user_id UUID REFERENCES company_user(id) ON DELETE CASCADE,
    subject_group_id UUID REFERENCES organization_group(id) ON DELETE CASCADE,
    subject_everyone BOOLEAN NOT NULL DEFAULT FALSE,
    level SMALLINT NOT NULL,
    granted_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_node_grant_resource_type CHECK (resource_type IN ('FOLDER','DOCUMENT')),
    CONSTRAINT chk_node_grant_level CHECK (level BETWEEN 1 AND 4),
    CONSTRAINT chk_node_grant_single_subject CHECK (
        (CASE WHEN subject_user_id IS NOT NULL THEN 1 ELSE 0 END)
      + (CASE WHEN subject_group_id IS NOT NULL THEN 1 ELSE 0 END)
      + (CASE WHEN subject_everyone THEN 1 ELSE 0 END) = 1),
    CONSTRAINT chk_node_grant_subject_type CHECK (
        (subject_user_id IS NOT NULL AND subject_group_id IS NULL AND NOT subject_everyone)
     OR (subject_group_id IS NOT NULL AND subject_user_id IS NULL AND NOT subject_everyone)
     OR (subject_everyone AND subject_user_id IS NULL AND subject_group_id IS NULL))
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_node_grant_user
    ON node_grant (resource_type, resource_id, subject_user_id) WHERE subject_user_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_node_grant_group
    ON node_grant (resource_type, resource_id, subject_group_id) WHERE subject_group_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_node_grant_everyone
    ON node_grant (resource_type, resource_id) WHERE subject_everyone;
CREATE INDEX IF NOT EXISTS idx_node_grant_lookup ON node_grant (company_id, resource_type, resource_id);
CREATE INDEX IF NOT EXISTS idx_node_grant_group_lookup ON node_grant (company_id, subject_group_id);
CREATE INDEX IF NOT EXISTS idx_node_grant_user_lookup ON node_grant (company_id, subject_user_id);
