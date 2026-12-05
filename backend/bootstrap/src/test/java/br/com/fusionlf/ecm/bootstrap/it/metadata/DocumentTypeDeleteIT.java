package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Prova real (Postgres/Testcontainers) dos dois DELETEs que o browser mostrou quebrados.
 *
 * <p>O provider de uso é o ponto de virada: enquanto devolvia 0, o tipo com documento caía na FK
 * e virava 500. Aqui ele conta só documentos ativos do tenant corrente, e o contrato
 * {@code 409 TYPE_IN_USE} com {@code documentCount} volta a valer (SPEC document-management §D8).</p>
 *
 * <p>Divergencia registrada: SPEC document-management:216 diz que soft-delete nao conta como
 * "em uso"; a FK {@code documents.document_type_id ON DELETE RESTRICT} ainda segura a linha, entao
 * traduzimos o residual para 409 com a contagem total. Nenhum arquivo de SPEC e alterado.</p>
 */
class DocumentTypeDeleteIT extends AbstractIT {

    private static final String ENDPOINT = "/internal/types";
    private static final UUID TENANT_B = UUID.fromString("f0000000-0000-4000-8000-000000000001");
    private static final UUID ROOT_B = UUID.fromString("f0000000-0000-4000-8000-000000000002");
    private static final UUID TYPE_FREE = UUID.fromString("f0000000-0000-4000-8000-000000000011");
    private static final UUID TYPE_IN_USE = UUID.fromString("f0000000-0000-4000-8000-000000000012");
    private static final UUID TYPE_DELETED_ONLY = UUID.fromString("f0000000-0000-4000-8000-000000000013");
    private static final UUID DOC_ACTIVE = UUID.fromString("f0000000-0000-4000-8000-000000000021");
    private static final UUID DOC_DELETED = UUID.fromString("f0000000-0000-4000-8000-000000000022");
    private static final UUID DOC_OTHER_TENANT = UUID.fromString("f0000000-0000-4000-8000-000000000023");
    private static final UUID FIELD_FREE = UUID.fromString("f0000000-0000-4000-8000-000000000031");

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        insertType(TYPE_FREE, "FREE_TYPE");
        insertType(TYPE_IN_USE, "USED_TYPE");
        insertType(TYPE_DELETED_ONLY, "DELETED_ONLY_TYPE");
        insertDocument(DOC_ACTIVE, FIXTURE_COMPANY, TYPE_IN_USE, FIXTURE_ROOT, false);
        insertDocument(DOC_DELETED, FIXTURE_COMPANY, TYPE_DELETED_ONLY, FIXTURE_ROOT, true);
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json) VALUES (?, 'Tenant B', 'Tenant B', '92000000000002', "
                        + "'delete-type-tenant-b', 'ACTIVE', 'LEGAL_ENTITY', 'b@example.invalid', '{}'::jsonb)",
                TENANT_B);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz B', '/', 0, FALSE)",
                ROOT_B, TENANT_B);
        insertDocument(DOC_OTHER_TENANT, TENANT_B, TYPE_IN_USE, ROOT_B, false);
        jdbcTemplate.update("INSERT INTO metadata_definition (id, document_type_id, field_key, label, field_type, is_required) "
                        + "VALUES (?, ?, 'CAMPO_LIVRE', 'Campo livre', 'TEXT', FALSE)", FIELD_FREE, TYPE_FREE);
    }

    private void insertType(UUID id, String code) {
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) "
                + "VALUES (?, ?, ?, ?, 'ACTIVE')", id, FIXTURE_COMPANY, code, code);
    }

    private void insertDocument(UUID id, UUID companyId, UUID typeId, UUID folderId, boolean softDeleted) {
        jdbcTemplate.update("INSERT INTO documents (id, company_id, document_type_id, parent_folder_id, title, "
                        + "status, deleted_at) VALUES (?, ?, ?, ?, 'Documento de prova', 'DRAFT', ?)",
                id, companyId, typeId, folderId, softDeleted ? java.sql.Timestamp.valueOf("2026-01-01 00:00:00") : null);
    }

    private int countRows(String table, String column, UUID id) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, id);
        return count == null ? 0 : count;
    }

    @Test
    @DisplayName("DELETE type with active document -> 409 TYPE_IN_USE with count, no deletion")
    void whenDeleteTypeInUse_thenReturn409WithCodeAndCount() throws Exception {
        MvcResult result = mockMvc.perform(delete(ENDPOINT + "/" + TYPE_IN_USE)
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TYPE_IN_USE"))
                .andExpect(jsonPath("$.documentCount").value(1))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("Internal Server Error");
        assertThat(countRows("document_type", "id", TYPE_IN_USE)).isEqualTo(1);
        assertThat(countRows("documents", "document_type_id", TYPE_IN_USE)).isEqualTo(2);
    }

    @Test
    @DisplayName("DELETE type with force=true still -> 409 (SPEC has no force for document types)")
    void whenDeleteTypeInUseWithForce_thenStill409() throws Exception {
        mockMvc.perform(delete(ENDPOINT + "/" + TYPE_IN_USE + "?force=true")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TYPE_IN_USE"))
                .andExpect(jsonPath("$.documentCount").value(1));

        assertThat(countRows("document_type", "id", TYPE_IN_USE)).isEqualTo(1);
    }

    @Test
    @DisplayName("DELETE type with only soft-deleted documents -> 409 TYPE_IN_USE with all-documents count")
    void whenDeleteTypeWithOnlyDeletedDocuments_thenReturn409() throws Exception {
        String token = bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");

        mockMvc.perform(delete(ENDPOINT + "/" + TYPE_DELETED_ONLY)
                        .header("Authorization", token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TYPE_IN_USE"))
                .andExpect(jsonPath("$.documentCount").value(1));

        mockMvc.perform(delete(ENDPOINT + "/" + TYPE_DELETED_ONLY + "?force=true")
                        .header("Authorization", token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TYPE_IN_USE"))
                .andExpect(jsonPath("$.documentCount").value(1));

        assertThat(countRows("document_type", "id", TYPE_DELETED_ONLY)).isEqualTo(1);
        assertThat(countRows("documents", "document_type_id", TYPE_DELETED_ONLY)).isEqualTo(1);
    }

    @Test
    @DisplayName("DELETE free type -> 204, row and metadata definitions gone")
    void whenDeleteFreeType_thenReturn204AndCleanRows() throws Exception {
        mockMvc.perform(delete(ENDPOINT + "/" + TYPE_FREE)
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN")))
                .andExpect(status().isNoContent());

        assertThat(countRows("document_type", "id", TYPE_FREE)).isZero();
        assertThat(countRows("metadata_definition", "document_type_id", TYPE_FREE)).isZero();
    }
}
