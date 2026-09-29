package br.com.fusionlf.ecm.accesscontrol.impl.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class AclReadinessHealthIndicatorTest {

    @Test
    @DisplayName("whenAclEnforcementIsTrue_thenReadinessIsUp")
    void whenAclEnforcementIsTrue_thenReadinessIsUp() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("atlas.acl.enforcement.enabled", "true");
        AclReadinessHealthIndicator indicator = new AclReadinessHealthIndicator(
                enabledProperties(), environment);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
    }

    @Test
    @DisplayName("whenAclEnforcementIsFalse_thenReadinessIsDown")
    void whenAclEnforcementIsFalse_thenReadinessIsDown() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("atlas.acl.enforcement.enabled", "false");
        AclReadinessHealthIndicator indicator = new AclReadinessHealthIndicator(
                disabledProperties(), environment);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
    }

    @Test
    @DisplayName("whenAclEnforcementIsMissing_thenReadinessIsDown")
    void whenAclEnforcementIsMissing_thenReadinessIsDown() {
        MockEnvironment environment = new MockEnvironment();
        AclReadinessHealthIndicator indicator = new AclReadinessHealthIndicator(
                enabledProperties(), environment);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
    }

    @Test
    @DisplayName("whenAclEnforcementIsInvalid_thenReadinessIsDown")
    void whenAclEnforcementIsInvalid_thenReadinessIsDown() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("atlas.acl.enforcement.enabled", "not-a-boolean");
        AclReadinessHealthIndicator indicator = new AclReadinessHealthIndicator(
                enabledProperties(), environment);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
    }

    @Test
    @DisplayName("whenConfigurationSourcesDiverge_thenReadinessIsDownWithoutExposingValues")
    void whenConfigurationSourcesDiverge_thenReadinessIsDownWithoutExposingValues() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("ATLAS_ACL_ENFORCEMENT_ENABLED", "false")
                .withProperty("atlas.acl.enforcement.enabled", "true")
                .withProperty("spring.datasource.password", "secret-value")
                .withProperty("customer.email", "person@example.invalid");
        AclReadinessHealthIndicator indicator = new AclReadinessHealthIndicator(
                enabledProperties(), environment);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails().toString())
                .doesNotContain("secret-value", "person@example.invalid");
    }

    private AclEnforcementProperties enabledProperties() {
        AclEnforcementProperties properties = new AclEnforcementProperties();
        properties.setEnabled(true);
        return properties;
    }

    private AclEnforcementProperties disabledProperties() {
        AclEnforcementProperties properties = new AclEnforcementProperties();
        properties.setEnabled(false);
        return properties;
    }
}
