package br.com.fusionlf.ecm.accesscontrol.api.domain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EffectivePermissionTest {

    @Test
    void whenNullLevel_thenNoAccess() {
        EffectivePermission permission = new EffectivePermission(null, false, null);
        assertThat(permission.level()).isNull();
        assertThat(permission.hasAccess()).isFalse();
    }

    @Test
    void whenInherited_thenSourceSet() {
        UUID source = UUID.randomUUID();
        EffectivePermission permission = new EffectivePermission(PermissionLevel.READ, true, source);
        assertThat(permission.hasAccess()).isTrue();
        assertThat(permission.inherited()).isTrue();
        assertThat(permission.sourceResourceId()).isEqualTo(source);
    }

    @Test
    void whenOwnGrant_thenNotInherited() {
        UUID source = UUID.randomUUID();
        EffectivePermission permission = new EffectivePermission(PermissionLevel.MANAGE, false, source);
        assertThat(permission.hasAccess()).isTrue();
        assertThat(permission.inherited()).isFalse();
        assertThat(permission.sourceResourceId()).isEqualTo(source);
    }
}
