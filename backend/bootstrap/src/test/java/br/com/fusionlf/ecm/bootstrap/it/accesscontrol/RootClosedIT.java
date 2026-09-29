package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.document.impl.service.FolderServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RootClosedIT extends AbstractIT {

    private static final UUID COMPANY = UUID.fromString("c4000000-0000-4000-8000-000000000001");
    private static final UUID OTHER_COMPANY = UUID.fromString("c4000000-0000-4000-8000-000000000005");
    private static final UUID ROOT = UUID.fromString("c4000000-0000-4000-8000-000000000002");
    private static final UUID FOLDER = UUID.fromString("c4000000-0000-4000-8000-000000000003");
    private static final UUID DOCUMENT = UUID.fromString("c4000000-0000-4000-8000-000000000004");
    private static final UUID ADMIN = UUID.fromString("c4000000-0000-4000-8000-000000000010");
    private static final UUID MEMBER = UUID.fromString("c4000000-0000-4000-8000-000000000011");
    private static final UUID ADMIN_MEMBERSHIP = UUID.fromString("c4000000-0000-4000-8000-000000000020");
    private static final UUID MEMBER_MEMBERSHIP = UUID.fromString("c4000000-0000-4000-8000-000000000021");
    private static final UUID OTHER_USER = UUID.fromString("c4000000-0000-4000-8000-000000000012");
    private static final UUID OTHER_MEMBERSHIP = UUID.fromString("c4000000-0000-4000-8000-000000000022");

    @Test
    void whenRootClosedWithManage_thenGetListTreeAndMemberReadWork() throws Exception {
        seedCompany();
        insertRoot(false);
        insertFolder();
        insertDocument();
        grantRootManage(COMPANY, ROOT, ADMIN_MEMBERSHIP);
        grantDirect(COMPANY, ResourceType.FOLDER, ROOT, MEMBER_MEMBERSHIP, PermissionLevel.READ);

        String admin = adminBearer();
        String member = memberBearer();

        mockMvc.perform(get("/internal/folders/" + ROOT).header("Authorization", admin))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/folders").header("Authorization", member))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/folders/tree").param("depth", "2")
                        .header("Authorization", member))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member))
                .andExpect(status().isOk());

        assertThat(rootCount()).isOne();
        assertThat(everyoneGrantCount()).isZero();
    }

    @Test
    void whenRootReadyButMemberHasNoRead_thenContentRemainsDenied() throws Exception {
        seedCompany();
        insertRoot(false);
        insertFolder();
        grantRootManage(COMPANY, ROOT, ADMIN_MEMBERSHIP);
        jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ? "
                        + "AND resource_type = 'FOLDER' AND resource_id = ? AND subject_user_id = ?",
                COMPANY, ROOT, MEMBER_MEMBERSHIP);

        mockMvc.perform(get("/internal/folders/" + ROOT)
                        .header("Authorization", memberBearer()))
                .andExpect(status().isNotFound());

        assertThat(rootCount()).isOne();
        assertThat(everyoneGrantCount()).isZero();
    }

    @Test
    void whenRootAbsent_thenReadRoutesFailClosedWithoutCreatingRoot() throws Exception {
        seedCompany();
        String auth = adminBearer();

        mockMvc.perform(get("/internal/folders").header("Authorization", auth))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("ROOT_REPAIR_REQUIRED")));
        mockMvc.perform(get("/internal/folders/tree").header("Authorization", auth))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("ROOT_REPAIR_REQUIRED")));
        mockMvc.perform(get("/internal/documents/filter").header("Authorization", auth))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("ROOT_REPAIR_REQUIRED")));

        assertThat(rootCount()).isZero();
        assertThat(everyoneGrantCount()).isZero();
    }

    @Test
    void whenRootClosedWithoutManage_thenReadRoutesRequireHumanRepair() throws Exception {
        seedCompany();
        insertRoot(false);
        insertFolder();
        insertDocument();
        String auth = adminBearer();

        mockMvc.perform(get("/internal/folders/" + ROOT).header("Authorization", auth))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("ROOT_REPAIR_REQUIRED")));
        mockMvc.perform(get("/internal/folders").header("Authorization", auth))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("ROOT_REPAIR_REQUIRED")));
        mockMvc.perform(get("/internal/folders/tree").header("Authorization", auth))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("ROOT_REPAIR_REQUIRED")));
        mockMvc.perform(get("/internal/documents/filter").header("Authorization", auth))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("ROOT_REPAIR_REQUIRED")));

        assertThat(rootCount()).isOne();
        assertThat(everyoneGrantCount()).isZero();
    }

    @Test
    void whenOnlyCrossCompanyManageExists_thenRootStateFailsClosed() throws Exception {
        seedCompany();
        insertOtherCompany();
        insertRoot(false);
        insertFolder();
        insertDocument();
        insertCrossCompanyRootManage();
        String auth = adminBearer();

        mockMvc.perform(get("/internal/folders/" + ROOT).header("Authorization", auth))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("ROOT_REPAIR_REQUIRED")));
        mockMvc.perform(get("/internal/folders").header("Authorization", auth))
                .andExpect(status().isServiceUnavailable());

        assertThat(rootCount()).isOne();
        assertThat(everyoneGrantCount()).isZero();
    }

    @Test
    void whenRootStateIsChecked_thenNoImplicitRootHelperAndNoEveryoneSeedRemain() {
        seedSecureAclFixture();

        assertThat(everyoneGrantCount(FIXTURE_COMPANY)).isZero();
        assertThat(Arrays.stream(AbstractIT.class.getDeclaredMethods()).map(method -> method.getName()))
                .doesNotContain("grantRootEveryone");
        assertThat(Arrays.stream(FolderServiceImpl.class.getDeclaredMethods()).map(method -> method.getName()))
                .doesNotContain("loadOrCreateRoot", "createRoot");
    }

    private void seedCompany() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        insertCompany(COMPANY, "Root Closed IT", "64000000000001", "root-closed-it");
        insertUser(ADMIN, "root-closed-admin@example.invalid", "Root Closed Admin");
        insertUser(MEMBER, "root-closed-member@example.invalid", "Root Closed Member");
        insertMembership(ADMIN_MEMBERSHIP, COMPANY, ADMIN);
        insertMembership(MEMBER_MEMBERSHIP, COMPANY, MEMBER);
    }

    private void insertOtherCompany() {
        insertCompany(OTHER_COMPANY, "Other Company", "64000000000002", "other-company");
        insertUser(OTHER_USER, "other-user@example.invalid", "Other User");
        insertMembership(OTHER_MEMBERSHIP, OTHER_COMPANY, OTHER_USER);
    }

    private void insertCompany(UUID companyId, String name, String document, String slug) {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                companyId, name, name, document, slug, slug + "@example.invalid");
    }

    private void insertUser(UUID userId, String email, String name) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, email, name);
    }

    private void insertMembership(UUID membershipId, UUID companyId, UUID userId) {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                + "VALUES (?, ?, ?, 'ACTIVE')", membershipId, companyId, userId);
    }

    private void insertRoot(boolean inheritPermissions) {
        jdbcTemplate.update("INSERT INTO folders "
                        + "(id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, ?)",
                ROOT, COMPANY, "/" + ROOT + "/", inheritPermissions);
    }

    private void insertFolder() {
        jdbcTemplate.update("INSERT INTO folders "
                        + "(id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'CUSTOM', 'Filha', ?, 1, TRUE)",
                FOLDER, COMPANY, ROOT, "/" + ROOT + "/" + FOLDER + "/");
    }

    private void insertDocument() {
        jdbcTemplate.update("INSERT INTO documents "
                        + "(id, company_id, parent_folder_id, title, status, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'Root Closed Document', 'PUBLISHED', TRUE)",
                DOCUMENT, COMPANY, FOLDER);
    }

    private void insertCrossCompanyRootManage() {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_user_id, level, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, ?, 4, 'ROOT_SEEDER')",
                OTHER_COMPANY, ROOT, OTHER_MEMBERSHIP);
    }

    private String adminBearer() {
        return bearerForCompany(ADMIN, COMPANY, ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String memberBearer() {
        return bearerForCompany(MEMBER, COMPANY, MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    private int rootCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND code = 'ROOT'",
                Integer.class, COMPANY);
        return count == null ? 0 : count;
    }

    private int everyoneGrantCount() {
        return everyoneGrantCount(COMPANY);
    }

    private int everyoneGrantCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = TRUE",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }
}
