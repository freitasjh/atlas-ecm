-- B1.1 ACL-PROC: grant provenance and reversible legacy-seed manifest.
-- grant_origin stays nullable during the controlled transition. No permissive
-- default is introduced; new writes must classify their origin explicitly.
ALTER TABLE IF EXISTS node_grant
    ADD COLUMN IF NOT EXISTS grant_origin VARCHAR(32);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'chk_node_grant_origin'
          AND conrelid = 'node_grant'::regclass
    ) THEN
        ALTER TABLE node_grant
            ADD CONSTRAINT chk_node_grant_origin CHECK (
                grant_origin IS NULL
                OR grant_origin IN ('MANUAL', 'ROOT_SEEDER', 'LEGACY_SEED')
            );
    END IF;
END $$;

-- grant_id is a logical snapshot identifier. It intentionally has no FK to
-- node_grant so evidence survives revoke/delete and supports restore/compensate.
CREATE TABLE IF NOT EXISTS node_grant_seed_manifest (
    grant_id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    resource_type VARCHAR(16) NOT NULL,
    resource_id UUID NOT NULL,
    subject_everyone BOOLEAN NOT NULL,
    level SMALLINT NOT NULL,
    source_migration VARCHAR(255),
    state VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    captured_at TIMESTAMPTZ,
    restored_at TIMESTAMPTZ,
    CONSTRAINT chk_node_grant_seed_manifest_resource_type CHECK (
        resource_type IN ('FOLDER', 'DOCUMENT')
    ),
    CONSTRAINT chk_node_grant_seed_manifest_subject_everyone CHECK (subject_everyone),
    CONSTRAINT chk_node_grant_seed_manifest_level CHECK (level BETWEEN 1 AND 4),
    CONSTRAINT chk_node_grant_seed_manifest_source_migration CHECK (
        source_migration IS NULL OR BTRIM(source_migration) <> ''
    ),
    CONSTRAINT chk_node_grant_seed_manifest_state CHECK (
        state IN (
            'CAPTURED',
            'REVOKED',
            'RESTORED',
            'COMPENSATED',
            'CONFLICT',
            'AMBIGUOUS',
            'RETENTION'
        )
    ),
    CONSTRAINT chk_node_grant_seed_manifest_capture_proof CHECK (
        state NOT IN ('CAPTURED', 'REVOKED', 'RESTORED', 'COMPENSATED', 'RETENTION')
        OR (source_migration IS NOT NULL AND captured_at IS NOT NULL)
    ),
    CONSTRAINT chk_node_grant_seed_manifest_restore_proof CHECK (
        state <> 'RESTORED' OR restored_at IS NOT NULL
    )
);

CREATE INDEX IF NOT EXISTS idx_node_grant_seed_manifest_company_state
    ON node_grant_seed_manifest (company_id, state);
CREATE INDEX IF NOT EXISTS idx_node_grant_seed_manifest_company_resource
    ON node_grant_seed_manifest (company_id, resource_type, resource_id);
