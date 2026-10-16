package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.document.impl.service.RootFolderCreationGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * QA-01 — the consolidated SEC matrix of {@code acl-member-root-personal} (ADR-024 + ADR-022 rev.3 +
 * ADR-025), end to end over the real filter chain and a real PostgreSQL.
 *
 * <p>Each row is asserted as a <b>non-vacuous pair</b>: a positive case that only passes when the
 * mechanism under test is active, next to the control that would flip if the mechanism were removed.
 * The matrix exists because the individual ITs (<code>RootBaselineScopeIT</code>,
 * <code>RootSystemBaselineIT</code>, <code>RootEveryoneSystemOwnedIT</code>,
 * <code>PersonalFolderVetoIT</code>, <code>RootFolderQuotaRateLimitIT</code>,
 * <code>RootMemberFolderCreationIT</code>) each pin one mechanism; this class pins the SEC matrix as a
 * whole and closes the one behavioural gap none of them covered:</p>
 *
 * <ul>
 *   <li><b>SEC-MR-02</b> — the walk-up {@code personal} flag is exposed in the <b>DTO</b> for a folder
 *       <b>and</b> for a document (until here it was covered only by the mapper unit test), with a
 *       corporate node as the {@code personal=false} control (SPEC §12.1 / §13.3);</li>
 * </ul>
 *
 * <p>L1 is opened for this context ({@code atlas.acl.l1.stage=B}) so a real {@code COMPANY_MEMBER}
 * reaches the create endpoint in RF-01/C7 — the same gate {@code RootMemberFolderCreationIT} opens.</p>
 */
@TestPropertySource(properties = "atlas.acl.l1.stage=B")
class AclMemberRootPersonalSecMatrixIT extends AbstractIT {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final UUID PERSONAL_FOLDER = UUID.fromString("b0000000-0000-4000-8000-000000000071");
    private static final UUID PERSONAL_SUBFOLDER = UUID.fromString("b0000000-0000-4000-8000-000000000072");
    private static final UUID PERSONAL_DOC = UUID.fromString("b0000000-0000-4000-8000-000000000073");
    private static final UUID CORPORATE_DOC = UUID.fromString("b0000000-0000-4000-8000-000000000074");

    private static final UUID COMPANY_B = UUID.fromString("00000000-0000-0000-0000-000000000d01");
    private static final UUID USER_B = UUID.fromString("00000000-0000-0000-0000-000000000d02");
    private static final UUID ADMIN_MB = UUID.fromString("00000000-0000-0000-0000-000000000d03");
    private static final UUID ROOT_B = UUID.fromString("00000000-0000-0000-0000-000000000d04");
    private static final UUID FOLDER_B = UUID.fromString("00000000-0000-0000-0000-000000000d05");

