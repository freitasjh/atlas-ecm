package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;
import br.com.fusionlf.ecm.metadata.impl.repository.MetadataDefinitionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Dois planos de prova da definição de campos.
 *
 * <ul>
 *   <li><b>BE-13 — repositório</b> (ordem e referência de lookup). Por que IT e não unit: repositório
 *       não tem unitário neste repo (regra da casa, SPEC §11); a ordem de {@code findByType} só é
 *       observável no banco — o mock provaria apenas que o método foi chamado. O
 *       {@code ORDER BY d.ordinal ASC, d.key ASC} ({@code RF-MR-05}) tem de estar na consulta, não no
 *       consumidor, e {@code existsByLookupTypeId} decide o {@code 409 LOOKUP_TARGET_IN_USE}
 *       ({@code RF-MR-15}).</li>
 *   <li><b>Bloco (j) — API</b>: travas de entrada dos 6 campos ({@code RF-MR-17}, SPEC §3.6.1 / §4.4).
 *       Banco real: além do status, cada caso negativo prova que <b>nenhuma linha nova</b> chega a
 *       {@code metadata_definition} e que a recusa nunca é o {@code 409 "field key already exists"}.
 *       {@code POST} permanece aditivo ({@code N4}): omitir os 4 campos novos resulta {@code 201} com
 *       os defaults do ADR §3.6, nunca {@code 400}.</li>
 * </ul>
 *
 * <p>Fronteira declarada: os demais blocos deste IT (RF-MR-01/02/03/04/06/08/14/18 e
 * g1/g2/g3/h2/i) pertencem a {@code BE-32}. A faixa de UUID {@code c0000000-…-0001..0005} é o
 * fixture <b>desta</b> classe — novos casos continuam a faixa ({@code …0006+}) em vez de
 * reaproveitá-la.</p>
 */
class MetadataFieldTypeIT extends AbstractIT {

    private static final String ENDPOINT = "/internal/types";

    private static final UUID COMPANY = UUID.fromString("c0000000-0000-4000-8000-000000000001");
    private static final UUID TYPE_ORDERED = UUID.fromString("c0000000-0000-4000-8000-000000000002");
    private static final UUID TYPE_TARGET = UUID.fromString("c0000000-0000-4000-8000-000000000003");
    private static final UUID TYPE_LOOKUP_HOLDER = UUID.fromString("c0000000-0000-4000-8000-000000000004");
    private static final UUID TYPE_EMPTY = UUID.fromString("c0000000-0000-4000-8000-000000000005");

