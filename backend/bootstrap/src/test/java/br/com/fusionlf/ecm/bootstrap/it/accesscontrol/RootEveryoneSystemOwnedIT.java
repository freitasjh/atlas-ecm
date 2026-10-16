package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-17 / SEC-02 (ADR-024) — the tenant root's {@code EVERYONE} slot is <b>system-owned</b>.
 *
 * <p>Once the root holds the {@code ROOT_BASELINE}, a client {@code PUT} that carries an
 * {@code EVERYONE} subject would promote the baseline to a {@code MANUAL}, <em>propagant</em> grant
 * and expose the whole content tree. The write path refuses it before any other semantic decision
 * with {@code 422 ROOT_EVERYONE_IS_SYSTEM_OWNED} and mutates zero grants.</p>
 *
 * <p>This is the HTTP-level DoD of BE-17: the unit test pins the decision inside the service, this IT
 * pins the exact status and the machine code the client receives, against the real filter chain and a
 * real PostgreSQL.</p>
 */
class RootEveryoneSystemOwnedIT extends AbstractIT {

    private static final String KEY = "root-everyone-system-owned:";

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        grantRootBaseline();
    }

    @Test
    @DisplayName("BE-17: a client EVERYONE on a root that holds the baseline is 422 ROOT_EVERYONE_IS_SYSTEM_OWNED")
    void whenClientEveryoneOnRootWithBaseline_then422() throws Exception {
        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), manageGrant(), everyoneGrant())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ROOT_EVERYONE_IS_SYSTEM_OWNED"));

        assertThat(systemBaselineRows())
                .as("the system baseline is untouched by the refused replace")
                .isOne();
        assertThat(manualEveryoneRows())
                .as("no MANUAL EVERYONE row may be written on the root")
                .isZero();
    }

    private void grantRootBaseline() {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')",
                FIXTURE_COMPANY, FIXTURE_ROOT);
    }

    private int systemBaselineRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE AND grant_origin = 'ROOT_BASELINE'",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT);
        return count == null ? 0 : count;
    }

    private int manualEveryoneRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE AND grant_origin = 'MANUAL'",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT);
        return count == null ? 0 : count;
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true,\"grants\":["
                + String.join(",", grants) + "]}";
    }

    private String manageGrant() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_ADMIN_MEMBERSHIP
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String everyoneGrant() {
        return "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}";
    }
}
