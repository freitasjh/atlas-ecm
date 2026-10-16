package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RF-01 / C7 (ADR-024) — a <b>member</b> with the root baseline creates a first-level folder.
 *
 * <p>The {@code RootFolderQuotaRateLimitIT} exercises the create contract with the admin fixture
 * because the L1 catalog gates member write behind {@code atlas.acl.l1.stage}. This IT opens that
 * gate for its own context ({@code stage = B}) so a real {@code COMPANY_MEMBER} reaches the endpoint
 * and its node {@code WRITE} comes <b>only</b> from the root baseline — the very property ADR-024
 * grants. The create answers {@code 201} and the creator receives {@code MANAGE} on the folder it
 * created (C7).</p>
 */
@TestPropertySource(properties = "atlas.acl.l1.stage=B")
class RootMemberFolderCreationIT extends AbstractIT {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        grantRootBaseline();
    }

    @Test
    @DisplayName("RF-01/C7: a member with the root baseline creates a first-level folder -> 201 and gets MANAGE")
    void whenMemberCreatesInRoot_then201AndCreatorManage() throws Exception {
        MvcResult result = mockMvc.perform(post("/internal/folders")
                        .header("Authorization", member())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Minha pasta\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").value(FIXTURE_ROOT.toString()))
                .andExpect(jsonPath("$.depth").value(1))
                .andReturn();

        UUID createdId = UUID.fromString(
                MAPPER.readTree(result.getResponse().getContentAsString()).get("id").asText());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT parent_id FROM folders WHERE id = ?", UUID.class, createdId))
                .as("the folder is created directly in the root")
                .isEqualTo(FIXTURE_ROOT);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ? AND level = 4",
                Integer.class, FIXTURE_COMPANY, createdId, FIXTURE_MEMBER_MEMBERSHIP))
                .as("C7: the creator receives MANAGE on the folder it created")
                .isOne();
    }

    private void grantRootBaseline() {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')",
                FIXTURE_COMPANY, FIXTURE_ROOT);
    }
}
