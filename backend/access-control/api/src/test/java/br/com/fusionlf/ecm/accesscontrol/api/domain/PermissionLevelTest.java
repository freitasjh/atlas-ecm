package br.com.fusionlf.ecm.accesscontrol.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PermissionLevelTest {

    @Test
    @DisplayName("whenCompare_thenCumulativeOrder")
    void whenCompare_thenCumulativeOrder() {
        assertThat(PermissionLevel.WRITE.isAtLeast(PermissionLevel.READ)).isTrue();
        assertThat(PermissionLevel.DELETE.isAtLeast(PermissionLevel.WRITE)).isTrue();
        assertThat(PermissionLevel.MANAGE.isAtLeast(PermissionLevel.DELETE)).isTrue();
        assertThat(PermissionLevel.MANAGE.isAtLeast(PermissionLevel.READ)).isTrue();
    }

    @Test
    @DisplayName("whenEqual_thenAtLeastItself")
    void whenEqual_thenAtLeastItself() {
        assertThat(PermissionLevel.READ.isAtLeast(PermissionLevel.READ)).isTrue();
        assertThat(PermissionLevel.MANAGE.isAtLeast(PermissionLevel.MANAGE)).isTrue();
    }

    @Test
    @DisplayName("whenRead_thenNotAtLeastWrite")
    void whenRead_thenNotAtLeastWrite() {
        assertThat(PermissionLevel.READ.isAtLeast(PermissionLevel.WRITE)).isFalse();
        assertThat(PermissionLevel.WRITE.isAtLeast(PermissionLevel.DELETE)).isFalse();
    }

    @Test
    @DisplayName("whenNullOther_thenFalse")
    void whenNullOther_thenFalse() {
        assertThat(PermissionLevel.MANAGE.isAtLeast(null)).isFalse();
    }

    @Test
    @DisplayName("whenValue_thenOneToFour")
    void whenValue_thenOneToFour() {
        assertThat(PermissionLevel.READ.value()).isEqualTo(1);
        assertThat(PermissionLevel.WRITE.value()).isEqualTo(2);
        assertThat(PermissionLevel.DELETE.value()).isEqualTo(3);
        assertThat(PermissionLevel.MANAGE.value()).isEqualTo(4);
    }

    @Test
    @DisplayName("whenFromValue_thenResolveEnum")
    void whenFromValue_thenResolveEnum() {
        assertThat(PermissionLevel.fromValue(4)).isEqualTo(PermissionLevel.MANAGE);
    }

    @Test
    @DisplayName("whenFromValueOutOfRange_thenThrow")
    void whenFromValueOutOfRange_thenThrow() {
        assertThatThrownBy(() -> PermissionLevel.fromValue(5))
                .isInstanceOf(br.com.fusionlf.ecm.commons.api.exceptions.DomainException.class);
    }
}
