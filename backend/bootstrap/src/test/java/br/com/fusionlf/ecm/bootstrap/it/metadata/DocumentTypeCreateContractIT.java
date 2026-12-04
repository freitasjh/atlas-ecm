package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /internal/types against the real service, filter chain and PostgreSQL — no mocked service.
 */
class DocumentTypeCreateContractIT extends AbstractIT {

    private static final UUID COMPANY = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    private static final UUID USER = UUID.fromString("e0000000-0000-4000-8000-000000000010");
    private static final UUID MEMBERSHIP = UUID.fromString("e0000000-0000-4000-8000-000000000030");

    private static final String VALID_BODY = """
            {"code":"qa_schema_type","name":"QA Schema Type","description":"Contract IT",
             "schema":{"fields":[{"key":"departamento","label":"Departamento","type":"TEXT","options":[]}]}}
            """;

    private String adminToken;
    private String memberToken;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void seed() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                + "main_email, address_json) VALUES "
                + "(?, 'Contract Tenant', 'Contract Tenant', 'E000000000001', 'contract-tenant', "
                + "'ACTIVE', 'LEGAL_ENTITY', 'contract@example.invalid', '{}'::jsonb)", COMPANY);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                + "(?, 'contract-admin@example.invalid', 'Contract Admin', 'ACTIVE')", USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES "
                + "(?, ?, ?, 'ACTIVE')", MEMBERSHIP, COMPANY, USER);
        UUID roleId = jdbcTemplate.queryForObject("SELECT id FROM role WHERE code = 'COMPANY_ADMIN'", UUID.class);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) VALUES (?, ?)",
                MEMBERSHIP, roleId);
        adminToken = bearerForCompany(USER, COMPANY, MEMBERSHIP, "COMPANY_ADMIN");
        memberToken = bearerForCompany(USER, COMPANY, MEMBERSHIP, "COMPANY_MEMBER");
    }

    private int countRows(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table
                + " WHERE document_type_id IN (SELECT id FROM document_type WHERE company_id = ?)",
                Integer.class, COMPANY);
    }

    @Test
    @DisplayName("POST schema.fields -> 201 flat fields, one metadata_definition row and v1 snapshot with fields []")
    void whenCreateWithSchemaFields_thenPersistFieldsAndRecordV1() throws Exception {
        String body = mockMvc.perform(post("/internal/types")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fields[0].key").value("DEPARTAMENTO"))
                .andExpect(jsonPath("$.fields[0].fieldType").value("TEXT"))
                .andExpect(jsonPath("$.fieldCount").value(1))
                .andReturn().getResponse().getContentAsString();
        String typeId = objectMapper.readTree(body).get("id").asText();

        assertThat(countRows("metadata_definition")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM document_type_schema_history "
                + "WHERE document_type_id = ? AND schema_version = 1", Integer.class,
                UUID.fromString(typeId))).isEqualTo(1);

        mockMvc.perform(get("/internal/types/" + typeId + "/schema-history/1")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schemaVersion").value(1))
                .andExpect(jsonPath("$.fields").isEmpty());
    }

    @Test
    @DisplayName("POST schema field missing type -> 400 and no write (@Valid cascades into schema.fields)")
    void whenNestedFieldInvalid_then400AndNoWrite() throws Exception {
        String invalid = """
                {"code":"qa_schema_type","name":"QA Schema Type",
                 "schema":{"fields":[{"key":"departamento","label":"Departamento"}]}}
                """;

        mockMvc.perform(post("/internal/types")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalid))
                .andExpect(status().isBadRequest());

        assertThat(countRows("metadata_definition")).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_type WHERE company_id = ?", Integer.class, COMPANY)).isZero();
    }

    @Test
    @DisplayName("POST without TYPE_WRITE -> 403 and no write")
    void whenRoleLacksWritePermission_then403AndNoWrite() throws Exception {
        mockMvc.perform(post("/internal/types")
                        .header("Authorization", memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isForbidden());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_type WHERE company_id = ?", Integer.class, COMPANY)).isZero();
    }

    @Test
    @DisplayName("POST without tenant scope -> 404 and no write")
    void whenNoTenantScope_then404AndNoWrite() throws Exception {
        mockMvc.perform(post("/internal/types")
                        .header("Authorization", bearerWithoutCompany("COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isNotFound());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_type WHERE company_id = ?", Integer.class, COMPANY)).isZero();
    }

    @Test
    @DisplayName("POST duplicate field key -> 409 and real transaction rollback of the first flushed field")
    void whenDuplicateFieldKey_then409AndRollback() throws Exception {
        String duplicated = """
                {"code":"qa_schema_type","name":"QA Schema Type",
                 "schema":{"fields":[
                   {"key":"departamento","label":"Departamento","type":"TEXT"},
                   {"key":"departamento","label":"Duplicado","type":"TEXT"}]}}
                """;

        mockMvc.perform(post("/internal/types")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicated))
                .andExpect(status().isConflict());

        assertThat(countRows("metadata_definition")).isZero();
        assertThat(countRows("document_type_schema_history")).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_type WHERE company_id = ?", Integer.class, COMPANY)).isZero();
    }
}
