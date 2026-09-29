package br.com.fusionlf.ecm.accesscontrol.impl.config;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class AclReadinessHealthIndicator implements HealthIndicator {

    private static final String CONFIGURATION_PROPERTY = "atlas.acl.enforcement.enabled";
    private static final String ENVIRONMENT_OVERRIDE = "ATLAS_ACL_ENFORCEMENT_ENABLED";

    private final AclEnforcementProperties properties;
    private final Environment environment;

    public AclReadinessHealthIndicator(AclEnforcementProperties properties, Environment environment) {
        this.properties = properties;
        this.environment = environment;
    }

    @Override
    public Health health() {
        if (isReady()) {
            return Health.up()
                    .withDetail("aclEnforcement", "ENABLED")
                    .build();
        }

        return Health.down()
                .withDetail("aclEnforcement", "NOT_READY")
                .build();
    }

    public boolean isReady() {
        try {
            String configuredValue = environment.getProperty(CONFIGURATION_PROPERTY);
            if (!isStrictBoolean(configuredValue) || !properties.isEnabled()) {
                return false;
            }

            String environmentOverride = environment.getProperty(ENVIRONMENT_OVERRIDE);
            return environmentOverride == null
                    || isStrictBoolean(environmentOverride)
                    && Boolean.parseBoolean(environmentOverride) == properties.isEnabled();
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private boolean isStrictBoolean(String value) {
        return "true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value);
    }
}
