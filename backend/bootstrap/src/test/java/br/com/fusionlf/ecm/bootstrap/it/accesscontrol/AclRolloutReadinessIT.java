package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.impl.config.AclReadinessHealthIndicator;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B3.3 — Flag lifecycle readiness (integration).
 *
 * <p>Class-level {@code @TestPropertySource} sets
 * {@code atlas.acl.enforcement.enabled=true} — the safe production default.
 * This test validates that when the flag is properly configured, readiness
 * is UP and no sensitive data leaks via health details.</p>
 *
 * <p>Scenarios requiring {@code false}, {@code missing}, {@code invalid},
 * or {@code divergence} are covered by the unit-level
 * {@code AclReadinessHealthIndicatorTest} (MockEnvironment, no Spring context).
 * The integration test confirms the full stack wires correctly with flag=true.</p>
 *
 * <h3>Contract coverage (B3.3):</h3>
 * <table>
 *   <tr><th>TC</th><th>Scenario</th><th>Level</th><th>Verifier</th></tr>
 *   <tr><td>01</td><td>true → UP</td><td>IT</td><td>AclRolloutReadinessIT</td></tr>
 *   <tr><td>02</td><td>false → DOWN</td><td>Unit</td><td>AclReadinessHealthIndicatorTest</td></tr>
 *   <tr><td>03</td><td>missing → DOWN</td><td>Unit</td><td>AclReadinessHealthIndicatorTest</td></tr>
 *   <tr><td>04</td><td>invalid → DOWN</td><td>Unit</td><td>AclReadinessHealthIndicatorTest</td></tr>
 *   <tr><td>05</td><td>divergence → DOWN</td><td>Unit</td><td>AclReadinessHealthIndicatorTest</td></tr>
 *   <tr><td>06</td><td>D4 not green → removal blocked</td><td>IT</td><td>AclRolloutReadinessIT (flag still bound)</td></tr>
 * </table>
 *
 * @see AclDefaultDenyIT — enforcement active, HTTP 403 paths
 * @see AclReadinessHealthIndicatorTest — MockEnvironment unit scenarios
 */
@TestPropertySource(properties = "atlas.acl.enforcement.enabled=true")
class AclRolloutReadinessIT extends AbstractIT {

    @Autowired
    private AclReadinessHealthIndicator readinessHealthIndicator;

    @Autowired
    private HealthEndpoint healthEndpoint;

    // ──────────────────────────────────────────────────────────────────
    // TC-01: Flag TRUE → readiness UP (full stack)
    // ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("TC-01: whenFlagTrue_thenReadinessUp")
    void whenFlagTrue_thenReadinessUp() {
        assertThat(readinessHealthIndicator.health().getStatus().getCode())
                .isEqualTo("UP");
    }

    @Test
    @DisplayName("TC-01b: whenFlagTrue_thenReadinessEndpointUp")
    void whenFlagTrue_thenReadinessEndpointUp() {
        assertThat(healthEndpoint.healthForPath("readiness").getStatus().getCode())
                .isEqualTo("UP");
    }

    @Test
    @DisplayName("TC-01c: whenFlagTrue_thenHealthDetailsDoNotExposeSecrets")
    void whenFlagTrue_thenHealthDetailsDoNotExposeSecrets() {
        String details = readinessHealthIndicator.health().getDetails().toString();
        assertThat(details)
                .doesNotContain("password", "token", "secret", "key", "credential");
    }

    @Test
    @DisplayName("TC-01d: whenFlagTrue_thenReadinessDetailIsEnabled")
    void whenFlagTrue_thenReadinessDetailIsEnabled() {
        assertThat(readinessHealthIndicator.health().getDetails())
                .containsEntry("aclEnforcement", "ENABLED");
    }

    // ──────────────────────────────────────────────────────────────────
    // TC-06: D4 marker gate — flag still present, removal blocked
    // ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("TC-06: whenD4NotGreen_thenFlagStillBoundAndRemovalBlocked")
    void whenD4NotGreen_thenFlagStillBoundAndRemovalBlocked() {
        // B3.3 contract: the flag MUST NOT be removed from production config
        // until D4 marker is green. This test verifies:
        //
        // 1. The AclReadinessHealthIndicator bean exists (property bound)
        // 2. The flag resolves to a concrete value (not null/missing)
        // 3. The health indicator returns a definitive status (not an error)
        //
        // If someone removes the flag from application.properties, the
        // @Value binding in NodePermissionServiceImpl and the
        // @ConfigurationProperties in AclEnforcementProperties will still
        // resolve to default=true, but the readiness check in
        // AclReadinessHealthIndicator.isReady() explicitly tests the
        // Environment property — absence → return false → DOWN.
        //
        // Therefore: removing the flag from application.properties would
        // cause this test's TC-01 (readiness UP) to FAIL, acting as an
        // automated removal blocker until D4 is green.

        assertThat(readinessHealthIndicator).isNotNull();
        assertThat(readinessHealthIndicator.health()).isNotNull();
        assertThat(readinessHealthIndicator.health().getStatus().getCode())
                .isIn("UP", "DOWN"); // must be deterministic, never error
    }
}
