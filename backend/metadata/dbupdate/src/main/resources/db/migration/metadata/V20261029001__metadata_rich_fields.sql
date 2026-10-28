-- C-03 metadata rich fields — ADR-001 §3.1 (interface congelada) / SPEC §2.1
-- metadata_definition gains: is_multi, ordinal, group_key, searchable, lookup_type_id, value_rules.
--
-- Forma prescrita: SIX separate ALTER TABLE statements, one column each. A single ALTER TABLE
-- carrying six ADD COLUMN clauses registers only the first column in the entity-vs-migration
-- gate (SchemaAlignmentTest parses one ALTER ... ADD COLUMN per statement), so the other five
-- would be reported as "no such column in migrations".
--
-- metadata_definition stays WITHOUT company_id (EX-01): tenant isolation derives from
-- document_type.company_id. No backfill: the defaults satisfy every existing row.

ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS is_multi       BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS ordinal        INTEGER NOT NULL DEFAULT 0;
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS group_key      VARCHAR(60);
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS searchable     BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS lookup_type_id UUID;
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS value_rules    JSONB NOT NULL DEFAULT '{}'::jsonb;

-- field_type: 4 -> 5 literals. The inline CHECK of the applied migration is REPLACED, never edited.
ALTER TABLE metadata_definition DROP CONSTRAINT IF EXISTS metadata_definition_field_type_check;
ALTER TABLE metadata_definition
    ADD CONSTRAINT ck_metadata_definition_field_type
    CHECK (field_type IN ('TEXT', 'NUMBER', 'DATE', 'ENUM', 'BOOLEAN'));

ALTER TABLE metadata_definition
    ADD CONSTRAINT ck_metadata_definition_ordinal
        CHECK (ordinal >= 0),
    ADD CONSTRAINT ck_metadata_definition_group_key
        CHECK (group_key IS NULL OR group_key ~ '^[A-Z0-9_]{2,60}$'),
    ADD CONSTRAINT ck_metadata_definition_lookup_type
        CHECK (lookup_type_id IS NULL OR field_type = 'TEXT'),
    ADD CONSTRAINT ck_metadata_definition_value_rules
        CHECK (jsonb_typeof(value_rules) = 'object');

ALTER TABLE metadata_definition
    ADD CONSTRAINT fk_metadata_definition_lookup_type
    FOREIGN KEY (lookup_type_id) REFERENCES document_type(id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_metadata_definition_type_ordinal
    ON metadata_definition(document_type_id, ordinal, field_key);
CREATE INDEX IF NOT EXISTS idx_metadata_definition_lookup_type_id
    ON metadata_definition(lookup_type_id);
