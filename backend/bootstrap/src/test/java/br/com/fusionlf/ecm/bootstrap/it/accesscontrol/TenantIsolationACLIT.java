package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B8.1 / SEC-04 - company filter on every ACL read and write.
 *
 * <p>RF-SEC-04 requires every query and every CRUD operation to be scoped by {@code company_id}
 * and cross-tenant access to be structurally impossible. This class proves it on the HTTP surface
 * (all four permission routes plus the content routes) and on the projection: a dangling
 * cross-company {@code node_grant} row must never be returned to the owning tenant caller and
 * must never grow the row count of that tenant.</p>
 */
class TenantIsolationACLIT extends AbstractIT {

    private static final UUID COMPANY_B = UUID.fromString("00000000-0000-0000-0000-000000000e01");
    private static final UUID ADMIN_USER_B = UUID.fromString("00000000-0000-0000-0000-000000000e02");
    private static final UUID ADMIN_MB = UUID.fromString("00000000-0000-0000-0000-000000000e03");
    private static final UUID ROOT_B = UUID.fromString("00000000-0000-0000-0000-000000000e04");
    private static final UUID FOLDER_B = UUID.fromString("00000000-0000-0000-0000-000000000e05");
    private static final UUID DOC_B = UUID.fromString("00000000-0000-0000-0000-000000000e06");
    private static final String KEY = "tenant-isolation:";

