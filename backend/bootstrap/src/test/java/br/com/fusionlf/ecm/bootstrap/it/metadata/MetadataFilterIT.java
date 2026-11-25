package br.com.fusionlf.ecm.bootstrap.it.metadata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.filter.MetadataPredicateResolver;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.security.impl.web.advice.GlobalExceptionHandler;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-05b / ADR-003 §7.2. Fátias implementadas até BE-04: (a), (b), (c), (d), (e), (f), (g),
 * (h), (i), (j) e (l). BE-05 acrescenta (k) — não-regressão do caminho sem metadado.
 *
 * <p>Em BE-02 o resolvedor ainda não está ligado ao filtro HTTP (isso é BE-04), então os
 * casos de resolução usam um probe standalone sobre o bean real do resolvedor e o advice real.
 * Assim o contrato 404/422 é provado antes da fiação, sem tocar no controller de produção.</p>
 */
class MetadataFilterIT extends AbstractIT {

    private static final String FIELD = "CPF";
    private static final String VALUE = "ALVO";
    private static final UUID TYPE_ID = UUID.fromString("c05b0000-0000-4000-8000-000000000001");

    private static final UUID TENANT_A = UUID.fromString("c05b2000-0000-4000-8000-000000000001");
    private static final UUID TENANT_B = UUID.fromString("c05b2000-0000-4000-8000-000000000002");
    private static final UUID USER_A = UUID.fromString("c05b2000-0000-4000-8000-000000000011");
    private static final UUID MEMBERSHIP_A = UUID.fromString("c05b2000-0000-4000-8000-000000000031");
    private static final UUID CROSS_TYPE_ID = UUID.fromString("c05b2000-0000-4000-8000-000000000041");
    private static final UUID LOOKUP_TYPE_ID = UUID.fromString("c05b2000-0000-4000-8000-000000000042");
    private static final UUID CORRUPT_FOLDER_B = UUID.fromString("c05b2000-0000-4000-8000-000000000051");
    private static final UUID CORRUPT_DOCUMENT_B1 = UUID.fromString("c05b2000-0000-4000-8000-000000000052");
    private static final UUID CORRUPT_VERSION_B1 = UUID.fromString("c05b2000-0000-4000-8000-000000000053");
    private static final UUID CORRUPT_DOCUMENT_B2 = UUID.fromString("c05b2000-0000-4000-8000-000000000054");
    private static final UUID CORRUPT_VERSION_B2 = UUID.fromString("c05b2000-0000-4000-8000-000000000055");

    private static final UUID FILTER_ROOT_A = UUID.fromString("c05b3000-0000-4000-8000-000000000001");
    private static final UUID FILTER_FOLDER_A = UUID.fromString("c05b3000-0000-4000-8000-000000000002");
    private static final UUID FILTER_ROOT_B = UUID.fromString("c05b3000-0000-4000-8000-000000000003");
    private static final UUID FILTER_ADMIN_USER = UUID.fromString("c05b3000-0000-4000-8000-000000000011");
    private static final UUID FILTER_ADMIN_MEMBERSHIP = UUID.fromString("c05b3000-0000-4000-8000-000000000012");
    private static final UUID FILTER_B_ADMIN_USER = UUID.fromString("c05b3000-0000-4000-8000-000000000013");
    private static final UUID FILTER_B_ADMIN_MEMBERSHIP = UUID.fromString("c05b3000-0000-4000-8000-000000000014");
    private static final UUID FILTER_VISIBLE_1 = UUID.fromString("c05b3000-0000-4000-8000-000000000021");
    private static final UUID FILTER_VISIBLE_2 = UUID.fromString("c05b3000-0000-4000-8000-000000000022");
    private static final UUID FILTER_VISIBLE_3 = UUID.fromString("c05b3000-0000-4000-8000-000000000023");

