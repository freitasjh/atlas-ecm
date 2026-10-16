package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-09/BE-10/BE-11/BE-13 (ADR-022 rev.3, C3/C4/C5) — the personal-area vetoes, end to end.
 *
 * <p>The personal folder is exclusive to its owner: no grant to a third party, a group or
 * {@code EVERYONE} is accepted ({@code 403}); the owner's own grant is the identity case; a third
 * party gets the anti-oracle {@code 404}; inheritance cannot be reopened ({@code 422}); the owner's
 * only MANAGE cannot be removed ({@code 409}); and the folder is immutable — rename/delete/move are
 * refused ({@code 422}), while a corporate folder still shares normally.</p>
 */
class PersonalFolderVetoIT extends AbstractIT {

    private static final UUID PERSONAL_FOLDER = UUID.fromString("b0000000-0000-4000-8000-000000000071");

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    /**
     * A third party that clears the L1 {@code FOLDER_WRITE} guard but has no {@code MANAGE} on the
     * personal folder: the ACL must answer the anti-oracle {@code 404}, not a disclosure.
     */
    private String thirdPartyAdmin() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        seedPersonalFolder();
    }

    @Test
    @DisplayName("C4: the owner cannot share with another user -> 403 PERSONAL_FOLDER_NOT_SHAREABLE")
    void whenOwnerSharesWithAUser_then403() throws Exception {
        mockMvc.perform(put(permissionsEndpoint(PERSONAL_FOLDER))
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY(), userGrant(FIXTURE_MEMBER_MEMBERSHIP))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PERSONAL_FOLDER_NOT_SHAREABLE"));

        assertThat(grantCount(PERSONAL_FOLDER)).isOne();
    }

    @Test
    @DisplayName("C4: the owner cannot share with a group -> 403")
    void whenOwnerSharesWithAGroup_then403() throws Exception {
        mockMvc.perform(put(permissionsEndpoint(PERSONAL_FOLDER))
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY(), groupGrant(FIXTURE_GROUP))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PERSONAL_FOLDER_NOT_SHAREABLE"));
    }

    @Test
    @DisplayName("C4: the owner cannot expose the area to EVERYONE -> 403")
    void whenOwnerSharesWithEveryone_then403() throws Exception {
        mockMvc.perform(put(permissionsEndpoint(PERSONAL_FOLDER))
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY(), everyoneGrant())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PERSONAL_FOLDER_NOT_SHAREABLE"));
    }

    @Test
    @DisplayName("C4/C6: a third party gets the anti-oracle 404")
    void whenThirdPartyWritesOnThePersonalFolder_then404() throws Exception {
        mockMvc.perform(put(permissionsEndpoint(PERSONAL_FOLDER))
                        .header("Authorization", thirdPartyAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY(), userGrant(FIXTURE_MEMBER_MEMBERSHIP))))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("F-03: reopening the personal-area inheritance -> 422 PERSONAL_FOLDER_INHERITANCE_FORBIDDEN")
    void whenOwnerReopensInheritance_then422() throws Exception {
        mockMvc.perform(put("/internal/folders/" + PERSONAL_FOLDER + "/permissions/inheritance")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inherit\":true}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PERSONAL_FOLDER_INHERITANCE_FORBIDDEN"));
    }

    @Test
    @DisplayName("BE-11: removing the owner's only MANAGE -> 409")
    void whenOwnerRemovesOwnManage_then409() throws Exception {
        mockMvc.perform(delete(permissionsEndpoint(PERSONAL_FOLDER) + "/" + ownerGrantId())
                        .header("Authorization", admin())
                        .header("Idempotency-Key", KEY()))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("BE-13: rename/delete/move of the personal folder -> 422")
    void whenThePersonalFolderIsMutated_then422() throws Exception {
        mockMvc.perform(put("/internal/folders/" + PERSONAL_FOLDER)
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Outro Nome\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("PERSONAL_FOLDER_IMMUTABLE"));

        mockMvc.perform(delete("/internal/folders/" + PERSONAL_FOLDER + "?force=true")
                        .header("Authorization", admin()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("PERSONAL_FOLDER_IMMUTABLE"));

        mockMvc.perform(post("/internal/folders/" + PERSONAL_FOLDER + "/move")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinationParentId\":\"" + FIXTURE_FOLDER + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("PERSONAL_FOLDER_MOVE_FORBIDDEN"));
    }

    @Test
    @DisplayName("non-regression: a corporate folder still shares normally -> 200")
    void whenCorporateFolderIsShared_then200() throws Exception {
        mockMvc.perform(put(permissionsEndpoint(FIXTURE_FOLDER))
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY(), userGrant(FIXTURE_MEMBER_MEMBERSHIP))))
                .andExpect(status().isOk());
    }

    private String permissionsEndpoint(UUID folderId) {
        return "/internal/folders/" + folderId + "/permissions";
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

    private UUID ownerGrantId() {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_id = ? AND subject_user_id = ?",
                UUID.class, FIXTURE_COMPANY, PERSONAL_FOLDER, FIXTURE_ADMIN_MEMBERSHIP);
    }

    private int grantCount(UUID folderId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_id = ?",
                Integer.class, FIXTURE_COMPANY, folderId);
        return count == null ? 0 : count;
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true,\"grants\":["
                + String.join(",", grants) + "]}";
    }

    private String userGrant(UUID userId) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + userId
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String groupGrant(UUID groupId) {
        return "{\"subjectType\":\"GROUP\",\"subjectGroupId\":\"" + groupId
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String everyoneGrant() {
        return "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\",\"WRITE\"]}";
    }

    private String KEY() {
        return "personal-veto:" + UUID.randomUUID();
    }
}