    private String adminA() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String memberA() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    private String adminB() {
        return bearerForCompany(ADMIN_USER_B, COMPANY_B, ADMIN_MB, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seedTwoTenants() {
        seedSecureAclFixture();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY_B, "Tenant B Isolation", "Tenant B Isolation", "90000000000077",
                "tenant-b-isolation", "tenant-b-isolation@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                ADMIN_USER_B, "tenant-b-admin@example.invalid", "Tenant B Admin");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                ADMIN_MB, COMPANY_B, ADMIN_USER_B);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz B', ?, 0, FALSE)",
                ROOT_B, COMPANY_B, "/" + ROOT_B + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Pasta B', ?, 1, TRUE)",
                FOLDER_B, COMPANY_B, ROOT_B, "/" + ROOT_B + "/" + FOLDER_B + "/");
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'Doc B', 'PUBLISHED', TRUE)",
                DOC_B, COMPANY_B, FOLDER_B);
        grantRootManage(COMPANY_B, ROOT_B, ADMIN_MB);
        grantDirect(COMPANY_B, br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.DOCUMENT, DOC_B,
                ADMIN_MB, br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.MANAGE);
    }

    /**
     * B8.1 review (Y-6): the six cross-tenant probes used to assert only the status. A handler
     * that answered 404 <em>after</em> having written, deleted or re-audited the foreign node would
     * have stayed green. The same before/after snapshot pattern already used by
     * {@code SubjectTenantIT} is applied here to both {@code node_grant} and
     * {@code acl_audit_event} of the node of the other tenant.
     */
    @Test
    @DisplayName("SEC-04: every permission route of a node of another tenant answers 404 and changes nothing")
    void whenNodeOfAnotherTenant_thenEveryPermissionRouteIs404() throws Exception {
        List<Map<String, Object>> grantsBefore = foreignGrantSnapshot();
        List<Map<String, Object>> auditBefore = foreignAuditSnapshot();

        assertGeneric404(() -> mockMvc.perform(get("/internal/folders/" + FOLDER_B + "/permissions")
                .header("Authorization", adminA())));
        assertGeneric404(() -> mockMvc.perform(put("/internal/folders/" + FOLDER_B + "/permissions")
                .header("Authorization", adminA())
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload(KEY + UUID.randomUUID(), true, manageGrant(FIXTURE_ADMIN_MEMBERSHIP)))));
        assertGeneric404(() -> mockMvc.perform(put("/internal/folders/" + FOLDER_B + "/permissions/inheritance")
                .header("Authorization", adminA())
                .contentType(MediaType.APPLICATION_JSON).content("{\"inherit\":false}")));
        assertGeneric404(() -> mockMvc.perform(delete("/internal/folders/" + FOLDER_B + "/permissions/"
                        + UUID.randomUUID())
                .header("Authorization", adminA())
                .header("Idempotency-Key", KEY + UUID.randomUUID())));
        assertGeneric404(() -> mockMvc.perform(get("/internal/documents/" + DOC_B + "/permissions")
                .header("Authorization", adminA())));
        assertGeneric404(() -> mockMvc.perform(put("/internal/documents/" + DOC_B + "/permissions")
                .header("Authorization", adminA())
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload(KEY + UUID.randomUUID(), true, manageGrant(FIXTURE_ADMIN_MEMBERSHIP)))));

        assertThat(foreignGrantSnapshot())
                .as("a cross-tenant 404 must not write, delete or alter any grant of the other tenant")
                .isEqualTo(grantsBefore);
        assertThat(foreignAuditSnapshot())
                .as("a cross-tenant 404 must not record an audit event against the other tenant")
                .isEqualTo(auditBefore);
    }

    @Test
    @DisplayName("SEC-04: the mirror image is symmetric - tenant B cannot touch tenant A either")
    void whenActorOfAnotherTenant_thenEveryPermissionRouteIs404() throws Exception {
        assertGeneric404(() -> mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                .header("Authorization", adminB())));
        assertGeneric404(() -> mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                .header("Authorization", adminB())
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload(KEY + UUID.randomUUID(), true, manageGrant(ADMIN_MB)))));
        assertGeneric404(() -> mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT + "/permissions")
                .header("Authorization", adminB())));
    }

    @Test
    @DisplayName("SEC-04: a cross-company grant row is never projected to the owning tenant caller")
    void whenCrossCompanyGrantRowExists_thenItIsNeverProjected() throws Exception {
        // Deliberate dangling row: company B points at a resource that only exists in company A.
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, "
                        + "level) VALUES (?, 'FOLDER', ?, ?, 4)",
                COMPANY_B, FIXTURE_FOLDER, ADMIN_MB);

        mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", adminA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grants.length()").value(0))
                .andExpect(jsonPath("$.grants[*].subjectUserId",
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(ADMIN_MB.toString()))));

        assertThat(grantRows(FIXTURE_COMPANY, "FOLDER", FIXTURE_FOLDER)).isZero();
        assertThat(grantRows(COMPANY_B, "FOLDER", FIXTURE_FOLDER)).isOne();
    }

    @Test
    @DisplayName("SEC-04: content routes of another tenant are 404 and never leak the row")
    void whenContentOfAnotherTenant_then404() throws Exception {
        mockMvc.perform(get("/internal/documents/" + DOC_B).header("Authorization", adminA()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mockMvc.perform(get("/internal/documents/" + DOC_B + "/versions").header("Authorization", adminA()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/internal/folders/" + FOLDER_B + "/children").header("Authorization", adminA()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mockMvc.perform(get("/internal/folders/" + FOLDER_B + "/documents").header("Authorization", adminA()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("SEC-04: the document filter of one tenant never counts rows of another tenant")
    void whenDocumentFilterRuns_thenOnlyOwnCompanyRowsAreCandidates() throws Exception {
        mockMvc.perform(get("/internal/documents/filter").param("size", "50")
                        .header("Authorization", memberA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id",
                        org.hamcrest.Matchers.hasItem(FIXTURE_DRAFT.toString())))
                .andExpect(jsonPath("$.content[*].id",
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(DOC_B.toString()))))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    /**
     * B8.1 review (Y-6): the raw {@code COUNT(*)} version of this test was moved to
     * {@code NodeGrantSeedManifestIT.whenSameResourceIdInTwoCompanies_thenEachCompanySeesOnlyItsOwnGrant},
     * where the same property is proved through the application repository instead of over rows the
     * test itself inserted - here it only restated the Postgres unique constraint, not the
     * application scoping.
     */
    private List<Map<String, Object>> foreignGrantSnapshot() {
        return jdbcTemplate.queryForList(
                "SELECT id, subject_user_id, subject_everyone, level, grant_origin "
                        + "FROM node_grant WHERE company_id = ? AND resource_id IN (?, ?) "
                        + "ORDER BY resource_id, subject_user_id NULLS FIRST, level",
                COMPANY_B, ROOT_B, FOLDER_B);
    }

    private List<Map<String, Object>> foreignAuditSnapshot() {
        // acl_audit_event carries no resource column (it is reached through acl_audit_operation),
        // so the snapshot is scoped by the foreign company itself: a cross-tenant probe must not
        // record any audit event against COMPANY_B, whatever the route.
        return jdbcTemplate.queryForList(
                "SELECT event_action, subject_type, subject_id, previous_level, new_level, outcome "
                        + "FROM acl_audit_event WHERE company_id = ? "
                        + "ORDER BY event_action, subject_type, subject_id NULLS FIRST, outcome, new_level",
                COMPANY_B);
    }

    private int grantRows(UUID companyId, String resourceType, UUID resourceId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = ? AND resource_id = ?",
                Integer.class, companyId, resourceType, resourceId);
        return count == null ? 0 : count;
    }

    private String manageGrant(UUID companyUserId) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + companyUserId
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String payload(String idempotencyKey, boolean confirm, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":" + confirm
                + ",\"grants\":[" + String.join(",", grants) + "]}";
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
