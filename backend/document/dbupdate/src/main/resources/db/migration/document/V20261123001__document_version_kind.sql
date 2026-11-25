-- C-06 / BE-01: additive version classification for document_versions.
-- version_number remains the dense, immutable identity; MAJOR.MINOR is derived elsewhere.
ALTER TABLE document_versions
    ADD COLUMN IF NOT EXISTS version_kind VARCHAR(8) NOT NULL DEFAULT 'MINOR';

-- Named so an out-of-domain write fails with a diagnosable constraint violation.
-- DROP first keeps this additive migration idempotent without touching applied migrations.
ALTER TABLE document_versions
    DROP CONSTRAINT IF EXISTS chk_document_versions_version_kind;

ALTER TABLE document_versions
    ADD CONSTRAINT chk_document_versions_version_kind
    CHECK (version_kind IN ('MAJOR', 'MINOR'));