    private static final String KEY = "sec-matrix:";

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    /** A third party that clears the L1 guard but has no MANAGE on the personal folder (anti-oracle 404). */
    private String thirdPartyAdmin() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String adminB() {
        return bearerForCompany(USER_B, COMPANY_B, ADMIN_MB, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        seedPersonalSubtree();
        seedTenantB();
    }

    // ---------------------------------------------------------------------------------------------
    // SEC-MR-01 / SEC-MR-01c — the root baseline is node-local: it is the only reason a member can
    // read the root, and it must not reach the child.
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("SEC-MR-01c: without the baseline a member cannot read the root (control-off)")
    void secMr01c_whenNoBaseline_thenMemberCannotReadRoot() throws Exception {
        mockMvc.perform(get("/internal/folders/" + FIXTURE_ROOT).header("Authorization", member()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("SEC-MR-01: the baseline makes the root readable (200) and does not propagate to the child (404)")
    void secMr01_whenBaseline_thenRoot200AndChild404() throws Exception {
        grantRootBaseline(FIXTURE_COMPANY, FIXTURE_ROOT);

        mockMvc.perform(get("/internal/folders/" + FIXTURE_ROOT).header("Authorization", member()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER).header("Authorization", member()))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------------------------------------
    // SEC-MR-02 — the GAP this class closes: the walk-up `personal` in the DTO, folder AND document.
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("SEC-MR-02: the mailbox folder and its subfolder answer personal=true, a corporate folder personal=false")
    void secMr02_whenFolderIsInThePersonalSubtree_thenDtoCarriesPersonalTrue() throws Exception {
        grantRootBaseline(FIXTURE_COMPANY, FIXTURE_ROOT);

        mockMvc.perform(get("/internal/folders/" + PERSONAL_FOLDER).header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personal").value(true))
                .andExpect(jsonPath("$.displayName").value("Meus Documentos"));

        mockMvc.perform(get("/internal/folders/" + PERSONAL_SUBFOLDER).header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personal").value(true));

        mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER).header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personal").value(false));
    }

    @Test
    @DisplayName("SEC-MR-02: a document inside the personal area carries personal=true; a corporate one personal=false")
    void secMr02_whenDocumentIsInThePersonalSubtree_thenDtoCarriesPersonalTrue() throws Exception {
        grantRootBaseline(FIXTURE_COMPANY, FIXTURE_ROOT);

        mockMvc.perform(get("/internal/folders/" + PERSONAL_FOLDER + "/documents").header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(PERSONAL_DOC.toString()))
                .andExpect(jsonPath("$.content[0].personal").value(true));

        mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER + "/documents").header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(CORPORATE_DOC.toString()))
                .andExpect(jsonPath("$.content[0].personal").value(false));
    }

    // ---------------------------------------------------------------------------------------------
    // SEC-MR-03 / SEC-MR-04 / SEC-MR-05 — the personal-area write vetoes.
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("SEC-MR-03: the owner cannot share the personal area (403) and a third party gets the anti-oracle 404")
    void secMr03_whenPersonalAreaIsShared_thenOwner403AndThirdParty404() throws Exception {
        mockMvc.perform(put(permissions(PERSONAL_FOLDER)).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), userGrant(FIXTURE_MEMBER_MEMBERSHIP))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PERSONAL_FOLDER_NOT_SHAREABLE"));

        mockMvc.perform(put(permissions(PERSONAL_FOLDER)).header("Authorization", thirdPartyAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), userGrant(FIXTURE_MEMBER_MEMBERSHIP))))
                .andExpect(status().isNotFound());

        mockMvc.perform(put(permissions(FIXTURE_FOLDER)).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), userGrant(FIXTURE_MEMBER_MEMBERSHIP))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("SEC-MR-04: reopening the personal-area inheritance -> 422 PERSONAL_FOLDER_INHERITANCE_FORBIDDEN")
    void secMr04_whenInheritanceReopened_then422() throws Exception {
        mockMvc.perform(put(permissions(PERSONAL_FOLDER) + "/inheritance").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inherit\":true}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PERSONAL_FOLDER_INHERITANCE_FORBIDDEN"));
    }

