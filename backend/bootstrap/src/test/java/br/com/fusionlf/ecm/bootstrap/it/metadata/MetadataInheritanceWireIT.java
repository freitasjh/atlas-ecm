package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Fio da herança de schema: o campo efetivo devolvido ao cliente precisa dizer de onde veio.
 * Sem isso o front oferece "Remover campo" para um campo do pai e recebe 404 contratual.
 */
class MetadataInheritanceWireIT extends AbstractIT {

    private static final String ENDPOINT = "/internal/types";
    private static final UUID PARENT = UUID.fromString("c1000000-0000-4000-8000-000000000001");
    private static final UUID CHILD = UUID.fromString("c1000000-0000-4000-8000-000000000002");
    private static final UUID FIELD_PARENT = UUID.fromString("c1000000-0000-4000-8000-000000000011");
    private static final UUID FIELD_CHILD = UUID.fromString("c1000000-0000-4000-8000-000000000012");

    private final ObjectMapper objectMapper = new ObjectMapper();
    private String token;

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        token = bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status, parent_type_id) "
                        + "VALUES (?, ?, 'TIPO_PAI', 'Tipo pai', 'ACTIVE', NULL), "
                        + "(?, ?, 'TIPO_FILHO', 'Tipo filho', 'ACTIVE', ?)",
                PARENT, FIXTURE_COMPANY, CHILD, FIXTURE_COMPANY, PARENT);
        insertField(FIELD_PARENT, PARENT, "CAMPO_PAI", 0);
        insertField(FIELD_CHILD, CHILD, "CAMPO_PROPRIO", 1);
    }

    private void insertField(UUID id, UUID typeId, String key, int ordinal) {
        jdbcTemplate.update("INSERT INTO metadata_definition (id, document_type_id, field_key, label, field_type, "
                        + "is_required, ordinal, is_multi, searchable, value_rules) "
                        + "VALUES (?, ?, ?, ?, 'TEXT', FALSE, ?, FALSE, FALSE, '{}'::jsonb)",
                id, typeId, key, key, ordinal);
    }

    private JsonNode field(MvcResult result, String key) throws Exception {
        JsonNode fields = objectMapper.readTree(result.getResponse().getContentAsString()).get("fields");
        for (JsonNode field : fields) {
            if (key.equals(field.get("key").asText())) {
                return field;
            }
        }
        throw new AssertionError("campo ausente: " + key);
    }

    @Test
    @DisplayName("GET child -> inherited field carries originTypeId; own field stays removable")
    void whenGetChild_thenInheritedFieldCarriesOrigin() throws Exception {
        MvcResult result = mockMvc.perform(get(ENDPOINT + "/" + CHILD).header("Authorization", token))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode inherited = field(result, "CAMPO_PAI");
        assertThat(inherited.get("inherited").asBoolean()).isTrue();
        assertThat(inherited.get("originTypeId").asText()).isEqualTo(PARENT.toString());

        JsonNode own = field(result, "CAMPO_PROPRIO");
        assertThat(own.get("inherited").asBoolean()).isFalse();
        assertThat(own.get("originTypeId").isNull()).isTrue();
    }

    @Test
    @DisplayName("GET parent -> own field is not inherited")
    void whenGetParent_thenFieldIsNotInherited() throws Exception {
        MvcResult result = mockMvc.perform(get(ENDPOINT + "/" + PARENT).header("Authorization", token))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode own = field(result, "CAMPO_PAI");
        assertThat(own.get("inherited").asBoolean()).isFalse();
        assertThat(own.get("originTypeId").isNull()).isTrue();
    }

    @Test
    @DisplayName("DELETE inherited field -> 404 FIELD_NOT_FOUND; own field -> 204")
    void whenDeleteFields_thenInheritedIs404AndOwnIs204() throws Exception {
        mockMvc.perform(delete(ENDPOINT + "/" + CHILD + "/fields/CAMPO_PAI")
                        .header("Authorization", token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FIELD_NOT_FOUND"));

        mockMvc.perform(delete(ENDPOINT + "/" + CHILD + "/fields/CAMPO_PROPRIO")
                        .header("Authorization", token))
                .andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM metadata_definition WHERE id = ? AND deprecated_at IS NOT NULL",
                Integer.class, FIELD_CHILD)).isEqualTo(1);
    }
}
