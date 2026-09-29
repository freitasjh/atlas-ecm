package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert.assertDeniedBodyIsClean;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B8.1 / SEC-15 - the last MANAGE of a closed node cannot be removed.
 *
 * <p>RF-SEC-15 requires an invalid removal to answer {@code 409} and to leave the database
 * untouched. "Untouched" is asserted as a full before/after snapshot of the {@code node_grant} rows
 * of the node plus the {@code acl_audit_operation} count, so a rejection that still wrote a grant,
 * deleted a grant or committed an audit operation fails the test.</p>
 */
class LastManageGuardIT extends AbstractIT {

    private static final String KEY = "last-manage:";

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
    }

    @Test
    @DisplayName("SEC-15: replacing the only MANAGE of a closed node is 409 and changes no row")
    void whenReplaceRemovesLastManage_then409AndDatabaseUnchanged() throws Exception {
        // FIXTURE_ROOT is closed (inherit_permissions = FALSE) and holds exactly one MANAGE.
        assertThat(rootManageRows()).isOne();
        assertThat(rootInherits()).isFalse();
        List<Map<String, Object>> before = grantSnapshot("FOLDER", FIXTURE_ROOT);
        int operationsBefore = auditOperations();

        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), readGrantForMember())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));

        assertThat(grantSnapshot("FOLDER", FIXTURE_ROOT)).isEqualTo(before);
        assertThat(rootManageRows()).isOne();
        assertThat(auditOperations()).isEqualTo(operationsBefore);
    }

    @Test
    @DisplayName("SEC-15: deleting the only MANAGE of a closed node is 409 and keeps the grant")
    void whenDeleteLastManage_then409AndGrantRemains() throws Exception {
        UUID grantId = rootManageGrantId();
        List<Map<String, Object>> before = grantSnapshot("FOLDER", FIXTURE_ROOT);
        // B8.1 review (Y-6): the DELETE case only compared the grant rows, so a rejected delete
        // that still committed an audit operation - or replaced the row with an equal-looking one -
        // stayed green. It now uses the same before/after contract as the PUT case.
        int operationsBefore = auditOperations();

        mockMvc.perform(delete("/internal/folders/" + FIXTURE_ROOT + "/permissions/" + grantId)
                        .header("Authorization", admin())
                        .header("Idempotency-Key", KEY + UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));

        assertThat(grantSnapshot("FOLDER", FIXTURE_ROOT)).isEqualTo(before);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM node_grant WHERE id = ?",
                Integer.class, grantId)).isOne();
        assertThat(auditOperations())
                .as("a rejected delete commits no audit operation")
                .isEqualTo(operationsBefore);
    }

    @Test
    @DisplayName("SEC-15: with a second MANAGE holder the removal succeeds and leaves one MANAGE")
    void whenAnotherManageHolderExists_thenRemovalSucceeds() throws Exception {
        grantDirect(FIXTURE_COMPANY,
                br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.FOLDER, FIXTURE_ROOT,
                FIXTURE_MEMBER_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.MANAGE);
        assertThat(rootManageRows()).isEqualTo(2);

        mockMvc.perform(delete("/internal/folders/" + FIXTURE_ROOT + "/permissions/" + rootManageGrantId())
                        .header("Authorization", admin())
                        .header("Idempotency-Key", KEY + UUID.randomUUID()))
                .andExpect(status().isNoContent());

        assertThat(rootManageRows()).isOne();
    }

    @Test
    @DisplayName("SEC-15: the same guard holds for a closed document node")
    void whenClosedDocumentLosesLastManage_then409AndDatabaseUnchanged() throws Exception {
        closeDocumentAndGrantManage();

        List<Map<String, Object>> before = grantSnapshot("DOCUMENT", FIXTURE_DRAFT);
        int operationsBefore = auditOperations();

        mockMvc.perform(put("/internal/documents/" + FIXTURE_DRAFT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), readGrantForMember())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));

        assertThat(grantSnapshot("DOCUMENT", FIXTURE_DRAFT)).isEqualTo(before);
        assertThat(auditOperations()).isEqualTo(operationsBefore);
    }

    @Test
    @DisplayName("SEC-15: an inheriting node is not subject to the guard")
    void whenNodeInherits_thenRemovingDirectManageSucceeds() throws Exception {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, FIXTURE_FOLDER)).isTrue();

        mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), readGrantForMember())))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND level = 4",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER)).isZero();
    }

    @Test
    @DisplayName("SEC-15: the 409 body carries the machine code and no internal detail")
    void whenLastManageRejected_thenBodyIsMachineCodedAndClean() throws Exception {
        String body = mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), readGrantForMember())))
                .andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString();

        // B8.1 review (Y-5): this used a local six-marker copy of the projection contract, which
        // was strictly weaker than the one in DeniedResponseProjectionIT. It is now the shared
        // helper, so this test gains the UUID, camelCase and case-insensitive markers too.
        assertDeniedBodyIsClean(body, "/" + FIXTURE_ROOT + "/",
                FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
        assertThat(body).contains("LAST_MANAGE_REQUIRED");
    }

    private void closeDocumentAndGrantManage() {
        jdbcTemplate.update("UPDATE documents SET inherit_permissions = FALSE WHERE id = ? AND company_id = ?",
                FIXTURE_DRAFT, FIXTURE_COMPANY);
        grantDirect(FIXTURE_COMPANY,
                br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.DOCUMENT, FIXTURE_DRAFT,
                FIXTURE_ADMIN_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.MANAGE);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM documents WHERE id = ?", Boolean.class, FIXTURE_DRAFT)).isFalse();
    }

    private List<Map<String, Object>> grantSnapshot(String resourceType, UUID resourceId) {
        return jdbcTemplate.queryForList(
                "SELECT id, subject_user_id, subject_group_id, subject_everyone, level, grant_origin "
                        + "FROM node_grant WHERE company_id = ? AND resource_type = ? AND resource_id = ? "
                        + "ORDER BY subject_user_id NULLS FIRST, subject_group_id NULLS FIRST, level",
                FIXTURE_COMPANY, resourceType, resourceId);
    }

    private UUID rootManageGrantId() {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND level = 4 LIMIT 1",
                UUID.class, FIXTURE_COMPANY, FIXTURE_ROOT);
    }

    private int rootManageRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND level = 4",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT);
        return count == null ? 0 : count;
    }

    private boolean rootInherits() {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, FIXTURE_ROOT));
    }

    private int auditOperations() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ?", Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }

    private String readGrantForMember() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_MEMBER_MEMBERSHIP
                + "\",\"permissions\":[\"READ\"]}";
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true"
                + ",\"grants\":[" + String.join(",", grants) + "]}";
    }
}