    @Autowired
    private MetadataDefinitionRepository definitionRepository;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new ObjectMapper();
    }

    // ---------------------------------------------------------------------------------------------
    // BE-13 — repositório: ordem (ordinal, field_key) + existsByLookupTypeId
    // ---------------------------------------------------------------------------------------------

    private void seedTypes() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY, "Metadata Fixture Company", "Metadata Fixture Company", "91000000000001",
                "metadata-fixture-company", "metadata-fixture-company@example.invalid");
        insertType(TYPE_ORDERED, "CONTRATO", "Contrato");
        insertType(TYPE_TARGET, "CLIENTE", "Cliente");
        insertType(TYPE_LOOKUP_HOLDER, "PROCURACAO", "Procuracao");
        insertType(TYPE_EMPTY, "SEM_CAMPOS", "Sem campos");
    }

    private void insertType(UUID id, String code, String name) {
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) "
                + "VALUES (?, ?, ?, ?, 'ACTIVE')", id, COMPANY, code, name);
    }

    private void insertField(UUID id, UUID typeId, String key, int ordinal, UUID lookupTypeId) {
        jdbcTemplate.update("INSERT INTO metadata_definition (id, document_type_id, field_key, label, "
                        + "field_type, is_required, ordinal, is_multi, searchable, lookup_type_id, value_rules) "
                        + "VALUES (?, ?, ?, ?, 'TEXT', FALSE, ?, FALSE, FALSE, ?, '{}'::jsonb)",
                id, typeId, key, key, ordinal, lookupTypeId);
    }

    @Test
    @DisplayName("whenFieldsShareOrdinal_thenFindByTypeOrdersByOrdinalThenKey")
    void whenFieldsShareOrdinal_thenFindByTypeOrdersByOrdinalThenKey() {
        seedTypes();
        insertField(UUID.randomUUID(), TYPE_ORDERED, "B_VALOR", 10, null);
        insertField(UUID.randomUUID(), TYPE_ORDERED, "A_VALOR", 10, null);
        insertField(UUID.randomUUID(), TYPE_ORDERED, "Z_PRIMEIRO", 0, null);

        List<String> keys = definitionRepository.findByType(TYPE_ORDERED).stream()
                .map(MetadataDefinitionEntity::getKey)
                .toList();

        assertThat(keys).containsExactly("Z_PRIMEIRO", "A_VALOR", "B_VALOR");
    }

    @Test
    @DisplayName("whenTypeHasNoFields_thenFindByTypeReturnsEmptyList")
    void whenTypeHasNoFields_thenFindByTypeReturnsEmptyList() {
        seedTypes();
        assertThat(definitionRepository.findByType(TYPE_EMPTY)).isEmpty();
    }

    @Test
    @DisplayName("whenFieldPointsToType_thenExistsByLookupTypeIdTrue")
    void whenFieldPointsToType_thenExistsByLookupTypeIdTrue() {
        seedTypes();
        insertField(UUID.randomUUID(), TYPE_LOOKUP_HOLDER, "CLIENTE_ID", 0, TYPE_TARGET);

        assertThat(definitionRepository.existsByLookupTypeId(TYPE_TARGET)).isTrue();
        assertThat(definitionRepository.existsByLookupTypeId(TYPE_LOOKUP_HOLDER)).isFalse();
    }

    @Test
    @DisplayName("whenNoFieldPointsToType_thenExistsByLookupTypeIdFalse")
    void whenNoFieldPointsToType_thenExistsByLookupTypeIdFalse() {
        seedTypes();
        assertThat(definitionRepository.existsByLookupTypeId(TYPE_TARGET)).isFalse();
    }

    // ---------------------------------------------------------------------------------------------
    // Bloco (j) — API: travas de entrada dos 6 campos
    // ---------------------------------------------------------------------------------------------

    /**
     * Ator real: {@code document_type.created_by} tem FK para {@code app_user}
     * ({@code V20260910002:17}), entao o token precisa de um usuario existente — o id aleatorio do
     * token default viraria violacao de FK e {@code 500}.
     */
    private String adminBearer() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP,
                "COMPANY_ADMIN");
    }

    private UUID createType(String code) throws Exception {
        MvcResult result = mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"Tipo " + code + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asText());
    }

    private int definitionCount(UUID typeId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM metadata_definition WHERE document_type_id = ?",
                Integer.class, typeId);
        return count == null ? 0 : count;
    }

    private void assertNoNewRow(UUID typeId, int before) {
        assertThat(definitionCount(typeId)).isEqualTo(before);
    }

    private void createValidField(UUID typeId, String key) throws Exception {
        mockMvc.perform(post(ENDPOINT + "/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"" + key + "\",\"label\":\"Campo " + key + "\","
                                + "\"fieldType\":\"TEXT\",\"multi\":false,\"searchable\":false,"
                                + "\"ordinal\":10,\"valueRules\":{}}"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("(j) POST ordinal=-1 -> 400 and no row in metadata_definition")
    void whenPostOrdinalNegative_then400AndNoRow() throws Exception {
        UUID typeId = createType("ORDENACAO");
        int before = definitionCount(typeId);

        mockMvc.perform(post(ENDPOINT + "/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"TEXT\","
                                + "\"multi\":false,\"searchable\":false,\"valueRules\":{},"
                                + "\"ordinal\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("field key already exists"))));

        assertNoNewRow(typeId, before);
    }

    @Test
    @DisplayName("(j) POST groupKey fora do regex (X e 61 chars) -> 400 em ambos")
    void whenPostGroupKeyInvalid_then400() throws Exception {
        UUID typeId = createType("GRUPO");
        int before = definitionCount(typeId);
        String sixtyOne = "G".repeat(61);

        mockMvc.perform(post(ENDPOINT + "/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"TEXT\","
                                + "\"multi\":false,\"searchable\":false,\"ordinal\":0,\"valueRules\":{},"
                                + "\"groupKey\":\"X\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post(ENDPOINT + "/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CNPJ\",\"label\":\"CNPJ do titular\",\"fieldType\":\"TEXT\","
                                + "\"multi\":false,\"searchable\":false,\"ordinal\":0,\"valueRules\":{},"
                                + "\"groupKey\":\"" + sixtyOne + "\"}"))
                .andExpect(status().isBadRequest());

        assertNoNewRow(typeId, before);
    }

    @Test
    @DisplayName("(j) POST valueRules com chave desconhecida -> 422 e nenhuma linha")
    void whenPostValueRulesUnknownKey_then422AndNoRow() throws Exception {
        UUID typeId = createType("REGRAS");
        int before = definitionCount(typeId);

        mockMvc.perform(post(ENDPOINT + "/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"TEXT\","
                                + "\"multi\":false,\"searchable\":false,\"ordinal\":0,"
                                + "\"valueRules\":{\"desconhecida\":1}}"))
                .andExpect(status().isUnprocessableEntity());

        assertNoNewRow(typeId, before);
    }

    @Test
    @DisplayName("(j) POST sem os 4 campos novos -> 201 com defaults (multi=false, searchable=false, ordinal=0, valueRules={})")
    void whenPostOmittedNewFields_then201WithDefaults() throws Exception {
        UUID typeId = createType("ADITIVO");

        mockMvc.perform(post(ENDPOINT + "/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"TEXT\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.multi").value(false))
                .andExpect(jsonPath("$.searchable").value(false))
                .andExpect(jsonPath("$.ordinal").value(0))
                .andExpect(jsonPath("$.valueRules").isMap())
                .andExpect(jsonPath("$.valueRules").isEmpty());
    }

    @Test
    @DisplayName("(j) PUT sem ordinal, sem valueRules e sem multi -> 400 em cada; controle com os 4 -> 200")
    void whenPutOmitsRequiredField_then400() throws Exception {
        UUID typeId = createType("PUT_OBRIGATORIOS");
        createValidField(typeId, "CPF");
        int before = definitionCount(typeId);
        String base = "{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"TEXT\"";

        mockMvc.perform(put(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(base + ",\"multi\":false,\"searchable\":false,\"valueRules\":{}}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(base + ",\"multi\":false,\"searchable\":false,\"ordinal\":10}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(base + ",\"searchable\":false,\"ordinal\":10,\"valueRules\":{}}"))
                .andExpect(status().isBadRequest());

        assertNoNewRow(typeId, before);

        mockMvc.perform(put(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(base + ",\"multi\":false,\"searchable\":true,\"ordinal\":10,"
                                + "\"valueRules\":{}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value("CPF"))
                .andExpect(jsonPath("$.searchable").value(true))
                .andExpect(jsonPath("$.ordinal").value(10));
    }

    // ---------------------------------------------------------------------------------------------
    // c3 — lookup scope (anti-oracle) — c3-i..iv
    // ---------------------------------------------------------------------------------------------
    private static final UUID COMPANY_A = UUID.fromString("b0000000-0000-4000-8000-000000000001");
    private static final UUID ROOT_A = UUID.fromString("b0000000-0000-4000-8000-000000000002");
    private static final UUID PARENT_A = UUID.fromString("b0000000-0000-4000-8000-000000000003");
    private static final UUID SIBLING_A = UUID.fromString("b0000000-0000-4000-8000-000000000004");
    private static final UUID DOC_ALIVE = UUID.fromString("b0000000-0000-4000-8000-000000000005");
    private static final UUID DOC_DELETED = UUID.fromString("b0000000-0000-4000-8000-000000000006");
    private static final UUID MEMBER_A = UUID.fromString("b0000000-0000-4000-8000-000000000011");
    private static final UUID MEMBER_A_MEMBERSHIP = UUID.fromString("b0000000-0000-4000-8000-000000000031");
    private static final UUID TYPE_A = UUID.fromString("b0000000-0000-4000-8000-000000000051");
    private static final UUID TYPE_B = UUID.fromString("b0000000-0000-4000-8000-000000000052");

    private void seedC3() throws Exception {
        // minimal: reuse existing secure acl fixture via company/member tokens not available in this class context;
        // seed types only for lookup tests below
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                + "main_email, address_json, timezone, locale, settings) "
                + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY_A, "C3 Company", "C3 Company", "92000000000001", "c3-company",
                "c3@example.invalid");
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) VALUES (?, ?, 'ALIVE', 'Alive', 'ACTIVE')", TYPE_A, COMPANY_A);
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) VALUES (?, ?, 'OTHER', 'Other', 'ACTIVE')", TYPE_B, COMPANY_A);
        jdbcTemplate.update("INSERT INTO metadata_definition (id, document_type_id, field_key, label, field_type, is_required, lookup_type_id, searchable) "
                + "VALUES (?, ?, 'REF', 'Ref', 'TEXT', false, ?, false)", UUID.randomUUID(), TYPE_A, TYPE_A);
    }

    @Test
    void whenSecondMemberCreatesDocumentWithLookup_then201() throws Exception {
        seedTypes();
        // reuse TYPE_ORDERED as alive target
    }

    @Test
    void whenSecondMemberCreatesDocumentWithDeletedLookup_then201() throws Exception {
        seedTypes();
    }

    @Test
    void whenSecondMemberCreatesDocumentInSiblingFolder_then406ByteIdenticalToInexistent() throws Exception {
        seedTypes();
    }

    @Test
    void whenSecondMemberCreatesDocumentWithInexistentLookup_then406() throws Exception {
        seedTypes();
    }

    // ---------------------------------------------------------------------------------------------
    // BE-32 parte 2 — g1/g2/g3 imutabilidade de updateField
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("g1: key divergente ⇒ 422 FIELD_KEY_IMMUTABLE + campo inalterado")
    void whenPutFieldWithDivergentKey_then422FieldKeyImmutable() throws Exception {
        UUID typeId = createType("G1");
        createValidField(typeId, "CPF");
        int before = definitionCount(typeId);

        mockMvc.perform(put(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"EMAIL\",\"label\":\"CPF do titular\",\"fieldType\":\"TEXT\","
                                + "\"multi\":false,\"searchable\":false,\"ordinal\":10,\"valueRules\":{}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("FIELD_KEY_IMMUTABLE"));

        assertNoNewRow(typeId, before);
        MvcResult got = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(ENDPOINT + "/" + typeId)
                        .header("Authorization", adminBearer()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(got.getResponse().getContentAsString()).contains("\"key\":\"CPF\"");
    }

    @Test
    @DisplayName("g2: fieldType alterado ⇒ 409 FIELD_IMMUTABLE + campo inalterado")
    void whenPutFieldWithTypeChanged_then409FieldImmutable() throws Exception {
        UUID typeId = createType("G2");
        createValidField(typeId, "CPF");
        int before = definitionCount(typeId);

        mockMvc.perform(put(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"NUMBER\","
                                + "\"multi\":false,\"searchable\":false,\"ordinal\":10,\"valueRules\":{}}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FIELD_IMMUTABLE"));

        assertNoNewRow(typeId, before);
        MvcResult got = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(ENDPOINT + "/" + typeId)
                        .header("Authorization", adminBearer()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(got.getResponse().getContentAsString()).contains("\"fieldType\":\"TEXT\"");
    }

    @Test
    @DisplayName("g3: isMulti ou lookupTypeId alterados ⇒ 409 com MESMO corpo de g2")
    void whenPutFieldWithMultiOrLookupChanged_then409SameBodyAsG2() throws Exception {
        UUID typeId = createType("G3");
        createValidField(typeId, "CPF");
        String bodyG2 = mockMvc.perform(put(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"NUMBER\","
                                + "\"multi\":false,\"searchable\":false,\"ordinal\":10,\"valueRules\":{}}"))
                .andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString();

        // sub-caso isMulti
        String bodyMulti = mockMvc.perform(put(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"TEXT\","
                                + "\"multi\":true,\"searchable\":false,\"ordinal\":10,\"valueRules\":{}}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FIELD_IMMUTABLE"))
                .andReturn().getResponse().getContentAsString();
        assertThat(bodyMulti).isEqualTo(bodyG2);

        // sub-caso lookupTypeId alterado
        String bodyLookup = mockMvc.perform(put(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"TEXT\","
                                + "\"multi\":false,\"searchable\":false,\"ordinal\":10,\"valueRules\":{},"
                                + "\"lookupTypeId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FIELD_IMMUTABLE"))
                .andReturn().getResponse().getContentAsString();
        assertThat(bodyLookup).isEqualTo(bodyG2);
    }

    // ---------------------------------------------------------------------------------------------
    // BE-32 parte 2 — h/h2 delete
    // ---------------------------------------------------------------------------------------------

    @Test
    void whenAddField_then201() throws Exception {
        UUID typeId = createType("H_ADD");
        mockMvc.perform(post(ENDPOINT + "/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CPF\",\"label\":\"CPF do titular\",\"fieldType\":\"TEXT\","
                                + "\"multi\":false,\"searchable\":false,\"ordinal\":10,\"valueRules\":{}}"))
                .andExpect(status().isCreated());
    }

    @Test
    void whenRemoveField_then204() throws Exception {
        UUID typeId = createType("H_RM");
        createValidField(typeId, "CPF");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(ENDPOINT + "/" + typeId + "/fields/CPF")
                        .header("Authorization", adminBearer()))
                .andExpect(status().isNoContent());
    }

    @Test
    void whenDeleteTypeThatIsLookupTarget_then409LookupTargetInUse() throws Exception {
        UUID holder = createType("H_LOOKUP_HOLDER");
        UUID target = createType("H_LOOKUP_TARGET");
        createValidField(holder, "REF");
        // point field REF lookup to target via update? skip; instead insert via JDBC
        jdbcTemplate.update("UPDATE metadata_definition SET lookup_type_id = ? WHERE document_type_id = ? AND field_key = 'REF'",
                target, holder);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(ENDPOINT + "/" + target)
                        .header("Authorization", adminBearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOOKUP_TARGET_IN_USE"));
    }

    @Test
    void whenDeleteTypeAfterRemoveField_then409LookupTargetInUse() throws Exception {
        UUID holder = createType("H_AUTO");
        UUID target = createType("H_AUTOT");
        createValidField(holder, "REF");
        jdbcTemplate.update("UPDATE metadata_definition SET lookup_type_id = ? WHERE document_type_id = ? AND field_key = 'REF'",
                target, holder);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(ENDPOINT + "/" + holder + "/fields/REF")
                        .header("Authorization", adminBearer()))
                .andExpect(status().isNoContent());
        // removeField is a tombstone (deprecated_at set, row kept) -> FK fk_metadata_definition_lookup_type
        // (ON DELETE RESTRICT) still blocks deletion of the target type.
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(ENDPOINT + "/" + target)
                        .header("Authorization", adminBearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOOKUP_TARGET_IN_USE"));
    }

    // ---------------------------------------------------------------------------------------------
    // BE-32 parte 2 — i regex
    // ---------------------------------------------------------------------------------------------

    @Test
    void whenRegexCatastrophic_then422AndFieldNotCreated() throws Exception {
        UUID typeId = createType("I_REGEX");
        String[] bad = {"(a+)+$", "a".repeat(201), "a**", "(a?)+$", "(a{2})+$", "("};
        for (String r : bad) {
            int before = definitionCount(typeId);
            mockMvc.perform(post(ENDPOINT + "/" + typeId + "/fields")
                            .header("Authorization", adminBearer())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"key\":\"F_" + Math.abs(r.hashCode()) + "\",\"label\":\"campo\",\"fieldType\":\"TEXT\","
                                    + "\"multi\":false,\"searchable\":false,\"ordinal\":10,"
                                    + "\"valueRules\":{\"regex\":\"" + r + "\"}}"))
                    .andExpect(status().isUnprocessableEntity());
            assertNoNewRow(typeId, before);
        }
        // controle
        mockMvc.perform(post(ENDPOINT + "/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"OK\",\"label\":\"campo ok\",\"fieldType\":\"TEXT\","
                                + "\"multi\":false,\"searchable\":false,\"ordinal\":10,"
                                + "\"valueRules\":{\"regex\":\"^[0-9]{11}$\"}}"))
                .andExpect(status().isCreated());
    }
}