    private static final String FIELD_NOT_SEARCHABLE_BODY =
            "{\"message\":\"METADATA_FIELD_NOT_SEARCHABLE\",\"status\":422,"
                    + "\"code\":\"METADATA_FIELD_NOT_SEARCHABLE\"}";
    private static final String VALUE_MISMATCH_BODY =
            "{\"message\":\"METADATA_VALUE_TYPE_MISMATCH\",\"status\":422,"
                    + "\"code\":\"METADATA_VALUE_TYPE_MISMATCH\"}";

    @Autowired
    private MetadataPredicateResolver resolver;

    @Autowired
    private GlobalExceptionHandler globalExceptionHandler;

    @Autowired
    private DocumentRepository documentRepository;

    private org.springframework.test.web.servlet.MockMvc resolverMvc;

    @Test
    @DisplayName("(a) par incompleto, par sem tipo, field inválido e value com 513 chars => 400")
    void whenMetadataCriteriaInvalid_then400WithoutContentTotalOrCode() throws Exception {
        // Par incompleto, nos dois sentidos.
        assertBadRequest(get("/internal/documents/filter").param("metadataField", FIELD));
        assertBadRequest(get("/internal/documents/filter").param("metadataValue", VALUE));
        // Par completo, mas sem documentTypeId.
        assertBadRequest(get("/internal/documents/filter")
                .param("metadataField", FIELD).param("metadataValue", VALUE));
        // Field fora de ^[A-Z0-9_]{2,80}$.
        assertBadRequest(get("/internal/documents/filter")
                .param("metadataField", "cpf-1").param("metadataValue", VALUE)
                .param("documentTypeId", TYPE_ID.toString()));
        // Value com 513 caracteres.
        assertBadRequest(get("/internal/documents/filter")
                .param("metadataField", FIELD).param("metadataValue", "x".repeat(513))
                .param("documentTypeId", TYPE_ID.toString()));
    }

