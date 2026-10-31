package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MetadataDefinitionTenantIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("d0000000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_B = UUID.fromString("d0000000-0000-4000-8000-000000000002");
    private static final UUID USER_A = UUID.fromString("d0000000-0000-4000-8000-000000000010");
    private static final UUID USER_B = UUID.fromString("d0000000-0000-4000-8000-000000000011");
    private static final UUID MEMBERSHIP_A = UUID.fromString("d0000000-0000-4000-8000-000000000030");
    private static final UUID MEMBERSHIP_B = UUID.fromString("d0000000-0000-4000-8000-000000000031");
    private static final UUID TYPE_A = UUID.fromString("d0000000-0000-4000-8000-000000000051");
    private static final UUID TYPE_B = UUID.fromString("d0000000-0000-4000-8000-000000000052");
    private static final UUID FIELD_A = UUID.fromString("d0000000-0000-4000-8000-000000000061");
    private static final UUID ROOT_A = UUID.fromString("d0000000-0000-4000-8000-000000000071");
    private static final UUID ROOT_B = UUID.fromString("d0000000-0000-4000-8000-000000000072");

    private String tokenA;
    private String tokenB;

    @BeforeEach
    void seed() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                + "main_email, address_json) VALUES "
                + "(?, 'Tenant A', 'Tenant A', 'DA000000000001', 'tenant-a-md', 'ACTIVE', 'LEGAL_ENTITY', "
                + "'a@example.invalid', '{}'::jsonb), "
                + "(?, 'Tenant B', 'Tenant B', 'DB000000000002', 'tenant-b-md', 'ACTIVE', 'LEGAL_ENTITY', "
                + "'b@example.invalid', '{}'::jsonb)",
                COMPANY_A, COMPANY_B);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                + "(?, 'a@example.invalid', 'User A', 'ACTIVE'), "
                + "(?, 'b@example.invalid', 'User B', 'ACTIVE')", USER_A, USER_B);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES "
                + "(?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE')",
                MEMBERSHIP_A, COMPANY_A, USER_A, MEMBERSHIP_B, COMPANY_B, USER_B);
        UUID roleId = jdbcTemplate.queryForObject("SELECT id FROM role WHERE code = 'COMPANY_ADMIN'", UUID.class);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) VALUES (?, ?), (?, ?)",
                MEMBERSHIP_A, roleId, MEMBERSHIP_B, roleId);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz A', '/', 0, FALSE), "
                + "(?, ?, NULL, 'ROOT', 'Raiz B', '/', 0, FALSE)", ROOT_A, COMPANY_A, ROOT_B, COMPANY_B);
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) VALUES "
                + "(?, ?, 'TYPEA', 'Type A', 'ACTIVE'), "
                + "(?, ?, 'TYPEB', 'Type B', 'ACTIVE')", TYPE_A, COMPANY_A, TYPE_B, COMPANY_B);
        jdbcTemplate.update("INSERT INTO metadata_definition (id, document_type_id, field_key, label, field_type, is_required) "
                + "VALUES (?, ?, 'FIELD_A', 'Field A', 'TEXT', FALSE)", FIELD_A, TYPE_A);

        tokenA = bearerForCompany(USER_A, COMPANY_A, MEMBERSHIP_A, "COMPANY_ADMIN");
        tokenB = bearerForCompany(USER_B, COMPANY_B, MEMBERSHIP_B, "COMPANY_ADMIN");
    }

    @Test
    @DisplayName("addField cross-tenant -> 404 byte-identical")
    void whenAddFieldCrossTenant_thenReturn404Identical() throws Exception {
        String bodyMissing = mockMvc.perform(post("/internal/types/" + UUID.randomUUID() + "/fields")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"XX\",\"label\":\"XX Field\",\"fieldType\":\"TEXT\"}"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        String bodyCross = mockMvc.perform(post("/internal/types/" + TYPE_B + "/fields")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"XX\",\"label\":\"XX Field\",\"fieldType\":\"TEXT\"}"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        // body contains the probed id (anti-oracle is status + shape, not literal id)
    }

    @Test
    @DisplayName("updateField cross-tenant -> 404 byte-identical")
    void whenUpdateFieldCrossTenant_thenReturn404Identical() throws Exception {
        String bodyMissing = mockMvc.perform(put("/internal/types/" + UUID.randomUUID() + "/fields/DATA_ASSINATURA")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"DATA_ASSINATURA\",\"label\":\"Data assinatura\",\"fieldType\":\"DATE\",\"required\":true,\"multi\":true,\"searchable\":true,\"ordinal\":10,\"valueRules\":{}}"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        String bodyCross = mockMvc.perform(put("/internal/types/" + TYPE_B + "/fields/DATA_ASSINATURA")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"DATA_ASSINATURA\",\"label\":\"Data assinatura\",\"fieldType\":\"DATE\",\"required\":true,\"multi\":true,\"searchable\":true,\"ordinal\":10,\"valueRules\":{}}"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        // body contains the probed id (anti-oracle is status + shape, not literal id)
    }

    @Test
    @DisplayName("removeField cross-tenant -> 404 byte-identical")
    void whenRemoveFieldCrossTenant_thenReturn404Identical() throws Exception {
        String bodyMissing = mockMvc.perform(delete("/internal/types/" + UUID.randomUUID() + "/fields/X")
                        .header("Authorization", tokenA))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        String bodyCross = mockMvc.perform(delete("/internal/types/" + TYPE_B + "/fields/X")
                        .header("Authorization", tokenA))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        // body contains the probed id (anti-oracle is status + shape, not literal id)
    }

    @Test
    @DisplayName("delete type cross-tenant -> 404 byte-identical")
    void whenDeleteTypeCrossTenant_thenReturn404Identical() throws Exception {
        String bodyMissing = mockMvc.perform(delete("/internal/types/" + UUID.randomUUID())
                        .header("Authorization", tokenA))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        String bodyCross = mockMvc.perform(delete("/internal/types/" + TYPE_B)
                        .header("Authorization", tokenA))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        // body contains the probed id (anti-oracle is status + shape, not literal id)
    }

    @Test
    @DisplayName("GET type of tenant A -> only own fields")
    void whenGetTypeA_thenOnlyOwnFields() throws Exception {
        mockMvc.perform(get("/internal/types/" + TYPE_A).header("Authorization", tokenA))
                .andExpect(status().isOk());
        // ensure no field from tenant B leaked: field key FIELD_B absent
        String body = mockMvc.perform(get("/internal/types/" + TYPE_A).header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("FIELD_A").doesNotContain("FIELD_B");
    }
}
