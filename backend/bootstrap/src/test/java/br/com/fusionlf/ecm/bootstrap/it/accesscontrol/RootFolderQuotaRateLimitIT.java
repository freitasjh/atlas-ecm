package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.document.impl.service.RootFolderCreationGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-20 / SEC-07 (ADR-024) — quota and rate limit on creating a first-level folder in the
 * collaborative root ({@code POST /internal/folders} with {@code parentId = null}).
 *
 * <p>The admin fixture is used: the endpoint carries {@code @HasPermission("FOLDER_WRITE")}, and the
 * permission catalog grants member write under the product default (stage B).
 * The guard itself is subject-agnostic — it applies to any caller with WRITE on the root — so the
 * HTTP contract is exercised with a subject that can reach the endpoint. Under the default the
 * member is a new caller of the same guard; the member path has no dedicated IT in this wave.</p>
 */
class RootFolderQuotaRateLimitIT extends AbstractIT {

    @Autowired
    private RootFolderCreationGuard rootFolderCreationGuard;

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        grantRootBaseline();
        rootFolderCreationGuard.reset();
    }

    @Test
    @DisplayName("BE-20: creation is admitted up to the per-minute cap and refused (429) above it")
    void whenCreationRateExceedsTheCap_then429() throws Exception {
        for (int i = 0; i < RootFolderCreationGuard.MAX_CREATIONS_PER_MINUTE; i++) {
            mockMvc.perform(post("/internal/folders").header("Authorization", admin())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("Rate " + i, null)))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/internal/folders").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Rate overflow", null)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
    }

    @Test
    @DisplayName("BE-20: a member at the 50-folder cap is refused (429 ROOT_FOLDER_QUOTA_EXCEEDED)")
    void whenMemberAtCap_then429QuotaExceeded() throws Exception {
        seedRootFolders(50, FIXTURE_ADMIN_USER);

        mockMvc.perform(post("/internal/folders").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("One too many", null)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ROOT_FOLDER_QUOTA_EXCEEDED"));
    }

    @Test
    @DisplayName("BE-20: the tenant-wide cap is refused (429 ROOT_FOLDER_QUOTA_EXCEEDED)")
    void whenTenantAtCap_then429QuotaExceeded() throws Exception {
        seedRootFolders(RootFolderCreationGuard.MAX_ROOT_FOLDERS_PER_TENANT, FIXTURE_MEMBER_USER);

        mockMvc.perform(post("/internal/folders").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Tenant overflow", null)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ROOT_FOLDER_QUOTA_EXCEEDED"));
    }

    private void grantRootBaseline() {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')",
                FIXTURE_COMPANY, FIXTURE_ROOT);
    }

    private void seedRootFolders(int count, java.util.UUID createdBy) {
        jdbcTemplate.update("INSERT INTO folders "
                        + "(company_id, parent_id, code, name, path, depth, created_by) "
                        + "SELECT ?, ?, 'CUSTOM', 'Seed ' || g, '/' || ? || '/seed' || g || '/', 1, ? "
                        + "FROM generate_series(1, ?) g",
                FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ROOT, createdBy, count);
    }

    private String body(String name, java.util.UUID parentId) {
        return "{\"name\":\"" + name + "\"" + (parentId == null ? "" : ",\"parentId\":\"" + parentId + "\"") + "}";
    }
}