    private void assertBadRequest(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.total").doesNotExist())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @org.junit.jupiter.api.BeforeEach
    void seedResolverFixture() {
        resetDatabase();
        seedTenants();
        resolverMvc = MockMvcBuilders.standaloneSetup(new ResolverProbe(resolver))
                .setControllerAdvice(globalExceptionHandler)
                .build();
    }

    @org.junit.jupiter.api.AfterEach
    void clearCompanyContext() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("(b) same UUID of another tenant or absent => byte-identical 404; no pair => 200")
    void whenTypeOutOfScope_thenUniform404AndLegacyPathUnchanged() throws Exception {
        // O mesmo UUID existe em B.
        String crossTenant = resolveExpectNotFound(CROSS_TYPE_ID);

        // O mesmo UUID deixa de existir: a resposta não pode mudar uma única byte.
        jdbcTemplate.update("DELETE FROM document_type WHERE id = ?", CROSS_TYPE_ID);
        String absent = resolveExpectNotFound(CROSS_TYPE_ID);
        assertThat(crossTenant).isEqualTo(absent).contains(CROSS_TYPE_ID.toString());

        // Sem o par de metadado, o documentTypeId de outro tenant mantém o caminho antigo.
        resetDatabase();
        seedSecureAclFixture();
        CompanyContext.clear();
        mockMvc.perform(get("/internal/documents/filter")
                        .param("documentTypeId", CROSS_TYPE_ID.toString())
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY,
                                FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    @DisplayName("(h) NUMBER/DATE/BOOLEAN typed; invalid => 422 without echo; ENUM/lookup stay text")
    void whenMetadataValueTypes_thenServerSideTyping() throws Exception {
        // Válidos: tipagem no servidor e JSON de containment.
        resolveOk("AMOUNT", "123.45", "{\"AMOUNT\":123.45}");
        resolveOk("DUE_DATE", "2026-11-17", "{\"DUE_DATE\":\"2026-11-17\"}");
        resolveOk("ACTIVE", "true", "{\"ACTIVE\":true}");

        // Inválidos: um único corpo 422, sem o valor submetido.
        resolveMismatch("AMOUNT", "abc-SECRET-NUMBER");
        resolveMismatch("DUE_DATE", "17/11/2026-SECRET");
        resolveMismatch("ACTIVE", "TRUE");
        resolveMismatch("ACTIVE", "1");
        resolveMismatch("ACTIVE", "0");

        // ENUM fora de options e lookup UUID inexistente seguem como texto, sem 422.
        resolveOk("STATUS", "FORA_DA_LISTA", "{\"STATUS\":\"FORA_DA_LISTA\"}");
        resolveOk("LOOKUP_ID", "11111111-1111-4111-8111-111111111111",
                "{\"LOOKUP_ID\":\"11111111-1111-4111-8111-111111111111\"}");
    }

    @Test
    @DisplayName("(i) tombstone field => 422 before and after searchable is turned back on by JDBC")
    void whenDeprecatedField_thenStillNotSearchable() throws Exception {
        String before = resolveExpectFieldNotSearchable("GONE");
        jdbcTemplate.update("UPDATE metadata_definition SET searchable = TRUE "
                + "WHERE document_type_id = ? AND field_key = 'GONE'", TYPE_ID);
        String after = resolveExpectFieldNotSearchable("GONE");

        assertThat(after).isEqualTo(before).isEqualTo(FIELD_NOT_SEARCHABLE_BODY);
    }

    private String resolveExpectNotFound(UUID documentTypeId) throws Exception {
        return resolverMvc.perform(resolveRequest(documentTypeId, FIELD, VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Document type not found: " + documentTypeId))
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.total").doesNotExist())
                .andReturn().getResponse().getContentAsString();
    }

    private void resolveOk(String fieldKey, String rawValue, String expectedJson) throws Exception {
        resolverMvc.perform(resolveRequest(TYPE_ID, fieldKey, rawValue))
                .andExpect(status().isOk())
                .andExpect(content().json(expectedJson));
    }

    private void resolveMismatch(String fieldKey, String rawValue) throws Exception {
        String body = resolverMvc.perform(resolveRequest(TYPE_ID, fieldKey, rawValue))
                .andExpect(status().isUnprocessableEntity())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).isEqualTo(VALUE_MISMATCH_BODY).doesNotContain(rawValue);
    }

    private String resolveExpectFieldNotSearchable(String fieldKey) throws Exception {
        String body = resolverMvc.perform(resolveRequest(TYPE_ID, fieldKey, "submitted-SECRET"))
                .andExpect(status().isUnprocessableEntity())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("submitted-SECRET");
        return body;
    }

    private MockHttpServletRequestBuilder resolveRequest(UUID documentTypeId,
                                                         String fieldKey, String rawValue) {
        return get("/probe/resolve")
                .param("companyId", TENANT_A.toString())
                .param("documentTypeId", documentTypeId.toString())
                .param("fieldKey", fieldKey)
                .param("rawValue", rawValue);
    }

    private void seedTenants() {
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json) VALUES "
                        + "(?, 'Tenant A05b', 'Tenant A05b', 'C05B000000001', 'tenant-c05b-a', 'ACTIVE', "
                        + "'LEGAL_ENTITY', 'c05b-a@example.invalid', '{}'::jsonb), "
                        + "(?, 'Tenant B05b', 'Tenant B05b', 'C05B000000002', 'tenant-c05b-b', 'ACTIVE', "
                        + "'LEGAL_ENTITY', 'c05b-b@example.invalid', '{}'::jsonb)",
                TENANT_A, TENANT_B);
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) "
                + "VALUES (?, ?, 'CROSS', 'Cross tenant', 'ACTIVE')", CROSS_TYPE_ID, TENANT_B);
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) "
                + "VALUES (?, ?, 'TYPEA', 'Type A', 'ACTIVE')", TYPE_ID, TENANT_A);
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) "
                + "VALUES (?, ?, 'LOOKUP', 'Lookup type', 'ACTIVE')", LOOKUP_TYPE_ID, TENANT_A);

        seedField("CPF", "TEXT", true, false, null);
        seedField("AMOUNT", "NUMBER", true, false, null);
        seedField("DUE_DATE", "DATE", true, false, null);
        seedField("ACTIVE", "BOOLEAN", true, false, null);
        seedField("STATUS", "ENUM", true, false, null);
        seedField("LOOKUP_ID", "TEXT", true, false,
                LOOKUP_TYPE_ID);
        jdbcTemplate.update("INSERT INTO metadata_definition (id, document_type_id, field_key, label, "
                        + "field_type, is_required, searchable, is_multi, deprecated_at) "
                        + "VALUES (?, ?, 'GONE', 'Gone field', 'TEXT', FALSE, FALSE, FALSE, NOW())",
                UUID.randomUUID(), TYPE_ID);
    }

    private void seedField(String key, String fieldType, boolean searchable, boolean multi,
                           UUID lookupTypeId) {
        jdbcTemplate.update("INSERT INTO metadata_definition (id, document_type_id, field_key, label, "
                        + "field_type, is_required, searchable, is_multi, lookup_type_id) "
                        + "VALUES (?, ?, ?, ?, ?, FALSE, ?, ?, ?)",
                UUID.randomUUID(), TYPE_ID, key, key + " label", fieldType,
                searchable, multi, lookupTypeId);
    }

    @Test
    @DisplayName("(j) fixture corrompido por JDBC: janela nativa nao vaza tenant e mantem ordem total")
    void whenCorruptedCrossTenantFixture_thenNativeWindowIsTenantScopedAndOrdered() {
        String predicate = "{\"CPF\":\"ALVO\"}";
        String sameCreatedAt = "2026-01-15T12:00:00Z";

        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Tenant B root', ?, 0, FALSE)",
                CORRUPT_FOLDER_B, TENANT_B, "/" + CORRUPT_FOLDER_B + "/");
        seedCorruptedDocument(CORRUPT_DOCUMENT_B1, CORRUPT_VERSION_B1, sameCreatedAt, predicate);

        // O vinculo corrompido so existe por JDBC: company B + document_type_id de A.
        assertThat(documentRepository.findActiveByCompanyWindowWithMetadata(
                TENANT_A, null, null, TYPE_ID, predicate, 0, 100)).isEmpty();
        assertThat(documentRepository.hasActiveByCompanyCandidateBeyondWithMetadata(
                TENANT_A, null, null, TYPE_ID, predicate, 0)).isFalse();

        // Controle sem d.company_id: prova que a linha existe e que o teste ficaria vermelho
        // se o predicado de tenant saisse da query nativa.
        Integer withoutTenantPredicate = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents d JOIN document_versions v ON v.id = d.current_version_id "
                        + "WHERE d.deleted_at IS NULL AND d.document_type_id = ? "
                        + "AND v.metadata_json @> CAST(? AS jsonb)",
                Integer.class, TYPE_ID, predicate);
        assertThat(withoutTenantPredicate).isEqualTo(1);

        // Controle positivo: a mesma janela devolve a linha quando escopada ao seu proprio tenant.
        assertThat(documentRepository.findActiveByCompanyWindowWithMetadata(
                TENANT_B, "  corrupted  ", DocumentStatus.DRAFT, TYPE_ID, predicate, 0, 100))
                .extracting(DocumentEntity::getId)
                .containsExactly(CORRUPT_DOCUMENT_B1);
        assertThat(documentRepository.hasActiveByCompanyCandidateBeyondWithMetadata(
                TENANT_B, null, null, TYPE_ID, predicate, 0)).isTrue();
        assertThat(documentRepository.hasActiveByCompanyCandidateBeyondWithMetadata(
                TENANT_B, null, null, TYPE_ID, predicate, 1)).isFalse();

        // Mesmo created_at: created_at DESC nao desempata; id ASC define a ordem total entre janelas.
        seedCorruptedDocument(CORRUPT_DOCUMENT_B2, CORRUPT_VERSION_B2, sameCreatedAt, predicate);
        assertThat(documentRepository.findActiveByCompanyWindowWithMetadata(
                TENANT_A, null, null, TYPE_ID, predicate, 0, 100)).isEmpty();
        assertThat(documentRepository.findActiveByCompanyWindowWithMetadata(
                TENANT_B, null, null, TYPE_ID, predicate, 0, 1))
                .extracting(DocumentEntity::getId)
                .containsExactly(CORRUPT_DOCUMENT_B1);
        assertThat(documentRepository.findActiveByCompanyWindowWithMetadata(
                TENANT_B, null, null, TYPE_ID, predicate, 1, 1))
                .extracting(DocumentEntity::getId)
                .containsExactly(CORRUPT_DOCUMENT_B2);
        assertThat(documentRepository.hasActiveByCompanyCandidateBeyondWithMetadata(
                TENANT_B, null, null, TYPE_ID, predicate, 1)).isTrue();
        assertThat(documentRepository.hasActiveByCompanyCandidateBeyondWithMetadata(
                TENANT_B, null, null, TYPE_ID, predicate, 2)).isFalse();
    }

    private void seedCorruptedDocument(UUID documentId, UUID versionId, String createdAt,
                                       String metadataPredicateJson) {
        jdbcTemplate.update("INSERT INTO documents (id, company_id, document_type_id, parent_folder_id, "
                        + "title, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, 'Corrupted tenant B', 'DRAFT', CAST(? AS TIMESTAMPTZ), "
                        + "CAST(? AS TIMESTAMPTZ))",
                documentId, TENANT_B, TYPE_ID, CORRUPT_FOLDER_B, createdAt, createdAt);
        jdbcTemplate.update("INSERT INTO document_versions (id, document_id, version_number, content_hash, "
                        + "size_bytes, mime_type, storage_key, metadata_json, created_at, updated_at) "
                        + "VALUES (?, ?, 1, ?, 1, 'application/pdf', ?, CAST(? AS jsonb), "
                        + "CAST(? AS TIMESTAMPTZ), CAST(? AS TIMESTAMPTZ))",
                versionId, documentId, "0".repeat(64), "c05b-j-" + documentId,
                metadataPredicateJson, createdAt, createdAt);
        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?",
                versionId, documentId);
    }

    @Test
    @DisplayName("(c) TEXT match: visible document, exact total and capped page")
    void whenTextMetadataMatches_thenVisibleDocumentIsReturned() throws Exception {
        seedFilterBase();
        UUID match = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Alvo", "PUBLISHED",
                "{\"CPF\":\"ALVO\"}");
        grantRead(match);

        mockMvc.perform(filterRequest(FIELD, VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(match.toString()))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.size").value(100));
    }

    @Test
    @DisplayName("(d) same value in tenant B is never counted")
    void whenMatchingDocumentBelongsToAnotherTenant_thenItIsInvisible() throws Exception {
        seedFilterBase();
        UUID own = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Alvo A", "PUBLISHED",
                "{\"CPF\":\"ALVO\"}");
        grantRead(own);
        // Mesmo tipo e mesmo valor, mas company_id = B: so pode entrar na janela se o corte falhar.
        seedFilterDocument(TENANT_B, FILTER_ROOT_B, TYPE_ID, "Alvo B", "PUBLISHED",
                "{\"CPF\":\"ALVO\"}");

        mockMvc.perform(filterRequest(FIELD, VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(own.toString()))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    @DisplayName("(e) no READ and no match produce byte-identical 200 empty bodies")
    void whenCandidateHasNoRead_thenBodyEqualsNoMatch() throws Exception {
        seedFilterBase();
        UUID hidden = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Sem READ", "PUBLISHED",
                "{\"CPF\":\"ALVO\"}");

        String withoutRead = mockMvc.perform(filterRequest(FIELD, VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(0))
                .andReturn().getResponse().getContentAsString();
        assertThat(withoutRead).doesNotContain(hidden.toString());

        jdbcTemplate.update("UPDATE document_versions SET metadata_json = '{\"CPF\":\"OUTRO\"}'::jsonb "
                + "WHERE document_id = ?", hidden);
        String noMatch = mockMvc.perform(filterRequest(FIELD, VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(0))
                .andReturn().getResponse().getContentAsString();

        assertThat(noMatch).isEqualTo(withoutRead);
    }

    @Test
    @DisplayName("(f) DRAFT inherited from third party stays invisible")
    void whenThirdPartyDraftInheritsRead_thenItIsHiddenAndPublishedSiblingIsVisible() throws Exception {
        seedFilterBase();
        grantDirect(TENANT_A, ResourceType.FOLDER, FILTER_FOLDER_A, MEMBERSHIP_A, PermissionLevel.READ);
        UUID draft = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Rascunho de terceiro",
                "DRAFT", "{\"CPF\":\"ALVO\"}");
        UUID published = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Publicado",
                "PUBLISHED", "{\"CPF\":\"ALVO\"}");

        mockMvc.perform(filterRequest(FIELD, VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(published.toString()))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(draft.toString()))));
    }

    @Test
    @DisplayName("(g) multi field uses array containment; scalar field never matches an array")
    void whenMultiValueField_thenContainmentDecidesTheMatch() throws Exception {
        seedFilterBase();
        seedField("TAGS", "TEXT", true, true, null);
        seedField("SINGLE", "TEXT", true, false, null);
        UUID withV1AndV2 = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Tags v1 v2",
                "PUBLISHED", "{\"TAGS\":[\"v1\",\"v2\"]}");
        UUID withV2Only = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Tags v2",
                "PUBLISHED", "{\"TAGS\":[\"v2\"]}");
        UUID scalarFieldWithArray = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Array in scalar",
                "PUBLISHED", "{\"SINGLE\":[\"v1\"]}");
        grantRead(withV1AndV2);
        grantRead(withV2Only);
        grantRead(scalarFieldWithArray);

        mockMvc.perform(filterRequest("TAGS", "v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(withV1AndV2.toString()))
                .andExpect(jsonPath("$.page.totalElements").value(1));

        mockMvc.perform(filterRequest("TAGS", "v2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[*].id", hasItems(withV1AndV2.toString(), withV2Only.toString())))
                .andExpect(jsonPath("$.page.totalElements").value(2));

        mockMvc.perform(filterRequest("SINGLE", "v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    @DisplayName("(l) 200 matched but only 3 readable: total is the visible set")
    void whenTwoHundredCandidatesAndThreeGrants_thenTotalIsThreeWithoutPartialPage() throws Exception {
        seedFilterBase();
        grantRead(FILTER_VISIBLE_1);
        grantRead(FILTER_VISIBLE_2);
        grantRead(FILTER_VISIBLE_3);
        seedFilterDocumentWithId(FILTER_VISIBLE_1, TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Visivel 1",
                "PUBLISHED", "{\"CPF\":\"ALVO\"}");
        seedFilterDocumentWithId(FILTER_VISIBLE_2, TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Visivel 2",
                "PUBLISHED", "{\"CPF\":\"ALVO\"}");
        seedFilterDocumentWithId(FILTER_VISIBLE_3, TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Visivel 3",
                "PUBLISHED", "{\"CPF\":\"ALVO\"}");
        for (int i = 0; i < 197; i++) {
            seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Oculto " + i, "PUBLISHED",
                    "{\"CPF\":\"ALVO\"}");
        }

        mockMvc.perform(filterRequest(FIELD, VALUE, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[*].id", hasItems(FILTER_VISIBLE_1.toString(),
                        FILTER_VISIBLE_2.toString(), FILTER_VISIBLE_3.toString())))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.page.size").value(10));
    }

    @Test
    @DisplayName("(k) no metadata params: legacy content/total equal the untouched JPQL window")
    void whenMetadataParamsAbsent_thenLegacyFilterBodyIsUnchanged() throws Exception {
        seedFilterBase();
        UUID matching = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Alvo", "PUBLISHED",
                "{\"CPF\":\"ALVO\"}");
        grantRead(matching);

        // Primeiro bimestre do fixture: exatamente o caso (c). O oráculo é o metodo JPQL antigo,
        // que nao foi tocado por BE-01..BE-04.
        assertLegacyWindowMatchesRepository(TYPE_ID, List.of(matching));

        // Segundo documento legivel, com metadado diferente. O caminho legacy devolve os dois;
        // o caminho novo (caso c) continua devolvendo apenas o documento casado.
        UUID other = seedFilterDocument(TENANT_A, FILTER_FOLDER_A, TYPE_ID, "Outro", "PUBLISHED",
                "{\"CPF\":\"OUTRO\"}");
        grantRead(other);
        JsonNode legacyWithType = assertLegacyWindowMatchesRepository(TYPE_ID,
                List.of(matching, other));

        // Sem nenhum parametro (inclusive documentTypeId), content/page.totalElements devem
        // permanecer idênticos à janela legacy anterior no mesmo fixture.
        JsonNode legacyNoParams = readBody(mockMvc.perform(legacyFilterRequest(null))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(legacyNoParams.get("content")).isEqualTo(legacyWithType.get("content"));
        assertThat(legacyNoParams.at("/page/totalElements"))
                .isEqualTo(legacyWithType.at("/page/totalElements"));

        // Contraste no mesmo fixture: o predicado GIN nao vaza quando o par estah ausente.
        mockMvc.perform(filterRequest(FIELD, VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(matching.toString()))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    /** Compares the HTTP legacy body with the untouched repository window on the same fixture. */
    private JsonNode assertLegacyWindowMatchesRepository(UUID typeId, List<UUID> expectedIds)
            throws Exception {
        List<String> baselineIds = documentRepository.findActiveByCompanyWindow(
                TENANT_A, null, null, typeId, 0, 100).stream()
                .map(DocumentEntity::getId)
                .map(UUID::toString)
                .toList();
        assertThat(baselineIds).containsExactlyInAnyOrderElementsOf(
                expectedIds.stream().map(UUID::toString).toList());

        CompanyContext.clear();
        JsonNode body = readBody(mockMvc.perform(legacyFilterRequest(typeId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page.size").value(100))
                .andReturn().getResponse().getContentAsString());

        assertThat(body.at("/content").size()).isEqualTo(baselineIds.size());
        assertThat(StreamSupport.stream(body.at("/content").spliterator(), false)
                .map(node -> node.get("id").asText())
                .toList()).containsExactlyElementsOf(baselineIds);
        assertThat(body.at("/page/totalElements").asInt()).isEqualTo(baselineIds.size());
        assertThat(body.at("/page/totalPages").asInt()).isEqualTo(baselineIds.isEmpty() ? 0 : 1);
        return body;
    }

    private MockHttpServletRequestBuilder legacyFilterRequest(UUID typeId) {
        MockHttpServletRequestBuilder request = get("/internal/documents/filter")
                .param("size", "100")
                .header("Authorization", bearerForCompany(USER_A, TENANT_A, MEMBERSHIP_A,
                        "COMPANY_MEMBER"));
        return typeId == null ? request : request.param("documentTypeId", typeId.toString());
    }

    private JsonNode readBody(String json) throws Exception {
        return new ObjectMapper().readTree(json);
    }

    private MockHttpServletRequestBuilder filterRequest(String fieldKey, String rawValue) {
        return filterRequest(fieldKey, rawValue, 100);
    }

    private MockHttpServletRequestBuilder filterRequest(String fieldKey, String rawValue, int size) {
        return get("/internal/documents/filter")
                .param("metadataField", fieldKey)
                .param("metadataValue", rawValue)
                .param("documentTypeId", TYPE_ID.toString())
                .param("size", String.valueOf(size))
                .header("Authorization", bearerForCompany(USER_A, TENANT_A, MEMBERSHIP_A, "COMPANY_MEMBER"));
    }

    private void seedFilterBase() {
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        insertFilterMember(FILTER_ADMIN_USER, FILTER_ADMIN_MEMBERSHIP, TENANT_A, "c05b-filter-admin");
        insertFilterMember(USER_A, MEMBERSHIP_A, TENANT_A, "c05b-filter-member");
        insertFilterMember(FILTER_B_ADMIN_USER, FILTER_B_ADMIN_MEMBERSHIP, TENANT_B, "c05b-filter-b-admin");
        insertFilterFolder(FILTER_ROOT_A, TENANT_A, null, "ROOT", "/" + FILTER_ROOT_A + "/", 0, false);
        insertFilterFolder(FILTER_FOLDER_A, TENANT_A, FILTER_ROOT_A, "CUSTOM",
                "/" + FILTER_ROOT_A + "/" + FILTER_FOLDER_A + "/", 1, true);
        insertFilterFolder(FILTER_ROOT_B, TENANT_B, null, "ROOT", "/" + FILTER_ROOT_B + "/", 0, false);
        grantRootManageOnly(TENANT_A, FILTER_ROOT_A, FILTER_ADMIN_MEMBERSHIP);
        grantRootManageOnly(TENANT_B, FILTER_ROOT_B, FILTER_B_ADMIN_MEMBERSHIP);
    }

    private void insertFilterMember(UUID userId, UUID membershipId, UUID companyId, String slug) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, slug + "@example.invalid", slug);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                + "VALUES (?, ?, ?, 'ACTIVE')", membershipId, companyId, userId);
    }

    private void insertFilterFolder(UUID folderId, UUID companyId, UUID parentId, String code,
                                    String path, int depth, boolean inherit) {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                folderId, companyId, parentId, code, code, path, depth, inherit);
    }

    private UUID seedFilterDocument(UUID companyId, UUID folderId, UUID typeId, String title,
                                    String status, String metadataJson) {
        return seedFilterDocumentWithId(UUID.randomUUID(), companyId, folderId, typeId, title, status,
                metadataJson);
    }

    private UUID seedFilterDocumentWithId(UUID documentId, UUID companyId, UUID folderId, UUID typeId,
                                          String title, String status, String metadataJson) {
        UUID versionId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO documents (id, company_id, document_type_id, parent_folder_id, "
                        + "title, status, created_by, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
                documentId, companyId, typeId, folderId, title, status, FILTER_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO document_versions (id, document_id, version_number, content_hash, "
                        + "size_bytes, mime_type, storage_key, metadata_json, created_at, updated_at) "
                        + "VALUES (?, ?, 1, ?, 1, 'application/pdf', ?, CAST(? AS jsonb), NOW(), NOW())",
                versionId, documentId, "0".repeat(64), "c05b-filter-" + documentId, metadataJson);
        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?",
                versionId, documentId);
        return documentId;
    }

    private void grantRead(UUID documentId) {
        grantDirect(TENANT_A, ResourceType.DOCUMENT, documentId, MEMBERSHIP_A, PermissionLevel.READ);
    }

    /** Test-only probe: exercises the real resolver + real advice before BE-04 wires the filter. */
    @RequestMapping
    @RestController
    static final class ResolverProbe {

        private final MetadataPredicateResolver resolver;

        private ResolverProbe(MetadataPredicateResolver resolver) {
            this.resolver = resolver;
        }

        @GetMapping(value = "/probe/resolve", produces = MediaType.APPLICATION_JSON_VALUE)
        String resolve(@RequestParam UUID companyId, @RequestParam UUID documentTypeId,
                       @RequestParam String fieldKey, @RequestParam String rawValue) {
            CompanyContext.set(companyId, USER_A, MEMBERSHIP_A, List.of("COMPANY_ADMIN"));
            return resolver.resolve(companyId, documentTypeId, fieldKey, rawValue);
        }
    }
}
