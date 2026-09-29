package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.impl.config.AclReadinessHealthIndicator;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B8.1 / SEC-20 - disabling the enforcement flag fails closed, it never opens access.
 *
 * <p>RF-SEC-20 requires a fresh boot, {@code atlas.acl.enforcement.enabled=false} and a
 * catalogue/repository failure to all fail closed. This class is the integration half of that
 * requirement with the flag bound to {@code false}: the whole content and ACL surface answers
 * {@code 503} and the readiness probe is DOWN, instead of the unfiltered success the flag would
 * produce if the gate were bypassed.</p>
 */
@TestPropertySource(properties = "atlas.acl.enforcement.enabled=false")
class AclEnforcementDisabledFailClosedIT extends AbstractIT {

    @Autowired
    private AclReadinessHealthIndicator readinessHealthIndicator;

    /**
     * B8.1 review (Y-4): canary of the flag under test. Without it, this class would silently stop
     * proving anything the moment {@code @TestPropertySource} stopped taking effect (a renamed
     * property, a moved profile, a context-cache collision) - and it would keep passing because
     * {@code enabled=true} also fails nothing here. The assertion is a hard precondition of every
     * test in the class.
     */
    @Value("${atlas.acl.enforcement.enabled}")
    private boolean enforcementEnabled;

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    /**
     * The shared fixture asserts its own state through {@code AclGate}, which is exactly the
     * component that must fail closed here, so this class seeds the same rows with
     * {@link #seedAclFixtureRows()} - the rows-only helper extracted from
     * {@code AbstractIT#seedSecureAclFixture} in B8.1 (Y-4), which performs no gate-level check -
     * and asserts them through the database only.
     */
    @BeforeEach
    void seed() {
        assertThat(enforcementEnabled)
                .as("SEC-20 canary: the enforcement flag under test must be bound and false")
                .isFalse();
        resetDatabase();
        seedAclFixtureRows();
        grantRootManageOnly(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP);

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM node_grant WHERE company_id = ?",
                Integer.class, FIXTURE_COMPANY)).isOne();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM node_grant WHERE subject_everyone = TRUE",
                Integer.class)).isZero();
    }

    @Test
    @DisplayName("SEC-20: with the flag false the readiness probe is DOWN")
    void whenEnforcementDisabled_thenReadinessIsDown() {
        assertThat(readinessHealthIndicator.health().getStatus().getCode()).isEqualTo("DOWN");
        assertThat(readinessHealthIndicator.isReady()).isFalse();
    }

    @Test
    @DisplayName("SEC-20: with the flag false the content routes answer 503, never 200")
    void whenEnforcementDisabled_thenContentRoutesAre503() throws Exception {
        String bearer = bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY,
                FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");

        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT).header("Authorization", bearer))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT + "/content").header("Authorization", bearer))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/internal/folders/tree").header("Authorization", bearer))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER + "/children").header("Authorization", bearer))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    @DisplayName("SEC-20: with the flag false the ACL write routes answer 503 and persist nothing")
    void whenEnforcementDisabled_thenPermissionWritesAre503AndZeroGrant() throws Exception {
        mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", admin())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"fail-closed:" + UUID.randomUUID()
                                + "\",\"confirmPublicExposure\":true,\"grants\":[{\"subjectType\":\"USER\","
                                + "\"subjectUserId\":\"" + FIXTURE_MEMBER_MEMBERSHIP
                                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}]}"))
                .andExpect(status().isServiceUnavailable());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ?", Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER)).isZero();
    }

    @Test
    @DisplayName("SEC-20: with the flag false the gate itself fails closed on every operation")
    void whenEnforcementDisabled_thenGateFailsClosed() {
        NodeSubject subject = new NodeSubject(FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, List.of());

        assertThatThrownBy(() -> aclGate.load(subject, ResourceType.FOLDER, FIXTURE_ROOT, List.of()))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
        assertThatThrownBy(() -> aclGate.require(subject, ResourceType.FOLDER, FIXTURE_ROOT, List.of(),
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.READ))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
        assertThatThrownBy(() -> aclGate.resolvePage(subject, ResourceType.FOLDER, List.of(), java.util.Map.of()))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
    }

    @Test
    @DisplayName("SEC-20: the 503 body stays generic and leaks no configuration state")
    void whenEnforcementDisabled_then503BodyIsGeneric() throws Exception {
        String body = mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT)
                        .header("Authorization", bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY,
                                FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").exists())
                .andReturn().getResponse().getContentAsString();

        // The flag name itself is configuration state and must not reach the caller; the fixture
        // UUIDs are checked through the shared helper (B8.1 review, Y-5 / C-2c).
        assertThat(body).doesNotContain("enforcement").doesNotContain("atlas.acl");
        DeniedProjectionAssert.assertDeniedBodyIsClean(body,
                FIXTURE_DRAFT.toString(), FIXTURE_COMPANY.toString(),
                FIXTURE_ROOT.toString(), FIXTURE_FOLDER.toString(),
                FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
    }
}
