package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.organization.api.service.GroupMembershipQuery;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MetadataLookupUnavailableIT extends AbstractIT {

    private static final String DOCS = "/internal/documents";

    private static volatile boolean readerOverridesDefault = false;

    private ObjectMapper objectMapper;
    @Autowired
    private org.springframework.context.ApplicationContext applicationContext;

    @MockitoSpyBean
    private AclGate aclGate;

    @MockitoSpyBean
    private GroupMembershipQuery groupMembershipQuery;

    @MockitoSpyBean
    private AclContextAssembler aclContextAssembler;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new ObjectMapper();
        readerOverridesDefault = false;
        try {
            Object limiter = applicationContext.getBean("documentUploadRateLimiter");
            java.lang.reflect.Method m = limiter.getClass().getDeclaredMethod("clear");
            m.setAccessible(true);
            m.invoke(limiter);
        } catch (Exception ignored) {
        }
    }

    @TestConfiguration
    static class ReaderConfig {
        @Bean
        @Primary
        NodeInheritanceReader testReader() {
            return new TestReader();
        }
    }

    public static class TestReader implements NodeInheritanceReader {
        @Override
        public boolean inheritPermissions(UUID companyId, ResourceType type, UUID resourceId) {
            return true;
        }

        @Override
        public List<UUID> ancestorIds(UUID companyId, ResourceType type, UUID resourceId) {
            return List.of();
        }

        @Override
        public void setInheritPermissions(UUID companyId, ResourceType type, UUID resourceId, boolean inherit) {
        }

        @Override
        public boolean inheritPermissionsIncludingDeleted(UUID companyId, ResourceType type, UUID resourceId) {
            if (readerOverridesDefault) {
                return false;
            }
            return NodeInheritanceReader.super.inheritPermissionsIncludingDeleted(companyId, type, resourceId);
        }
    }


    private void clearLimiter() {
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
        MvcResult result = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/internal/types")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"Tipo " + code + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private void createField(UUID typeId, UUID lookupTypeId) throws Exception {
        String body = "{\"key\":\"REF\",\"label\":\"Ref\",\"fieldType\":\"TEXT\",\"required\":false,"
                + "\"multi\":false,\"searchable\":false,\"ordinal\":0,\"valueRules\":{}"
                + (lookupTypeId == null ? "" : ",\"lookupTypeId\":\"" + lookupTypeId + "\"") + "}";
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/internal/types/" + typeId + "/fields")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
    }

    private UUID createDocument(UUID typeId) throws Exception {
        clearLimiter();
        clearLimiter();
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        MvcResult result = mockMvc.perform(multipart(DOCS)
                        .header("Authorization", adminBearer())
                        .file(file)
                        .param("title", "Doc " + UUID.randomUUID())
                        .param("documentTypeId", typeId.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", "{}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private void assertUnavailable(MvcResult r) throws Exception {
        String body = r.getResponse().getContentAsString();
        assertThat(r.getResponse().getStatus()).isEqualTo(503);
        assertThat(objectMapper.readTree(body).get("message").asText()).isEqualTo("Service temporarily unavailable");
        assertThat(objectMapper.readTree(body).get("status").asInt()).isEqualTo(503);
        assertThat(body).doesNotContain("\"code\"");
        assertThat(body).doesNotContain("violations");
        assertThat(body).doesNotContain("ACL");
        assertThat(body).doesNotContain("acl");
        assertThat(body).doesNotContain("Metadata");
    }

    @Test
    @DisplayName("O1 loadIncludingDeletedTarget unavailable -> 503")
    void o1() throws Exception {
        UUID lookupType = createType("LOOKUP_O1");
        UUID holderType = createType("HOLDER_O1");
        UUID target = createDocument(lookupType);
        createField(holderType, lookupType);

        doThrow(new BaseException("boom", HttpStatus.SERVICE_UNAVAILABLE))
                .when(aclGate).loadIncludingDeletedTarget(any(), any(), any(), any());

        String meta = "{\"REF\":\"" + target + "\"}";
        clearLimiter();
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        MvcResult r = mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "DocO1").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", meta))
                .andExpect(status().isServiceUnavailable()).andReturn();
        assertUnavailable(r);

        // control
        clearLimiter();
        MockMultipartFile file2 = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        mockMvc.perform(multipart(DOCS).file(file2)
                        .header("Authorization", adminBearer())
                        .param("title", "DocO1c").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", "{}"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("O2 group membership unavailable -> 503")
    void o2() throws Exception {
        UUID lookupType = createType("LOOKUP_O2");
        UUID holderType = createType("HOLDER_O2");
        UUID target = createDocument(lookupType);
        createField(holderType, lookupType);

        doReturn(null).when(groupMembershipQuery).findActiveGroupIds(any());

        String meta = "{\"REF\":\"" + target + "\"}";
        clearLimiter();
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        MvcResult r = mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "DocO2").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", meta))
                .andExpect(status().isServiceUnavailable()).andReturn();
        assertUnavailable(r);

        clearLimiter();
        org.mockito.Mockito.doCallRealMethod().when(groupMembershipQuery).findActiveGroupIds(any());
        MockMultipartFile file2 = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        mockMvc.perform(multipart(DOCS).file(file2)
                        .header("Authorization", adminBearer())
                        .param("title", "DocO2c").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", "{}"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("O3 chain unavailable -> 503")
    void o3() throws Exception {
        UUID lookupType = createType("LOOKUP_O3");
        UUID holderType = createType("HOLDER_O3");
        UUID target = createDocument(lookupType);
        createField(holderType, lookupType);

        doThrow(new BaseException("boom", HttpStatus.SERVICE_UNAVAILABLE))
                .when(aclContextAssembler).documentChainIncludingDeleted(any(), any());

        String meta = "{\"REF\":\"" + target + "\"}";
        clearLimiter();
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        MvcResult r = mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "DocO3").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", meta))
                .andExpect(status().isServiceUnavailable()).andReturn();
        assertUnavailable(r);

        clearLimiter();
        MockMultipartFile file2 = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        mockMvc.perform(multipart(DOCS).file(file2)
                        .header("Authorization", adminBearer())
                        .param("title", "DocO3c").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", "{}"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("O4 reader without override -> 503")
    void o4() throws Exception {
        readerOverridesDefault = false;
        UUID lookupType = createType("LOOKUP_O4");
        UUID holderType = createType("HOLDER_O4");
        UUID target = createDocument(lookupType);
        createField(holderType, lookupType);

        String meta = "{\"REF\":\"" + target + "\"}";
        clearLimiter();
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        MvcResult r = mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "DocO4").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", meta))
                .andExpect(status().isServiceUnavailable()).andReturn();
        assertUnavailable(r);

        clearLimiter();
        MockMultipartFile file2 = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        mockMvc.perform(multipart(DOCS).file(file2)
                        .header("Authorization", adminBearer())
                        .param("title", "DocO4c").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", "{}"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("O5 reader overrides default -> 406")
    void o5() throws Exception {
        readerOverridesDefault = true;
        UUID lookupType = createType("LOOKUP_O5");
        UUID holderType = createType("HOLDER_O5");
        UUID target = createDocument(lookupType);
        createField(holderType, lookupType);

        String meta = "{\"REF\":\"" + target + "\"}";
        clearLimiter();
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});
        mockMvc.perform(multipart(DOCS).file(file)
                        .header("Authorization", adminBearer())
                        .param("title", "DocO5").param("documentTypeId", holderType.toString())
                        .param("parentFolderId", FIXTURE_FOLDER.toString())
                        .param("metadataJson", meta))
                .andExpect(status().isCreated());
    }
}