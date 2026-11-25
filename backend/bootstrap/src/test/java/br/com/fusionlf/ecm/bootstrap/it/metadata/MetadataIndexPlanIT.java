package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Transactional
class MetadataIndexPlanIT extends AbstractIT {

    private static final UUID COMPANY_ID = UUID.fromString("c05a0000-0000-4000-8000-000000000001");

    @Test
    @DisplayName("MetadataIndexPlanIT - GIN index is used for @> containment predicate")
    void whenExplainWithMetadataPredicate_thenContainsGinIndex() {
        resetDatabase();
        seedCompany();
        seedTwentyThousandVersions();

        jdbcTemplate.execute("ANALYZE document_versions");
        jdbcTemplate.execute("ANALYZE documents");

        // ADR-003 §7.1 tier (c): declared SET LOCAL removes planner alternatives so both index
        // paths are observable. It does not fabricate a GIN plan: the DROP INDEX mutation below
        // still fails. Disabling hash/merge joins only reveals idx_documents_current_version_id.
        jdbcTemplate.execute("SET LOCAL enable_seqscan = off");
        jdbcTemplate.execute("SET LOCAL enable_hashjoin = off");
        jdbcTemplate.execute("SET LOCAL enable_mergejoin = off");

        String withPredicate = explain(
                "SELECT d.id FROM documents d JOIN document_versions dv ON dv.id = d.current_version_id "
                        + "WHERE d.company_id = ? AND dv.metadata_json @> ?::jsonb",
                COMPANY_ID, "{\"color\":\"red\"}");

        assertThat(withPredicate).contains("idx_document_versions_metadata_json");
        assertThat(withPredicate).contains("idx_documents_current_version_id");

        String withoutPredicate = explain(
                "SELECT d.id FROM documents d JOIN document_versions dv ON dv.id = d.current_version_id "
                        + "WHERE d.company_id = ?",
                COMPANY_ID);

        assertThat(withoutPredicate).doesNotContain("idx_document_versions_metadata_json");

        // Mutation: drop index, prove absence, then recreate.
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_document_versions_metadata_json");
        String afterDrop = explain(
                "SELECT d.id FROM documents d JOIN document_versions dv ON dv.id = d.current_version_id "
                        + "WHERE d.company_id = ? AND dv.metadata_json @> ?::jsonb",
                COMPANY_ID, "{\"color\":\"red\"}");

        assertThat(afterDrop).doesNotContain("idx_document_versions_metadata_json");

        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_document_versions_metadata_json "
                + "ON document_versions USING GIN (metadata_json jsonb_path_ops)");
    }

    private void seedCompany() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                + "main_email, address_json) VALUES (?, 'Tenant C05a', 'Tenant C05a', 'C05A0000000001', "
                + "'tenant-c05a', 'ACTIVE', 'LEGAL_ENTITY', 'c05a@example.invalid', '{}'::jsonb)", COMPANY_ID);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                + "VALUES (gen_random_uuid(), ?, NULL, 'ROOT', 'Root', '/', 0, FALSE)", COMPANY_ID);
    }

    private void seedTwentyThousandVersions() {
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status) "
                + "SELECT gen_random_uuid(), ?, (SELECT id FROM folders WHERE company_id = ? LIMIT 1), "
                + "'Doc ' || i, 'DRAFT' FROM generate_series(1, 20000) AS i", COMPANY_ID, COMPANY_ID);

        jdbcTemplate.update("INSERT INTO document_versions (id, document_id, version_number, content_hash, "
                + "size_bytes, mime_type, storage_key, metadata_json) "
                + "SELECT gen_random_uuid(), d.id, 1, repeat('0', 64), 1, 'application/pdf', 'k', "
                + "CASE WHEN (row_number() OVER (ORDER BY d.id)) % 20 = 0 "
                + "THEN '{\"color\":\"red\"}'::jsonb ELSE '{\"color\":\"blue\"}'::jsonb END "
                + "FROM documents d");

        // Link current_version_id to the single version of each document.
        jdbcTemplate.update("UPDATE documents d SET current_version_id = v.id "
                + "FROM document_versions v WHERE v.document_id = d.id");
    }

    private String explain(String sql, Object... params) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("EXPLAIN " + sql, params);
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> row : rows) {
            Object plan = row.get("QUERY PLAN");
            if (plan != null) {
                sb.append(plan).append('\n');
            }
        }
        return sb.toString();
    }
}
