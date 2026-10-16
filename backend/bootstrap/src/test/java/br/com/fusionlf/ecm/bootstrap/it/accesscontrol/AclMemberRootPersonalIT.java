package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * QA-02 — the multi-tenant IT of {@code acl-member-root-personal} (ADR-024 / ADR-022 rev.3 / ADR-025).
 *
 * <p>Two disjoint tenants are materialised: column A is the shared fixture
 * ({@link AbstractIT#seedSecureAclFixture()}), column B is a brand-new tenant. The class proves the
 * two properties that {@code TenantIsolationACLIT} and {@code SubjectTenantIT} do not cover for this
 * feature:</p>
 *
 * <ol>
 *   <li>the tenant root and the personal area are invisible across the tenant boundary, with the
 *       cross-tenant answer <b>byte-identical</b> to an unknown id (anti-oracle, C6);</li>
 *   <li>the M3 backfill runs over <b>both</b> tenants — every ACTIVE membership of each tenant gains
 *       exactly one personal folder and its owner grant, and a replay is a no-op.</li>
 * </ol>
 *
 * <p>A cross-tenant probe must also mutate nothing of the other tenant: the {@code node_grant} and
 * {@code acl_audit_event} snapshots of B are taken before and after the probes from A.</p>
 */
class AclMemberRootPersonalIT extends AbstractIT {

    private static final String MIGRATION =
            "db/migration/document/V20261014003__personal_folders_backfill.sql";

    private static final UUID COMPANY_B = UUID.fromString("00000000-0000-0000-0000-000000000d11");
    private static final UUID USER_B = UUID.fromString("00000000-0000-0000-0000-000000000d12");
    private static final UUID ADMIN_MB = UUID.fromString("00000000-0000-0000-0000-000000000d13");
    private static final UUID MEMBER_B_USER = UUID.fromString("00000000-0000-0000-0000-000000000d16");
    private static final UUID MEMBER_B = UUID.fromString("00000000-0000-0000-0000-000000000d17");
    private static final UUID ROOT_B = UUID.fromString("00000000-0000-0000-0000-000000000d14");
    private static final UUID FOLDER_B = UUID.fromString("00000000-0000-0000-0000-000000000d15");

    private static final UUID PERSONAL_A = UUID.fromString("00000000-0000-0000-0000-000000000d21");
    private static final UUID PERSONAL_B = UUID.fromString("00000000-0000-0000-0000-000000000d22");

    private static final String KEY = "multi-tenant-personal:";

    @Autowired
    private PlatformTransactionManager transactionManager;

    private String adminA() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String memberA() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    private String adminB() {
        return bearerForCompany(USER_B, COMPANY_B, ADMIN_MB, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seedTwoTenantWorld() {
        seedSecureAclFixture();
        grantRootBaseline(FIXTURE_COMPANY, FIXTURE_ROOT);
        seedPersonalArea(FIXTURE_COMPANY, PERSONAL_A, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP,
                "Meus Documentos \u00b7 " + FIXTURE_ADMIN_MEMBERSHIP);
        seedTenantB();
    }

    @Test
    @DisplayName("QA-02(a): a member of A reads only the root of A; the root of B is a byte-identical 404")
    void whenMemberOfAReadsTheRootOfB_then404ByteIdentical() throws Exception {
        mockMvc.perform(get("/internal/folders/" + FIXTURE_ROOT).header("Authorization", memberA()))
                .andExpect(status().isOk());

        String foreign = bodyOf(get("/internal/folders/" + ROOT_B).header("Authorization", memberA()));
        String unknown = bodyOf(get("/internal/folders/" + UUID.randomUUID()).header("Authorization", memberA()));

        assertThat(foreign).contains("Resource not found");
        assertThat(foreign)
                .as("a root of another tenant must be indistinguishable from a non-existent id")
                .isEqualTo(unknown);

        // Symmetric: B cannot read the root of A either.
        mockMvc.perform(get("/internal/folders/" + ROOT_B).header("Authorization", adminB()))
                .andExpect(status().isOk());
        String mirrorForeign = bodyOf(get("/internal/folders/" + FIXTURE_ROOT).header("Authorization", adminB()));
        String mirrorUnknown = bodyOf(get("/internal/folders/" + UUID.randomUUID()).header("Authorization", adminB()));
        assertThat(mirrorForeign).isEqualTo(mirrorUnknown);
    }

    @Test
    @DisplayName("QA-02(b): the personal area of one tenant is invisible to the other, both ways")
    void whenPersonalAreaOfTheOtherTenant_then404() throws Exception {
        mockMvc.perform(get("/internal/folders/" + PERSONAL_A).header("Authorization", adminA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personal").value(true));

        mockMvc.perform(get("/internal/folders/" + PERSONAL_A).header("Authorization", adminB()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));

        mockMvc.perform(get("/internal/folders/" + PERSONAL_B).header("Authorization", adminB()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personal").value(true));

        mockMvc.perform(get("/internal/folders/" + PERSONAL_B).header("Authorization", adminA()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }

    @Test
    @DisplayName("QA-02(c): M3 backfills both tenants - each ACTIVE membership gains one folder + grant, replay is a no-op")
    void whenTheBackfillRunsOverTwoTenants_thenEachActiveMembershipGainsExactlyOneFolderAndReplayIsNoOp() {
        resetDatabase();
        UUID companyC1 = UUID.fromString("00000000-0000-0000-0000-000000000d31");
        UUID companyC2 = UUID.fromString("00000000-0000-0000-0000-000000000d32");
        seedBackfillTenant(companyC1, "backfill-two-a", "500000000000a1", 2);
        seedBackfillTenant(companyC2, "backfill-two-b", "500000000000b1", 3);

        executeMigration();

        assertThat(activeMembershipsWithoutExactlyOnePersonalFolder(companyC1)).isZero();
        assertThat(activeMembershipsWithoutExactlyOnePersonalFolder(companyC2)).isZero();
        assertThat(personalFoldersWithoutOwnerGrant(companyC1)).isZero();
        assertThat(personalFoldersWithoutOwnerGrant(companyC2)).isZero();
        assertThat(personalFolderCount(companyC1)).isEqualTo(2);
        assertThat(personalFolderCount(companyC2)).isEqualTo(3);

        long folders = totalPersonalFolders();
        long grants = totalOwnerGrants();

        executeMigration();
        executeMigration();

        assertThat(totalPersonalFolders()).isEqualTo(folders);
        assertThat(totalOwnerGrants()).isEqualTo(grants);
    }

    @Test
    @DisplayName("QA-02(d): a cross-tenant probe from A changes nothing of B's grants or audit")
    void whenProbingTheOtherTenant_thenItsGrantsAndAuditAreUntouched() throws Exception {
        List<Map<String, Object>> grantsBefore = foreignGrantSnapshot();
        List<Map<String, Object>> auditBefore = foreignAuditSnapshot();

        assertThat(bodyOf(get("/internal/folders/" + ROOT_B).header("Authorization", adminA())))
                .contains("Resource not found");
        assertThat(bodyOf(get("/internal/folders/" + PERSONAL_B).header("Authorization", adminA())))
                .contains("Resource not found");
        assertThat(bodyOf(get("/internal/folders/" + PERSONAL_B + "/permissions").header("Authorization", adminA())))
                .contains("Resource not found");
        mockMvc.perform(put("/internal/folders/" + PERSONAL_B + "/permissions").header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), userGrant(FIXTURE_ADMIN_MEMBERSHIP))))
                .andExpect(status().isNotFound());

        assertThat(foreignGrantSnapshot())
                .as("a cross-tenant probe must not touch the grants of the other tenant")
                .isEqualTo(grantsBefore);
        assertThat(foreignAuditSnapshot())
                .as("a cross-tenant probe must not audit against the other tenant")
                .isEqualTo(auditBefore);
    }

    // ---------------------------------------------------------------------------------------------
    // Fixtures and helpers.
    // ---------------------------------------------------------------------------------------------

    private void seedTenantB() {
        seedCompany(COMPANY_B, "tenant-b-personal", "900000000000ee");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                USER_B, "tenant-b-personal-admin@example.invalid", "Tenant B Admin");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                MEMBER_B_USER, "tenant-b-personal-member@example.invalid", "Tenant B Member");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                ADMIN_MB, COMPANY_B, USER_B);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                MEMBER_B, COMPANY_B, MEMBER_B_USER);
        seedRoot(COMPANY_B, ROOT_B);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Pasta B', ?, 1, TRUE)",
                FOLDER_B, COMPANY_B, ROOT_B, "/" + ROOT_B + "/" + FOLDER_B + "/");
        grantRootManage(COMPANY_B, ROOT_B, ADMIN_MB);
        grantRootBaseline(COMPANY_B, ROOT_B);
        seedPersonalArea(COMPANY_B, PERSONAL_B, ROOT_B, ADMIN_MB, "Meus Documentos \u00b7 " + ADMIN_MB);
    }

    private void seedBackfillTenant(UUID companyId, String slug, String document, int activeMembers) {
        seedCompany(companyId, slug, document);
        UUID rootId = UUID.randomUUID();
        seedRoot(companyId, rootId);
        for (int i = 0; i < activeMembers; i++) {
            UUID userId = UUID.randomUUID();
            UUID membershipId = UUID.randomUUID();
            jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                    userId, userId + "@example.invalid", "Backfill " + slug);
            jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                    + "VALUES (?, ?, ?, 'ACTIVE')", membershipId, companyId, userId);
        }
    }

    private void seedCompany(UUID companyId, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                companyId, "Company " + slug, "Company " + slug, document, slug, slug + "@example.invalid");
    }

    private void seedRoot(UUID companyId, UUID rootId) {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                rootId, companyId, "/" + rootId + "/");
    }

    private void seedPersonalArea(UUID companyId, UUID folderId, UUID parentId, UUID owner, String name) {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "owner_company_user_id, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'CUSTOM', ?, ?, 1, ?, FALSE)",
                folderId, companyId, parentId, name,
                "/" + parentId + "/" + folderId + "/", owner);
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, "
                        + "subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, ?, FALSE, 4, NULL, NULL)",
                companyId, folderId, owner);
    }

    private void grantRootBaseline(UUID companyId, UUID rootId) {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')",
                companyId, rootId);
    }

    private String bodyOf(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        return mockMvc.perform(request)
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
    }

    private int activeMembershipsWithoutExactlyOnePersonalFolder(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user cu WHERE cu.company_id = ? AND cu.status = 'ACTIVE' "
                        + "AND (SELECT COUNT(*) FROM folders f WHERE f.company_id = cu.company_id "
                        + "AND f.owner_company_user_id = cu.id) <> 1",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private int personalFoldersWithoutOwnerGrant(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders f WHERE f.company_id = ? AND f.owner_company_user_id IS NOT NULL "
                        + "AND NOT EXISTS (SELECT 1 FROM node_grant g WHERE g.company_id = f.company_id "
                        + "AND g.resource_type = 'FOLDER' AND g.resource_id = f.id "
                        + "AND g.subject_user_id = f.owner_company_user_id AND g.level = 4 "
                        + "AND g.subject_everyone = FALSE AND g.grant_origin IS NULL)",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private long personalFolderCount(UUID companyId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND owner_company_user_id IS NOT NULL",
                Long.class, companyId);
        return count == null ? 0L : count;
    }

    private long totalPersonalFolders() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE owner_company_user_id IS NOT NULL", Long.class);
        return count == null ? 0L : count;
    }

    private long totalOwnerGrants() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE grant_origin IS NULL AND subject_user_id IS NOT NULL",
                Long.class);
        return count == null ? 0L : count;
    }

    private List<Map<String, Object>> foreignGrantSnapshot() {
        return jdbcTemplate.queryForList(
                "SELECT id, subject_user_id, subject_everyone, level, grant_origin "
                        + "FROM node_grant WHERE company_id = ? ORDER BY resource_id, subject_user_id NULLS FIRST, level",
                COMPANY_B);
    }

    private List<Map<String, Object>> foreignAuditSnapshot() {
        return jdbcTemplate.queryForList(
                "SELECT event_action, subject_type, subject_id, previous_level, new_level, outcome "
                        + "FROM acl_audit_event WHERE company_id = ? "
                        + "ORDER BY event_action, subject_type, subject_id NULLS FIRST, outcome, new_level",
                COMPANY_B);
    }

    private void executeMigration() {
        String script = readScript(MIGRATION);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> jdbcTemplate.execute(script));
    }

    private String readScript(String classpathLocation) {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(classpathLocation)) {
            if (input == null) {
                throw new IllegalStateException("Missing classpath migration " + classpathLocation);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true,\"grants\":["
                + String.join(",", grants) + "]}";
    }

    private String userGrant(UUID subjectUserId) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + subjectUserId
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }
}
