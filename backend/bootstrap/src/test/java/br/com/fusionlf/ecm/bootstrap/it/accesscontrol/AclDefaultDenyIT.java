package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.impl.config.AclReadinessHealthIndicator;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@TestPropertySource(properties = "atlas.acl.enforcement.enabled=true")
class AclDefaultDenyIT extends AbstractIT {

    @Autowired
    private AclReadinessHealthIndicator readinessHealthIndicator;

    @Autowired
    private HealthEndpoint healthEndpoint;

    @Test
    @DisplayName("whenAclEnforcementIsTrue_thenReadinessIsUpAndHealthDoesNotExposeSecrets")
    void whenAclEnforcementIsTrue_thenReadinessIsUpAndHealthDoesNotExposeSecrets() {
        assertThat(readinessHealthIndicator.health().getStatus().getCode()).isEqualTo("UP");
        assertThat(healthEndpoint.healthForPath("readiness").getStatus().getCode()).isEqualTo("UP");
        assertThat(readinessHealthIndicator.health().getDetails().toString())
                .doesNotContain("password", "token", "secret");
    }
}
