package br.com.fusionlf.ecm.accesscontrol.impl.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AclEnforcementPropertiesTest {

    private static final String PREFIX = "atlas.acl.enforcement";

    @Test
    @DisplayName("whenEnabledIsTrue_thenPropertiesBindAsEnabled")
    void whenEnabledIsTrue_thenPropertiesBindAsEnabled() {
        AclEnforcementProperties properties = bind("atlas.acl.enforcement.enabled", "true");

        assertThat(properties.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("whenEnabledIsMissing_thenDefaultIsEnabled")
    void whenEnabledIsMissing_thenDefaultIsEnabled() {
        AclEnforcementProperties properties = new AclEnforcementProperties();

        assertThat(properties.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("whenEnabledIsFalse_thenPropertiesBindAsDisabled")
    void whenEnabledIsFalse_thenPropertiesBindAsDisabled() {
        AclEnforcementProperties properties = bind("atlas.acl.enforcement.enabled", "false");

        assertThat(properties.isEnabled()).isFalse();
    }

    @Test
    @DisplayName("whenEnabledIsInvalid_thenBindingFails")
    void whenEnabledIsInvalid_thenBindingFails() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("atlas.acl.enforcement.enabled", "not-a-boolean");

        assertThatThrownBy(() -> Binder.get(environment)
                .bind(PREFIX, Bindable.of(AclEnforcementProperties.class))
                .get())
                .isInstanceOf(RuntimeException.class);
    }

    private AclEnforcementProperties bind(String key, String value) {
        MockEnvironment environment = new MockEnvironment().withProperty(key, value);
        return Binder.get(environment)
                .bind(PREFIX, Bindable.of(AclEnforcementProperties.class))
                .get();
    }
}