    @Test
    @DisplayName("SEC-MR-05: removing the owner's only MANAGE is 409 and moving the personal folder is 422")
    void secMr05_whenOwnerRemovesManageOrMoves_then409And422() throws Exception {
        mockMvc.perform(delete(permissions(PERSONAL_FOLDER) + "/" + ownerGrantId()).header("Authorization", admin())
                        .header("Idempotency-Key", KEY + UUID.randomUUID()))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/internal/folders/" + PERSONAL_FOLDER + "/move").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinationParentId\":\"" + FIXTURE_FOLDER + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("PERSONAL_FOLDER_MOVE_FORBIDDEN"));
    }

    // ---------------------------------------------------------------------------------------------
    // SEC-MR-06 / SEC-MR-07 — the system-owned, immutable root baseline.
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("SEC-MR-06: a client EVERYONE on the root is 422 ROOT_EVERYONE_IS_SYSTEM_OWNED and mutates no grant")
    void secMr06_whenClientEveryoneOnRoot_then422AndBaselineIntact() throws Exception {
        grantRootBaseline(FIXTURE_COMPANY, FIXTURE_ROOT);

        mockMvc.perform(put(permissions(FIXTURE_ROOT)).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), userGrant(FIXTURE_ADMIN_MEMBERSHIP), everyoneGrant())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ROOT_EVERYONE_IS_SYSTEM_OWNED"));

        assertThat(baselineOrigin()).isEqualTo("ROOT_BASELINE");
        assertThat(manualEveryoneRows()).isZero();
    }

    @Test
    @DisplayName("SEC-MR-07: deleting the baseline is 409 ROOT_BASELINE_REQUIRED; a root PUT preserves it node-local")
    void secMr07_whenBaselineRemovedOrReplaced_then409AndPreserved() throws Exception {
        grantRootBaseline(FIXTURE_COMPANY, FIXTURE_ROOT);

        mockMvc.perform(delete(permissions(FIXTURE_ROOT) + "/" + baselineGrantId())
                        .header("Authorization", admin())
                        .header("Idempotency-Key", KEY + UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROOT_BASELINE_REQUIRED"));
        assertThat(baselineOrigin()).isEqualTo("ROOT_BASELINE");

        mockMvc.perform(put(permissions(FIXTURE_ROOT)).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), userGrant(FIXTURE_ADMIN_MEMBERSHIP))))
                .andExpect(status().isOk());
        assertThat(baselineOrigin()).isEqualTo("ROOT_BASELINE");
        mockMvc.perform(get("/internal/folders/" + FIXTURE_ROOT).header("Authorization", member()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER).header("Authorization", member()))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------------------------------------
    // SEC-MR-08 — quota and rate limit on creating a first-level folder.
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("SEC-MR-08: creation is admitted up to the rate cap and refused (429) above it")
    void secMr08_whenRateExceedsCap_then429() throws Exception {
        grantRootBaseline(FIXTURE_COMPANY, FIXTURE_ROOT);

        for (int i = 0; i < RootFolderCreationGuard.MAX_CREATIONS_PER_MINUTE; i++) {
            mockMvc.perform(post("/internal/folders").header("Authorization", admin())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Rate " + i + "\"}"))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/internal/folders").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Rate overflow\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
    }

    @Test
    @DisplayName("SEC-MR-08: a member at the 50-folder cap is refused (429 ROOT_FOLDER_QUOTA_EXCEEDED)")
    void secMr08_whenQuotaAtCap_then429QuotaExceeded() throws Exception {
        grantRootBaseline(FIXTURE_COMPANY, FIXTURE_ROOT);
        jdbcTemplate.update("INSERT INTO folders (company_id, parent_id, code, name, path, depth, created_by) "
                        + "SELECT ?, ?, 'CUSTOM', 'Seed ' || g, '/' || ? || '/seed' || g || '/', 1, ? "
                        + "FROM generate_series(1, ?) g",
                FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ROOT, FIXTURE_ADMIN_USER,
                RootFolderCreationGuard.MAX_ROOT_FOLDERS_PER_MEMBER);

        mockMvc.perform(post("/internal/folders").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"One too many\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ROOT_FOLDER_QUOTA_EXCEEDED"));
    }

    // ---------------------------------------------------------------------------------------------
    // SEC-MR-09 — anti-oracle cross-tenant on the permission and content routes.
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("SEC-MR-09: the permission and content routes of another tenant answer the generic 404")
    void secMr09_whenNodeOfAnotherTenant_then404() throws Exception {
        assertGeneric404(() -> mockMvc.perform(get("/internal/folders/" + FOLDER_B + "/permissions")
                .header("Authorization", admin())));
        assertGeneric404(() -> mockMvc.perform(put(permissions(FOLDER_B)).header("Authorization", admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload(KEY + UUID.randomUUID(), userGrant(FIXTURE_ADMIN_MEMBERSHIP)))));
        assertGeneric404(() -> mockMvc.perform(get("/internal/folders/" + ROOT_B).header("Authorization", admin())));
        assertGeneric404(() -> mockMvc.perform(get("/internal/folders/" + FOLDER_B + "/children")
                .header("Authorization", admin())));
    }

    // ---------------------------------------------------------------------------------------------
    // RF-01 / C7 — a member creates first-level content in the collaborative root.
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("RF-01/C7: a member with the baseline creates a folder in the root -> 201 and gets MANAGE")
    void rf01_whenMemberCreatesInRoot_then201AndCreatorManage() throws Exception {
        grantRootBaseline(FIXTURE_COMPANY, FIXTURE_ROOT);

        MvcResult result = mockMvc.perform(post("/internal/folders").header("Authorization", member())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Minha pasta\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").value(FIXTURE_ROOT.toString()))
                .andReturn();

        UUID createdId = UUID.fromString(
                MAPPER.readTree(result.getResponse().getContentAsString()).get("id").asText());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ? AND level = 4",
                Integer.class, FIXTURE_COMPANY, createdId, FIXTURE_MEMBER_MEMBERSHIP))
                .as("C7: the creator receives MANAGE on the folder it created")
                .isOne();
    }

    // ---------------------------------------------------------------------------------------------
    // Fixtures and helpers.
    // ---------------------------------------------------------------------------------------------

    private void grantRootBaseline(UUID companyId, UUID rootId) {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')",
                companyId, rootId);
    }

    /**
     * The personal area of the fixture: the owner's "Meus Documentos" plus a subfolder and a published
     * document inside it. The subfolder inherits, so the owner's MANAGE grant (origin NULL) reaches it;
     * the document is PUBLISHED so inheritance is admitted (a DRAFT would need a direct grant).
     */
    private void seedPersonalSubtree() {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "owner_company_user_id, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'CUSTOM', ?, ?, 1, ?, FALSE)",
                PERSONAL_FOLDER, FIXTURE_COMPANY, FIXTURE_ROOT,
                "Meus Documentos \u00b7 " + FIXTURE_ADMIN_MEMBERSHIP,
                "/" + FIXTURE_ROOT + "/" + PERSONAL_FOLDER + "/", FIXTURE_ADMIN_MEMBERSHIP);
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, "
                        + "subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, ?, FALSE, 4, NULL, NULL)",
                FIXTURE_COMPANY, PERSONAL_FOLDER, FIXTURE_ADMIN_MEMBERSHIP);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Subpasta', ?, 2, TRUE)",
                PERSONAL_SUBFOLDER, FIXTURE_COMPANY, PERSONAL_FOLDER,
                "/" + FIXTURE_ROOT + "/" + PERSONAL_FOLDER + "/" + PERSONAL_SUBFOLDER + "/");
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'Doc pessoal', 'PUBLISHED', TRUE)",
                PERSONAL_DOC, FIXTURE_COMPANY, PERSONAL_FOLDER);
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'Doc corporativo', 'PUBLISHED', TRUE)",
                CORPORATE_DOC, FIXTURE_COMPANY, FIXTURE_FOLDER);
    }

    private void seedTenantB() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY_B, "Tenant B Matrix", "Tenant B Matrix", "900000000000dd",
                "tenant-b-matrix", "tenant-b-matrix@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                USER_B, "tenant-b-matrix@example.invalid", "Tenant B Matrix");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                ADMIN_MB, COMPANY_B, USER_B);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz B', ?, 0, FALSE)",
                ROOT_B, COMPANY_B, "/" + ROOT_B + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Pasta B', ?, 1, TRUE)",
                FOLDER_B, COMPANY_B, ROOT_B, "/" + ROOT_B + "/" + FOLDER_B + "/");
        grantRootManage(COMPANY_B, ROOT_B, ADMIN_MB);
    }

    private UUID ownerGrantId() {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_id = ? AND subject_user_id = ?",
                UUID.class, FIXTURE_COMPANY, PERSONAL_FOLDER, FIXTURE_ADMIN_MEMBERSHIP);
    }

    private UUID baselineGrantId() {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                UUID.class, FIXTURE_COMPANY, FIXTURE_ROOT);
    }

    private String baselineOrigin() {
        return jdbcTemplate.queryForObject(
                "SELECT grant_origin FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                String.class, FIXTURE_COMPANY, FIXTURE_ROOT);
    }

    private int manualEveryoneRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE AND grant_origin = 'MANUAL'",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT);
        return count == null ? 0 : count;
    }

    private String permissions(UUID folderId) {
        return "/internal/folders/" + folderId + "/permissions";
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true,\"grants\":["
                + String.join(",", grants) + "]}";
    }

    private String userGrant(UUID subjectUserId) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + subjectUserId
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String everyoneGrant() {
        return "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}";
    }

    private void assertGeneric404(ThrowingCall call) throws Exception {
        call.run()
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }

    @FunctionalInterface
    private interface ThrowingCall {
        org.springframework.test.web.servlet.ResultActions run() throws Exception;
    }
}
