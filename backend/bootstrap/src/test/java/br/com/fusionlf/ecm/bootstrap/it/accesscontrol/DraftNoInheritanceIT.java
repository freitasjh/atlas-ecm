package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DraftNoInheritanceIT extends AbstractIT {

    @BeforeEach
    void seedDraft() {
        seedSecureAclFixture();
    }

    @Test
    void whenDraftReadComesOnlyFromFolder_thenDetailAndVersionAre404() throws Exception {
        removeDirectDraftGrant();
        grantFolderPermission(PermissionLevel.READ);
        String member = bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY,
                FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");

        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT).header("Authorization", member))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT + "/versions")
                        .header("Authorization", member))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT + "/content")
                        .header("Authorization", member))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }

    @Test
    void whenDraftReadComesOnlyFromFolder_thenFilterOmitsDraft() throws Exception {
        removeDirectDraftGrant();
        grantFolderPermission(PermissionLevel.READ);
        String member = bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY,
                FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");

        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void whenDraftHasDirectRead_thenDetailIs200() throws Exception {
        String member = bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY,
                FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");

        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT).header("Authorization", member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(FIXTURE_DRAFT.toString()));
    }

    private void removeDirectDraftGrant() {
        jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ? AND resource_type = 'DOCUMENT' "
                        + "AND resource_id = ? AND subject_user_id = ?",
                FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP);
    }

    private void grantFolderPermission(br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel level) {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_user_id, level) "
                        + "VALUES (?, 'FOLDER', ?, ?, ?)",
                FIXTURE_COMPANY, FIXTURE_FOLDER, FIXTURE_MEMBER_MEMBERSHIP, level.value());
    }
}
