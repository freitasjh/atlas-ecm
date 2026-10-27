package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B6.2 HTTP contract of the ACL internal endpoints (ADR-018).
 *
 * <p>Covers the full deterministic outcome set - {@code 200}, {@code 204}, {@code 400},
 * {@code 401}, {@code 403}, {@code 404}, {@code 409}, {@code 422}, {@code 503} - plus the
 * precedence between the categories, the conditional EVERYONE confirmation, the structured
 * EVERYONE warning and the anti-PII shape of every response. {@code 406} is never an ACL answer and
 * is asserted as such.</p>
 *
 * <p>Pinned to stage A: the subject of {@code whenL1Missing_then403} and of the
 * member write in {@code whenDocumentRoute_thenSameClassification} <b>is</b> the 403 of L1 (provenance
 * L1). Under the product default (B) the member holds the write codes, clears L1 and meets the L2
 * answer instead. The 404 anti-oracle cases are stage-insensitive and stay valid under the pin.</p>
 */
@TestPropertySource(properties = "atlas.acl.l1.stage=A")
class AclHttpContractIT extends AbstractIT {

    private static final UUID COMPANY_B = UUID.fromString("00000000-0000-0000-0000-000000000d01");
    private static final UUID ADMIN_USER_B = UUID.fromString("00000000-0000-0000-0000-000000000d02");
    private static final UUID ADMIN_MB = UUID.fromString("00000000-0000-0000-0000-000000000d03");
    private static final String KEY = "acl-contract:";

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    private String otherTenantAdmin() {
        return bearerForCompany(ADMIN_USER_B, COMPANY_B, ADMIN_MB, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY_B, "Other Contract Company", "Other Contract Company", "90000000000099",
                "other-contract-company", "other-contract@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                ADMIN_USER_B, "other-contract-admin@example.invalid", "Other Contract Admin");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                ADMIN_MB, COMPANY_B, ADMIN_USER_B);
    }

    private String folderPath() {
        return "/internal/folders/" + FIXTURE_FOLDER + "/permissions";
    }

    private String documentPath() {
        return "/internal/documents/" + FIXTURE_DRAFT + "/permissions";
    }

    private String key() {
        return KEY + UUID.randomUUID();
    }

    private String userPermissionsGrant(String... permissions) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_MEMBER_MEMBERSHIP
                + "\",\"permissions\":[" + quoted(permissions) + "]}";
    }

    private String everyoneGrant() {
        return "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}";
    }

