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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-04b / RF-10 (ADR-024, SPEC §12.8) — the immutability of the tenant root's system baseline.
 *
 * <p>The baseline is a system write; a client write can neither remove it nor reclassify it. The
 * contract is <b>asymmetric</b> and this IT pins both halves:</p>
 * <ul>
 *   <li>an explicit <b>removal</b> ({@code DELETE .../permissions/{grantId}} of the baseline) is
 *       refused with {@code 409 ROOT_BASELINE_REQUIRED};</li>
 *   <li>a <b>replace</b> ({@code PUT .../permissions}) that omits the baseline preserves it
 *       silently and answers {@code 200} — there is no {@code 409} on that path (§12.8).</li>
 * </ul>
 *
 * <p>The preservation proof is double: the row stays {@code grant_origin = 'ROOT_BASELINE'} in the
 * database <b>and</b> it stays node-local ({@code AclGate.load(member, FOLDER, child) == null}). The
 * second assertion is the one that regresses if the {@code grant_origin} predicate of the preservation
 * is ever broken: a dropped-then-reinserted baseline would come back as {@code MANUAL} and propagate
 * to the child, turning the child assertion red.</p>
 */
class RootSystemBaselineIT extends AbstractIT {

    private static final String KEY = "root-system-baseline:";

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        grantRootBaseline();
    }

    @Test
    @DisplayName("RF-10: DELETE of the root's baseline grant is 409 ROOT_BASELINE_REQUIRED")
    void whenDeleteBaseline_then409() throws Exception {
        UUID grantId = baselineGrantId();

        mockMvc.perform(delete("/internal/folders/" + FIXTURE_ROOT + "/permissions/" + grantId)
                        .header("Authorization", admin())
                        .header("Idempotency-Key", KEY + UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROOT_BASELINE_REQUIRED"));

        assertThat(baselineOrigin())
                .as("a refused removal must leave the baseline exactly where it was")
                .isEqualTo("ROOT_BASELINE");
    }

    @Test
    @DisplayName("RF-10/§12.2.4: a PUT on the root preserves the baseline and it stays node-local")
    void whenPutOnRoot_thenBaselinePreservedAndStillNodeLocal() throws Exception {
        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), manageGrant())))
                .andExpect(status().isOk());

        assertThat(baselineOrigin())
                .as("the replace must preserve the system origin, never promote it to MANUAL")
                .isEqualTo("ROOT_BASELINE");

        NodeSubject member = new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of());
        assertThat(aclGate.load(member, ResourceType.FOLDER, FIXTURE_ROOT, List.of()).level())
                .as("the preserved baseline must still make the root readable by a member")
                .isEqualTo(PermissionLevel.WRITE);
        assertThat(aclGate.load(member, ResourceType.FOLDER, FIXTURE_FOLDER,
                List.of(new PathNode(FIXTURE_ROOT, 0, false))).level())
                .as("the baseline is node-local: it must not propagate to the child")
                .isNull();
    }

    private UUID baselineGrantId() {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                UUID.class, FIXTURE_COMPANY, FIXTURE_ROOT);
    }

    private String baselineOrigin() {
        return jdbcTemplate.queryForObject(
                "SELECT grant_origin FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                String.class, FIXTURE_COMPANY, FIXTURE_ROOT);
    }

    private void grantRootBaseline() {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')",
                FIXTURE_COMPANY, FIXTURE_ROOT);
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true,\"grants\":["
                + String.join(",", grants) + "]}";
    }

    private String manageGrant() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_ADMIN_MEMBERSHIP
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }
}
