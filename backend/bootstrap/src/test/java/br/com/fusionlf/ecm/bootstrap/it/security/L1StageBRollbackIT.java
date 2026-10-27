package br.com.fusionlf.ecm.bootstrap.it.security;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.security.impl.permission.PermissionCatalog;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * L1 stage B default / rollback (ADR-001) — the two-context proof.
 *
 * <p>{@code DefaultStage} runs under the product default (stage B, no override): a member creates a folder (201 + creator MANAGE of possession), uploads a document
 * (201), manages grants where it holds MANAGE of possession (200) and meets the anti-oracle 404
 * where it does not. {@code StageAOverride} pins stage A and proves the same
 * requests answer 403 by L1. The L2 baseline row is asserted literal-identical in both contexts, so
 * the 403 cannot be blamed on L2.</p>
 *
 * <p>This class proves the <b>functional equivalence of the parameter</b>: the same artifact in both
 * modes, the environment choosing. It is <b>not</b> hot reconfiguration — the stage resolves once
 * per context at boot, so a change only applies on restart — and it does <b>not</b> cover rollback
 * per tenant (declared gap: the stage is per process).</p>
 */
class L1StageBRollbackIT extends AbstractIT {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final UUID PERSONAL_FOLDER = UUID.fromString("b0000000-0000-4000-8000-000000000071");

    private static final UUID NOROOT_COMPANY = UUID.fromString("b0000000-0000-4000-8000-000000000081");
    private static final UUID NOROOT_USER = UUID.fromString("b0000000-0000-4000-8000-000000000082");
    private static final UUID NOROOT_MEMBERSHIP = UUID.fromString("b0000000-0000-4000-8000-000000000083");

    @RestController
    @RequestMapping("/l1-stage-b-probe")
    static class ProbeController {

        @GetMapping("/unknown-code")
        @HasPermission("L1_UNKNOWN_PROBE_CODE")
        public String unknown() {
            return "ok";
        }
    }

    @TestConfiguration
    static class ProbeConfig {

        @Bean
        ProbeController probeController() {
            return new ProbeController();
        }
    }

