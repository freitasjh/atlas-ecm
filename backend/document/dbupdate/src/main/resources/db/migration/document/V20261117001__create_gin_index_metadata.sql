-- C-05a — GIN index on document_versions.metadata_json + index on documents.current_version_id
-- ADR-003 (accepted): jsonb_path_ops for @> containment; current_version_id probe.
CREATE INDEX IF NOT EXISTS idx_document_versions_metadata_json ON document_versions USING GIN (metadata_json jsonb_path_ops);
CREATE INDEX IF NOT EXISTS idx_documents_current_version_id ON documents (current_version_id);