    private String quoted(String... values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append('"').append(value).append('"');
        }
        return builder.toString();
    }

    private String payload(String idempotencyKey, Boolean confirm, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\""
                + (confirm == null ? "" : ",\"confirmPublicExposure\":" + confirm)
                + ",\"grants\":[" + String.join(",", grants) + "]}";
    }

    private UUID grantId(String resourceType, UUID resourceId, UUID subjectUserId) {
        List<UUID> ids = jdbcTemplate.queryForList(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = ? AND resource_id = ? "
                        + "AND subject_user_id = ?",
                UUID.class, FIXTURE_COMPANY, resourceType, resourceId, subjectUserId);
        assertThat(ids).as("the grant must exist for this step").hasSize(1);
        return ids.getFirst();
    }

    private int grantCount(String resourceType, UUID resourceId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = ? AND resource_id = ?",
                Integer.class, FIXTURE_COMPANY, resourceType, resourceId);
        return count == null ? 0 : count;
    }

    private int auditOperations() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND action = 'GRANT_REPLACE'",
                Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }

    // ---------------------------------------------------------------- 200 / 204

    @Test
    @DisplayName("200: canonical replace returns the final set, 200 on read, 204 on delete")
    void whenCanonicalReplaceReadDelete_then200And204() throws Exception {
        String replaceKey = key();

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(replaceKey, null, userPermissionsGrant("READ", "WRITE", "DELETE",
                                "MANAGE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceType").value("FOLDER"))
                .andExpect(jsonPath("$.grants.length()").value(1))
                .andExpect(jsonPath("$.grants[0].level").value("MANAGE"))
                .andExpect(jsonPath("$.warnings.length()").value(0));

        mockMvc.perform(get(folderPath()).header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grants.length()").value(1));

        mockMvc.perform(delete(folderPath() + "/" + grantId("FOLDER", FIXTURE_FOLDER, FIXTURE_MEMBER_MEMBERSHIP))
                        .header("Authorization", admin())
                        .header("Idempotency-Key", key()))
                .andExpect(status().isNoContent());

        assertThat(grantCount("FOLDER", FIXTURE_FOLDER)).isZero();
    }

    @Test
    @DisplayName("document route applies the same ADR-018 classification (P6/P8)")
    void whenDocumentRoute_thenSameClassification() throws Exception {
        // Structural 400: the payload is refused before the resource is ever resolved.
        mockMvc.perform(put(documentPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grants\":[" + userPermissionsGrant("READ") + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACL_IDEMPOTENCY_KEY_REQUIRED"));

        // Semantic 422: a legacy shape is refused before any grant is resolved or persisted.
        mockMvc.perform(put(documentPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), true, "{\"subjectType\":\"EVERYONE\",\"level\":\"MANAGE\"}")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACL_NON_CANONICAL_PAYLOAD"));

        // 401 before 403: no token at all.
        mockMvc.perform(get(documentPath()).header("Authorization", ""))
                .andExpect(status().isUnauthorized());

        // 403 L1 before any resource resolution.
        mockMvc.perform(put(documentPath()).header("Authorization", member())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), true, userPermissionsGrant("READ"))))
                .andExpect(status().isForbidden());

        assertThat(grantCount("DOCUMENT", FIXTURE_DRAFT))
                .as("a rejected payload must never mutate a document grant").isOne();
    }

    // ---------------------------------------------------------------------- 400

    @Test
    @DisplayName("400: malformed JSON, missing grants and invalid capability type")
    void whenMalformedPayload_then400() throws Exception {
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"grants\":["))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"idempotencyKey\":\"" + key() + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), null,
                                "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"SUPERUSER\"]}")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("400: grant with no capability representation at all")
    void whenGrantWithoutCapabilities_then400() throws Exception {
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), null, "{\"subjectType\":\"EVERYONE\"}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACL_PERMISSIONS_REQUIRED"));
    }

    @Test
    @DisplayName("400: canonical payload without idempotencyKey")
    void whenIdempotencyKeyMissing_then400() throws Exception {
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grants\":[" + userPermissionsGrant("READ") + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACL_IDEMPOTENCY_KEY_REQUIRED"));

        mockMvc.perform(delete(folderPath() + "/" + UUID.randomUUID()).header("Authorization", admin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACL_IDEMPOTENCY_KEY_REQUIRED"));
    }

    // ---------------------------------------------------------------------- 401

    @Test
    @DisplayName("401: missing and invalid token, never 403")
    void whenTokenMissingOrInvalid_then401() throws Exception {
        mockMvc.perform(get(folderPath()).header("Authorization", ""))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get(folderPath()).header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put(folderPath()).header("Authorization", "Bearer not-a-jwt")
                        .contentType(MediaType.APPLICATION_JSON).content(payload(key(), null, everyoneGrant())))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- 403 / 404

    @Test
    @DisplayName("403: L1 denial")
    void whenL1Missing_then403() throws Exception {
        mockMvc.perform(put(folderPath()).header("Authorization", member())
                        .contentType(MediaType.APPLICATION_JSON).content(payload(key(), null, everyoneGrant())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("403: higher level only after READ is confirmed")
    void whenReadWithoutManage_then403() throws Exception {
        // READ confirmed on the node itself, MANAGE absent: the answer is 403, not 404.
        grantDirect(FIXTURE_COMPANY, ResourceType.FOLDER, FIXTURE_FOLDER, FIXTURE_MEMBER_MEMBERSHIP,
                PermissionLevel.READ);

        mockMvc.perform(get(folderPath()).header("Authorization", member()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("404: a node without READ is indistinguishable from a node that does not exist")
    void whenNoReadOnNode_then404AntiOracle() throws Exception {
        String noRead = mockMvc.perform(get(folderPath()).header("Authorization", member()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        String unknown = mockMvc.perform(get("/internal/folders/" + UUID.randomUUID() + "/permissions")
                        .header("Authorization", member()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        assertThat(noRead).isEqualTo(unknown);
    }

    @Test
    @DisplayName("404: cross-tenant node answers the anti-oracle body")
    void whenCrossTenant_then404() throws Exception {
        String response = mockMvc.perform(get(folderPath()).header("Authorization", otherTenantAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        String unknownNode = mockMvc.perform(get("/internal/folders/" + UUID.randomUUID() + "/permissions")
                        .header("Authorization", otherTenantAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        assertThat(response).isEqualTo(unknownNode);
    }

    @Test
    @DisplayName("404: no READ on a content route is indistinguishable from a missing resource")
    void whenNoRead_then404AntiOracle() throws Exception {
        jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ? AND resource_type = 'DOCUMENT' "
                        + "AND resource_id = ? AND subject_user_id = ?",
                FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP);
        String bearer = member();

        String noRead = mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT)
                        .header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        String missing = mockMvc.perform(get("/internal/documents/" + UUID.randomUUID())
                        .header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        assertThat(noRead).isEqualTo(missing);
    }

    /**
     * BUG-ACL-03 (resolved in B8.1-fix): the anti-oracle denial of a foreign subject is a security
     * event, so OWASP A09 requires a {@code REJECTED} audit operation. The response is unchanged
     * - the generic anti-oracle {@code 404} - and the write side is unchanged: the extra operation
     * is {@code REJECTED}, never a {@code SUCCESS}, so no grant was ever created.
     */
    @Test
    @DisplayName("404: subject of another tenant is an anti-oracle 404 and writes no grant")
    void whenSubjectOfAnotherTenant_then404() throws Exception {
        int before = auditOperations();

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), null, "{\"subjectType\":\"USER\",\"subjectUserId\":\""
                                + ADMIN_MB + "\",\"permissions\":[\"READ\"]}")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));

        assertThat(auditOperations()).isEqualTo(before + 1);
        assertThat(rejectedOperations()).isOne();
    }

    private int rejectedOperations() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND outcome = 'REJECTED' "
                        + "AND error_code = 'ACL_SUBJECT_CROSS_TENANT'", Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }

    // ---------------------------------------------------------------------- 409

    @Test
    @DisplayName("409: idempotency key reused with a different canonical fingerprint")
    void whenIdempotencyKeyReused_then409() throws Exception {
        String reused = key();
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(reused, null, userPermissionsGrant("READ", "WRITE"))))
                .andExpect(status().isOk());

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(reused, null, userPermissionsGrant("READ", "WRITE", "DELETE"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    @DisplayName("409: same key and same fingerprint replays without a new operation")
    void whenIdempotentReplay_then200WithoutNewOperation() throws Exception {
        String replayed = key();
        String body = payload(replayed, null, userPermissionsGrant("READ", "WRITE", "DELETE", "MANAGE"));

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        int afterFirst = auditOperations();

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        assertThat(auditOperations()).isEqualTo(afterFirst);
    }

    @Test
    @DisplayName("409: removing the last MANAGE of a closed node")
    void whenLastManageRemoved_then409() throws Exception {
        jdbcTemplate.update("UPDATE folders SET inherit_permissions = FALSE WHERE id = ?",
                FIXTURE_FOLDER);
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, "
                        + "level) VALUES (?, 'FOLDER', ?, ?, 4)",
                FIXTURE_COMPANY, FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP);

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), null, userPermissionsGrant("READ"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));
    }

    // ---------------------------------------------------------------------- 422

    @Test
    @DisplayName("422: isolated upper level is not a cumulative capability set")
    void whenIsolatedUpperLevel_then422() throws Exception {
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), true, "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"WRITE\"]}")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACL_LEVEL_NOT_CUMULATIVE"));

        assertThat(grantCount("FOLDER", FIXTURE_FOLDER)).isZero();
    }

    @Test
    @DisplayName("422: legacy level and boolean shapes are rejected, never converted")
    void whenLegacyShape_then422() throws Exception {
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), true,
                                "{\"subjectType\":\"EVERYONE\",\"level\":\"MANAGE\"}")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACL_NON_CANONICAL_PAYLOAD"));

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), true,
                                "{\"subjectType\":\"EVERYONE\",\"read\":true,\"write\":true}")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACL_NON_CANONICAL_PAYLOAD"));

        assertThat(grantCount("FOLDER", FIXTURE_FOLDER)).isZero();
    }

    @Test
    @DisplayName("422: EVERYONE without explicit confirmation")
    void whenEveryoneWithoutConfirmation_then422() throws Exception {
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), null, everyoneGrant())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("EVERYONE_CONFIRMATION_REQUIRED"));

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), false, everyoneGrant())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("EVERYONE_CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("422: EVERYONE with confirmation succeeds and returns the structured warning")
    void whenEveryoneConfirmed_then200WithWarning() throws Exception {
        String body = mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), true, userPermissionsGrant("READ", "WRITE", "DELETE", "MANAGE"),
                                everyoneGrant())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings.length()").value(1))
                .andExpect(jsonPath("$.warnings[0].code").value("EVERYONE_PUBLIC_EXPOSURE"))
                .andExpect(jsonPath("$.warnings[0].subjectType").value("EVERYONE"))
                .andReturn().getResponse().getContentAsString();

        assertThat(warningOf(body))
                .as("the warning itself must expose the code and the subject type only")
                .isEqualTo("{\"code\":\"EVERYONE_PUBLIC_EXPOSURE\",\"subjectType\":\"EVERYONE\"}");
    }

    private String warningOf(String body) {
        int start = body.indexOf("\"warnings\":[");
        assertThat(start).as("warnings array must be present: %s", body).isNotNegative();
        int end = body.indexOf(']', start);
        return body.substring(start + "\"warnings\":[".length(), end).stripTrailing();
    }

    private int statusOf(String body) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\"status\":(\\d+)").matcher(body);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : -1;
    }

    // ------------------------------------------------------------------ precedence

    @Test
    @DisplayName("precedence: 422 before 409 for a semantic violation reusing an occupied key")
    void whenSemanticAndKeyReuse_then422() throws Exception {
        String occupied = key();
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(occupied, null, userPermissionsGrant("READ", "WRITE"))))
                .andExpect(status().isOk());

        int before = auditOperations();

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(occupied, null,
                                "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"WRITE\"]}")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACL_LEVEL_NOT_CUMULATIVE"));

        assertThat(auditOperations()).isEqualTo(before);
    }

    @Test
    @DisplayName("precedence: 400 before 422 for a legacy shape without idempotencyKey")
    void whenLegacyShapeWithoutKey_then400() throws Exception {
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grants\":[{\"subjectType\":\"EVERYONE\",\"level\":\"MANAGE\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACL_IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    @DisplayName("precedence: replaying an invalid request repeats 422 and writes no new audit")
    void whenInvalidReplayed_then422WithoutNewAudit() throws Exception {
        String rejected = key();
        String body = payload(rejected, null, "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"WRITE\"]}");

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableEntity());
        int afterFirst = auditOperations();

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACL_LEVEL_NOT_CUMULATIVE"));

        assertThat(auditOperations()).isEqualTo(afterFirst);
    }

    // ---------------------------------------------------------------------- 503

    @Test
    @DisplayName("503: audit infrastructure unavailable rolls back everything and stays generic")
    void whenAuditInfrastructureFails_then503AndZeroRows() throws Exception {
        jdbcTemplate.execute("ALTER TABLE acl_audit_event RENAME TO acl_audit_event_unavailable");
        try {
            String body = mockMvc.perform(put(folderPath()).header("Authorization", admin())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload(key(), null,
                                    userPermissionsGrant("READ", "WRITE", "DELETE", "MANAGE"))))
                    .andExpect(status().isServiceUnavailable())
                    .andReturn().getResponse().getContentAsString();

            assertThat(body).as("503 must not disclose the resource, the tenant or the cause")
                    .doesNotContain(FIXTURE_FOLDER.toString())
                    .doesNotContain(FIXTURE_COMPANY.toString())
                    .doesNotContain("Exception")
                    .doesNotContain("org.springframework")
                    .doesNotContain("SQL");
        } finally {
            jdbcTemplate.execute("ALTER TABLE acl_audit_event_unavailable RENAME TO acl_audit_event");
        }

        assertThat(grantCount("FOLDER", FIXTURE_FOLDER)).isZero();
    }

    // ---------------------------------------------------------------- anti-PII

    @Test
    @DisplayName("anti-PII: no other tenant uuid, no folder path, no stack trace, no entity dump")
    void whenSuccessResponse_thenNoCrossTenantIdentifierNorPathNorStackTrace() throws Exception {
        String body = mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), true, userPermissionsGrant("READ", "WRITE", "DELETE", "MANAGE"),
                                everyoneGrant())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .doesNotContain(COMPANY_B.toString())
                .doesNotContain(ADMIN_MB.toString())
                .doesNotContain(ADMIN_USER_B.toString())
                .doesNotContain("/" + FIXTURE_ROOT + "/")
                .doesNotContain("node_grant")
                .doesNotContain("acl_audit")
                .doesNotContain("Exception")
                .doesNotContain("companyId\":\"")
                .doesNotContain("resourcePath");
    }

    @Test
    @DisplayName("406 is never an ACL answer")
    void whenAclFailure_thenNever406() throws Exception {
        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"" + key() + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), true,
                                "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"WRITE\"]}")))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(put(folderPath()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), null, everyoneGrant())))
                .andExpect(status().isUnprocessableEntity());
    }
}
