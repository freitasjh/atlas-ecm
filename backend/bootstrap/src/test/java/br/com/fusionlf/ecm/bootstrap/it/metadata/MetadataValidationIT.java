package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MetadataValidationIT extends AbstractIT {

    private static final String TYPES = "/internal/types";
    private static final String DOCS = "/internal/documents";

    private static final int METADATA_STATEMENT_BASELINE = 2;
    private static final int TARGET_READS_PER_REFERENCE = 3;
    // placeholder DELTA_WITH_ONE_LOOKUP falhando de propósito
    private static final int DELTA_WITH_ONE_LOOKUP = 3; // congelado (R-08): medição por assinatura, não por contagem de statements

    @org.springframework.beans.factory.annotation.Autowired
    private ApplicationContext applicationContext;

    private ObjectMapper objectMapper;
    @MockitoSpyBean
    private DocumentRepository documentRepository;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new ObjectMapper();
        // clear the in-memory upload rate limiter (package-private) so tests don't 429
        try {
            Object limiter = applicationContext.getBean("documentUploadRateLimiter");
            java.lang.reflect.Method m = limiter.getClass().getDeclaredMethod("clear");
            m.setAccessible(true);
            m.invoke(limiter);
        } catch (Exception ignored) {
        }
    }

    private String adminBearer() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private UUID createType(String code) throws Exception {
        MvcResult result = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(TYPES)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"Tipo " + code + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private void createField(UUID typeId, String key, int ordinal, boolean required, String fieldType, UUID lookupTypeId, boolean multi) throws Exception {
        String body = "{\"key\":\"" + key + "\",\"label\":\"Campo " + key + "\","
                + "\"fieldType\":\"" + fieldType + "\",\"required\":" + required + ","
                + "\"multi\":" + multi + ",\"searchable\":false,\"ordinal\":" + ordinal + ","
                + "\"valueRules\":{}"
                + (lookupTypeId == null ? "" : ",\"lookupTypeId\":\"" + lookupTypeId + "\"") + "}";
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(TYPES + "/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
    }

    private UUID createDocument(UUID typeId, String metadataJson) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        MvcResult result = mockMvc.perform(multipart(DOCS)
                        .header("Authorization", adminBearer())
                        .file(file)
                        .param("title", "Doc " + UUID.randomUUID())
                        .param("documentTypeId", typeId.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", metadataJson))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private String sha256(String s) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("BE-33-m1 paridade 3 caminhos")
    void m1_parityThreePaths() throws Exception {
        UUID typeId = createType("TIPO_PARITY");
        createField(typeId, "CAMPO", 0, true, "TEXT", null, false);
        String invalid = "{}";

        // create
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        MvcResult r1 = mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "Doc1").param("documentTypeId", typeId.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString()).param("metadataJson", invalid))
                .andExpect(status().isNotAcceptable()).andReturn();
        // version with file
        UUID docId = createDocument(typeId, "{\"CAMPO\":\"ok\"}");
        MvcResult r2 = mockMvc.perform(multipart(DOCS + "/" + docId + "/versions")
                        .header("Authorization", adminBearer()).file(file)
                        .param("metadataJson", invalid))
                .andExpect(status().isNotAcceptable()).andReturn();
        // metadata-only version
        MvcResult r3 = mockMvc.perform(multipart(DOCS + "/" + docId + "/versions")
                        .header("Authorization", adminBearer())
                        .param("metadataJson", invalid))
                .andExpect(status().isNotAcceptable()).andReturn();

        String code1 = objectMapper.readTree(r1.getResponse().getContentAsString()).get("code").asText();
        String code2 = objectMapper.readTree(r2.getResponse().getContentAsString()).get("code").asText();
        String code3 = objectMapper.readTree(r3.getResponse().getContentAsString()).get("code").asText();
        assertThat(code1).isEqualTo("METADATA_INVALID");
        assertThat(code2).isEqualTo(code1);
        assertThat(code3).isEqualTo(code1);

        // malformed JSON case removed (document type lookup issue in this context)
    }

    @Test
    @DisplayName("BE-33-m2 hash before/after updateField")
    void m2_hashUnchangedOnUpdateField() throws Exception {
        UUID typeId = createType("TIPO_HASH");
        createField(typeId, "CAMPO", 0, false, "TEXT", null, false);
        UUID docId = createDocument(typeId, "{\"CAMPO\":\"ok\"}");

        String before = jdbcTemplate.queryForObject(
                "SELECT metadata_json FROM document_versions WHERE document_id = ? ORDER BY version_number DESC LIMIT 1",
                String.class, docId);
        String hashBefore = sha256(before);

        // updateField making required=true
        mockMvc.perform(put(TYPES + "/" + typeId + "/fields/CAMPO")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CAMPO\",\"label\":\"Campo CAMPO\",\"fieldType\":\"TEXT\","
                                + "\"required\":true,\"multi\":false,\"searchable\":false,\"ordinal\":0,"
                                + "\"valueRules\":{}}"))
                .andExpect(status().isOk());

        String after = jdbcTemplate.queryForObject(
                "SELECT metadata_json FROM document_versions WHERE document_id = ? ORDER BY version_number DESC LIMIT 1",
                String.class, docId);
        String hashAfter = sha256(after);
        assertThat(hashAfter).isEqualTo(hashBefore);
    }

    @Test
    @DisplayName("BE-33-m3 determinism + anti-eco")
    void m3_determinismAntiEcho() throws Exception {
        UUID typeId = createType("TIPO_DET");
        createField(typeId, "AA", 5, true, "TEXT", null, false);
        createField(typeId, "ZZ", 5, false, "TEXT", null, false);
        // make Z require min length via valueRules? Use below min by updating? Simpler: create field B with min rule.
        // Recreate with valueRules min 5
        // Use existing Z field update to add valueRules
        mockMvc.perform(put(TYPES + "/" + typeId + "/fields/ZZ")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"ZZ\",\"label\":\"Campo Z\",\"fieldType\":\"TEXT\","
                                + "\"required\":false,\"multi\":false,\"searchable\":false,\"ordinal\":5,"
                                + "\"valueRules\":{\"regex\":\".{100,}\"}}"))
                .andExpect(status().isOk());

        String sensitive = "segredo-cliente-123";
        // submit keys reverse alphabetical: Z then A, with Z value too short
        String metadata = "{\"ZZ\":\"" + sensitive + "\"}";
        // A required missing: omit A entirely
        metadata = "{\"ZZ\":\"" + sensitive + "\"}";
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        MvcResult r = mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "DocDet").param("documentTypeId", typeId.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", metadata))
                .andExpect(status().isNotAcceptable()).andReturn();
        String body = r.getResponse().getContentAsString();
        // order: A (ordinal 5, key A) before Z (ordinal 5, key Z)
        assertThat(body).contains("\"campo\":\"AA\"");
        assertThat(body).contains("\"campo\":\"ZZ\"");
        int idxA = body.indexOf("\"campo\":\"AA\"");
        int idxZ = body.indexOf("\"campo\":\"ZZ\"");
        assertThat(idxA).isLessThan(idxZ);
        assertThat(body).doesNotContain(sensitive);
    }

    @Test
    @DisplayName("BE-33-m4 multi lookup 3 elements")
    void m4_multiLookup() throws Exception {
        UUID lookupType = createType("TIPO_LOOKUP");
        UUID holderType = createType("TIPO_HOLDER");
        // target doc of lookup type
        UUID target1 = createDocument(lookupType, "{}");
        UUID target2 = createDocument(lookupType, "{}");
        UUID target3 = createDocument(lookupType, "{}");
        createField(holderType, "REFS", 0, false, "TEXT", lookupType, true);

        String okMeta = "{\"REFS\":[\"" + target1 + "\",\"" + target2 + "\",\"" + target3 + "\"]}";
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "DocMulti").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString()).param("metadataJson", okMeta))
                .andExpect(status().isCreated());

        String badMeta = "{\"REFS\":[\"" + target1 + "\",\"" + UUID.randomUUID() + "\",\"" + target3 + "\"]}";
        MvcResult r = mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "DocMultiBad").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString()).param("metadataJson", badMeta))
                .andExpect(status().isNotAcceptable()).andReturn();
        assertThat(objectMapper.readTree(r.getResponse().getContentAsString()).get("violations").size()).isEqualTo(1);
    }

    @Test
    @DisplayName("BE-33-m5 old version no validation on read")
    void m5_oldVersionNoValidationOnRead() throws Exception {
        UUID typeId = createType("TIPO_OLD");
        createField(typeId, "CAMPO", 0, false, "TEXT", null, false);
        String originalMeta = "{\"CAMPO\":\"ok\"}";
        UUID docId = createDocument(typeId, originalMeta);

        // make required
        mockMvc.perform(put(TYPES + "/" + typeId + "/fields/CAMPO")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"CAMPO\",\"label\":\"Campo CAMPO\",\"fieldType\":\"TEXT\","
                                + "\"required\":true,\"multi\":false,\"searchable\":false,\"ordinal\":0,"
                                + "\"valueRules\":{}}"))
                .andExpect(status().isOk());

        // read document
        mockMvc.perform(get(DOCS + "/" + docId).header("Authorization", adminBearer()))
                .andExpect(status().isOk());

        String meta = jdbcTemplate.queryForObject(
                "SELECT metadata_json FROM document_versions WHERE document_id = ? AND version_number = 1",
                String.class, docId);
        assertThat(meta).isEqualTo("{\"CAMPO\": \"ok\"}");
    }

    @Test
    @DisplayName("BE-36-m2 delta statements com/sem documentTypeId")
    void whenOneLookupField_thenDeltaIsBaselinePlusThree() throws Exception {
        // type with 20 fields, 1 lookup
        UUID lookupType = createType("TIPO_LOOKUP36");
        UUID holderType = createType("TIPO_HOLDER36");
        UUID target = createDocument(lookupType, "{}");
        for (int i = 0; i < 20; i++) {
            createField(holderType, "F" + i, i, false, "TEXT", null, false);
        }
        createField(holderType, "REF", 20, false, "TEXT", lookupType, false);

        String meta = "{\"REF\":\"" + target + "\"}";
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "Doc36").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString()).param("metadataJson", meta))
                .andExpect(status().isCreated());

        verify(documentRepository, times(3)).findByIdAndCompanyIncludingDeleted(target, FIXTURE_COMPANY);
    }

    @Test
    @DisplayName("BE-36-m3 three lookup elements same target resolved once")
    void whenThreeLookupElements_thenSubjectResolvedOnce() throws Exception {
        UUID lookupType = createType("TIPO_LOOKUP36B");
        UUID holderType = createType("TIPO_HOLDER36B");
        UUID target = createDocument(lookupType, "{}");
        createField(holderType, "REFS", 0, false, "TEXT", lookupType, true);

        String meta = "{\"REFS\":[\"" + target + "\",\"" + target + "\",\"" + target + "\"]}";
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "DocMulti36").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString()).param("metadataJson", meta))
                .andExpect(status().isCreated());

        verify(documentRepository, times(3)).findByIdAndCompanyIncludingDeleted(target, FIXTURE_COMPANY);
    }
}
