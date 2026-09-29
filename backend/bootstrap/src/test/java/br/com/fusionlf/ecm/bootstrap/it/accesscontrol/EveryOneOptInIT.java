package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B8.1 / SEC-06 - EVERYONE is opt-in and never implicit.
 *
 * <p>RF-SEC-06 requires an explicit {@code confirmPublicExposure=true} on a canonical PUT, a
 * structured warning on the success response, and a {@code 422} with zero persistence when the
 * confirmation is missing, null or false. No seeder, root bootstrap or migration may create an
 * EVERYONE grant implicitly.</p>
 */
class EveryOneOptInIT extends AbstractIT {

    private static final String KEY = "everyone-opt-in:";

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
    }

    @Test
    @DisplayName("SEC-06: the opt-in is refused by default, with zero grant and no implicit exposure")
    void whenConfirmationIsMissing_then422AndZeroEveryoneGrant() throws Exception {
        mockMvc.perform(put(folderPermissions()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), null, manageGrant(), everyoneGrant())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("EVERYONE_CONFIRMATION_REQUIRED"));

        assertThat(everyoneRows()).isZero();
        assertThat(grantsOfFolder()).isZero();
    }

    @Test
    @DisplayName("SEC-06: confirmPublicExposure=false is refused exactly like the absent flag")
    void whenConfirmationIsFalse_then422AndZeroEveryoneGrant() throws Exception {
        mockMvc.perform(put(folderPermissions()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), Boolean.FALSE, manageGrant(), everyoneGrant())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("EVERYONE_CONFIRMATION_REQUIRED"));

        assertThat(everyoneRows()).isZero();
    }

    @Test
    @DisplayName("SEC-06: the explicit opt-in succeeds, warns and is really effective")
    void whenConfirmed_then200WithWarningAndEffectiveGrant() throws Exception {
        String body = mockMvc.perform(put(folderPermissions()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), Boolean.TRUE, manageGrant(), everyoneGrant())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings.length()").value(1))
                .andExpect(jsonPath("$.warnings[0].code").value("EVERYONE_PUBLIC_EXPOSURE"))
                .andExpect(jsonPath("$.warnings[0].subjectType").value("EVERYONE"))
                .andReturn().getResponse().getContentAsString();

        // B8.1 review (G-1): the old assertion was `doesNotContain("subjectUserId\":\"")`, which
        // only fired on a subject serialized as an *empty* string - a near-empty proof. The
        // exposure warning is scoped now: a public-exposure warning must name the exposure and
        // nothing else, so the `warnings` entry is asserted key by key instead of the whole body
        // (the `grants` array legitimately carries subject ids - it is the ACL admin projection).
        assertThat(body).doesNotContain("@example.invalid");
        assertThat(warningsOf(body))
                .as("the exposure warning must carry the code and the subject type only")
                .doesNotContain(FIXTURE_MEMBER_MEMBERSHIP.toString())
                .doesNotContain(FIXTURE_ADMIN_MEMBERSHIP.toString())
                .doesNotContain(FIXTURE_GROUP.toString())
                .doesNotContain("subjectUserId")
                .doesNotContain("subjectGroupId");
        assertThat(everyoneRows()).isOne();

        // A member with no grant of its own now resolves READ on the folder, which proves the
        // confirmed exposure is real and not only an audit row. The listing route still needs
        // MANAGE, so the proof is read through the gate instead of through the ACL admin route.
        assertThat(aclGate.load(
                new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of()),
                ResourceType.FOLDER, FIXTURE_FOLDER, List.of(new PathNode(FIXTURE_ROOT, 0, false)))
                .level()).isEqualTo(PermissionLevel.READ);
    }

    @Test
    @DisplayName("SEC-06: a payload without EVERYONE never carries the exposure warning")
    void whenNoEveryoneRequested_thenNoWarning() throws Exception {
        mockMvc.perform(put(folderPermissions()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), Boolean.TRUE, manageGrant())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings.length()").value(0));

        assertThat(everyoneRows()).isZero();
    }

    @Test
    @DisplayName("SEC-06: the shape of the payload dominates the confirmation rule")
    void whenIsolatedCapabilityWithoutConfirmation_thenShapeCodeWins() throws Exception {
        mockMvc.perform(put(folderPermissions()).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), null,
                                "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"WRITE\"]}")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACL_LEVEL_NOT_CUMULATIVE"));

        assertThat(everyoneRows()).isZero();
    }

    /**
     * B8.1 review (Y-6): renamed. The previous name ({@code whenFreshSecureFixtureIsSeeded...})
     * described the act of seeding, while the property under test is that no seeder, migration or
     * bootstrap produced an EVERYONE row. The assertions now match the name: zero EVERYONE row in
     * the whole table, and zero implicit-provenance row ({@code ROOT_SEEDER} / {@code LEGACY_SEED}).
     */
    @Test
    @DisplayName("SEC-06: no seeder, migration or bootstrap ever creates an EVERYONE grant")
    void whenNoSeederNorMigrationCreatedEveryoneGrant_thenNoEveryoneRowExists() {
        assertThat(everyoneRows()).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE subject_everyone = TRUE", Integer.class)).isZero();
        // No implicit seeder exposure either: the fresh fixture carries no ROOT_SEEDER or
        // LEGACY_SEED provenance, only the explicit rows the fixture itself wrote.
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE grant_origin IN ('ROOT_SEEDER', 'LEGACY_SEED')",
                Integer.class)).isZero();
    }

    /** The raw {@code warnings} array of a response body, as a string, for a scoped assertion. */
    private String warningsOf(String body) {
        int start = body.indexOf("\"warnings\"");
        return start < 0 ? "" : body.substring(start);
    }

    private String folderPermissions() {
        return "/internal/folders/" + FIXTURE_FOLDER + "/permissions";
    }

    private int everyoneRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
        return count == null ? 0 : count;
    }

    private int grantsOfFolder() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ?",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
        return count == null ? 0 : count;
    }

    private String manageGrant() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_ADMIN_MEMBERSHIP
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String everyoneGrant() {
        return "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}";
    }

    private String payload(String idempotencyKey, Boolean confirm, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\""
                + (confirm == null ? "" : ",\"confirmPublicExposure\":" + confirm)
                + ",\"grants\":[" + String.join(",", grants) + "]}";
    }
}