    @Autowired
    private PermissionCatalog catalog;

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP,
                "COMPANY_MEMBER");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        grantRootBaseline();
    }

    private void grantRootBaseline() {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')",
                FIXTURE_COMPANY, FIXTURE_ROOT);
    }

    private void assertRootBaseline() {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE AND level = 2 "
                        + "AND grant_origin = 'ROOT_BASELINE'",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT))
                .as("the L2 ROOT_BASELINE row both contexts share")
                .isOne();
    }

    private UUID createFolderAsMember(String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/internal/folders")
                        .header("Authorization", member())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(
                MAPPER.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private int creatorManageCount(UUID folderId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ? AND level = 4",
                Integer.class, FIXTURE_COMPANY, folderId, FIXTURE_MEMBER_MEMBERSHIP);
        return count == null ? 0 : count;
    }

    private String grantPayload(String idempotencyKey) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true,\"grants\":["
                + "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_MEMBER_MEMBERSHIP
                + "\",\"permissions\":[\"READ\"]}]}";
    }

    private void seedPersonalFolder() {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "owner_company_user_id, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'CUSTOM', ?, ?, 1, ?, FALSE)",
                PERSONAL_FOLDER, FIXTURE_COMPANY, FIXTURE_ROOT,
                "Meus Documentos \u00b7 " + FIXTURE_ADMIN_MEMBERSHIP,
                "/" + FIXTURE_ROOT + "/" + PERSONAL_FOLDER + "/", FIXTURE_ADMIN_MEMBERSHIP);
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, "
                        + "subject_user_id, subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, ?, FALSE, 4, NULL, NULL)",
                FIXTURE_COMPANY, PERSONAL_FOLDER, FIXTURE_ADMIN_MEMBERSHIP);
    }

    @Nested
    @DisplayName("default stage B: member write reaches the application")
    class DefaultStage {

        @Test
        @DisplayName("context detector: resolved stage is B and member holds FOLDER_WRITE")
        void whenContext_thenStageBDetector() {
            assertThat(catalog.stage()).isEqualTo("B");
            assertThat(catalog.grantsRole("FOLDER_WRITE", "COMPANY_MEMBER")).isTrue();
        }

        @Test
        @DisplayName("L2 baseline row is the shared ROOT_BASELINE WRITE grant")
        void whenBaseline_thenIdenticalRow() {
            assertRootBaseline();
        }

        @Test
        @DisplayName("member creates a folder in the root -> 201 and gets MANAGE of possession")
        void whenMemberCreatesFolder_then201AndCreatorManage() throws Exception {
            UUID createdId = createFolderAsMember("Stage B folder");

            assertThat(jdbcTemplate.queryForObject(
                    "SELECT parent_id FROM folders WHERE id = ?", UUID.class, createdId))
                    .as("the folder is created directly in the root")
                    .isEqualTo(FIXTURE_ROOT);
            assertThat(creatorManageCount(createdId))
                    .as("the creator receives MANAGE of possession on the folder it created")
                    .isOne();
        }

        @Test
        @DisplayName("member uploads a document into the folder it created -> 201")
        void whenMemberUploadsDocument_then201() throws Exception {
            UUID parentId = createFolderAsMember("Stage B upload parent");
            int before = documentCount();
            MockMultipartFile file = new MockMultipartFile("file", "member.pdf",
                    "application/pdf", "%PDF-1.4 member".getBytes(StandardCharsets.UTF_8));

            mockMvc.perform(multipart("/internal/documents")
                            .file(file)
                            .param("title", "Member upload")
                            .param("parentFolderId", parentId.toString())
                            .header("Authorization", member()))
                    .andExpect(status().isCreated());

            assertThat(documentCount()).isEqualTo(before + 1);
        }

        @Test
        @DisplayName("member with MANAGE of possession manages grants -> 200")
        void whenMemberWithPossessionManagesGrants_then200() throws Exception {
            UUID folderId = createFolderAsMember("Stage B grant scope");

            mockMvc.perform(put("/internal/folders/" + folderId + "/permissions")
                            .header("Authorization", member())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(grantPayload("stage-b:" + UUID.randomUUID())))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("member without MANAGE meets the anti-oracle 404, not a disclosure")
        void whenMemberWithoutManage_then404AntiOracle() throws Exception {
            mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                            .header("Authorization", member())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(grantPayload("stage-b:" + UUID.randomUUID())))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("management operation stays admin-only -> 403")
        void whenManagementOperation_then403() throws Exception {
            mockMvc.perform(delete("/internal/folders/" + FIXTURE_FOLDER)
                            .header("Authorization", member()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("unknown permission code stays fail-closed -> 403")
        void whenUnknownCode_then403() throws Exception {
            mockMvc.perform(get("/l1-stage-b-probe/unknown-code")
                            .header("Authorization", member()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("personal-area veto stays active: third party gets 404")
        void whenThirdPartyWritesPersonal_then404VetoActive() throws Exception {
            seedPersonalFolder();

            mockMvc.perform(put("/internal/folders/" + PERSONAL_FOLDER + "/permissions")
                            .header("Authorization", member())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(grantPayload("stage-b:" + UUID.randomUUID())))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @TestPropertySource(properties = "atlas.acl.l1.stage=A")
    @DisplayName("stage A override: the same member write is denied by L1")
    class StageAOverride {

        @Test
        @DisplayName("context detector: resolved stage is A and member lacks FOLDER_WRITE")
        void whenContext_thenStageADetector() {
            assertThat(catalog.stage()).isEqualTo("A");
            assertThat(catalog.grantsRole("FOLDER_WRITE", "COMPANY_MEMBER")).isFalse();
        }

        @Test
        @DisplayName("L2 baseline row is the shared ROOT_BASELINE WRITE grant")
        void whenBaseline_thenIdenticalRow() {
            assertRootBaseline();
        }

        @Test
        @DisplayName("member creates a folder in the root -> 403 by L1")
        void whenMemberCreatesFolder_then403() throws Exception {
            mockMvc.perform(post("/internal/folders")
                            .header("Authorization", member())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Stage A folder\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("member uploads a document -> 403 by L1")
        void whenMemberUploadsDocument_then403() throws Exception {
            MockMultipartFile file = new MockMultipartFile("file", "member.pdf",
                    "application/pdf", "%PDF-1.4 member".getBytes(StandardCharsets.UTF_8));

            mockMvc.perform(multipart("/internal/documents")
                            .file(file)
                            .param("title", "Member upload")
                            .param("parentFolderId", FIXTURE_FOLDER.toString())
                            .header("Authorization", member()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("the same grant write refused at L2 under B is refused at L1 here -> 403")
        void whenMemberManagesGrants_then403ByL1() throws Exception {
            mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                            .header("Authorization", member())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(grantPayload("stage-a:" + UUID.randomUUID())))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("management operation stays admin-only -> 403")
        void whenManagementOperation_then403() throws Exception {
            mockMvc.perform(delete("/internal/folders/" + FIXTURE_FOLDER)
                            .header("Authorization", member()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("unknown permission code stays fail-closed -> 403")
        void whenUnknownCode_then403() throws Exception {
            mockMvc.perform(get("/l1-stage-b-probe/unknown-code")
                            .header("Authorization", member()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("personal-area veto stays active: refused at L1 -> 403")
        void whenThirdPartyWritesPersonal_then403VetoActive() throws Exception {
            seedPersonalFolder();

            mockMvc.perform(put("/internal/folders/" + PERSONAL_FOLDER + "/permissions")
                            .header("Authorization", member())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(grantPayload("stage-a:" + UUID.randomUUID())))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }
    }

    @Nested
    @DisplayName("tenant without root: member write fails closed with 503 and zero writes")
    class RootMissingSubState {

        @BeforeEach
        void seedTenantWithoutRoot() {
            resetDatabase();
            jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, "
                            + "type, main_email, address_json, timezone, locale, settings) "
                            + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                            + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                    NOROOT_COMPANY, "No Root Company", "No Root Company", "90000000000077",
                    "no-root-company", "no-root-company@example.invalid");
            jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                    NOROOT_USER, "no-root-member@example.invalid", "No Root Member");
            jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                            + "VALUES (?, ?, ?, 'ACTIVE')",
                    NOROOT_MEMBERSHIP, NOROOT_COMPANY, NOROOT_USER);
        }

        private String noRootMember() {
            return bearerForCompany(NOROOT_USER, NOROOT_COMPANY, NOROOT_MEMBERSHIP, "COMPANY_MEMBER");
        }

        private int folderCount() {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM folders WHERE company_id = ?", Integer.class, NOROOT_COMPANY);
            return count == null ? 0 : count;
        }

        private int grantCount() {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM node_grant WHERE company_id = ?", Integer.class, NOROOT_COMPANY);
            return count == null ? 0 : count;
        }

        @Test
        @DisplayName("member write in a tenant without root -> 503 ROOT_REPAIR_REQUIRED/ROOT_MISSING, zero writes")
        void whenMemberWritesInTenantWithoutRoot_then503AndZeroWrite() throws Exception {
            int foldersBefore = folderCount();
            int grantsBefore = grantCount();

            mockMvc.perform(post("/internal/folders")
                            .header("Authorization", noRootMember())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"NoRoot Probe\"}"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("ROOT_REPAIR_REQUIRED"))
                    .andExpect(jsonPath("$.reason").value("ROOT_MISSING"))
                    .andExpect(jsonPath("$.status").value(503));

            assertThat(folderCount())
                    .as("a refused create must write no folder")
                    .isEqualTo(foldersBefore);
            assertThat(grantCount())
                    .as("a refused create must write no grant")
                    .isEqualTo(grantsBefore);
        }
    }

    private int documentCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE company_id = ?", Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }
}
