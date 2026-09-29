package br.com.fusionlf.ecm.accesscontrol.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AclCapabilitiesTest {

    @Test
    @DisplayName("whenReadAndWrite_thenLevelIsDerivedFromTheHighestCapability")
    void whenReadAndWrite_thenLevelIsDerivedFromTheHighestCapability() {
        AclCapabilities capabilities = AclCapabilities.of(Set.of(PermissionLevel.READ, PermissionLevel.WRITE));

        assertThat(capabilities.level()).isEqualTo(PermissionLevel.WRITE);
        assertThat(capabilities.names()).containsExactly("READ", "WRITE");
        assertThat(capabilities.isCumulative()).isTrue();
    }

    @Test
    @DisplayName("whenCapabilityOrderIsInverted_thenCanonicalOrderIsPreserved")
    void whenCapabilityOrderIsInverted_thenCanonicalOrderIsPreserved() {
        AclCapabilities inverted = AclCapabilities.of(List.of(PermissionLevel.MANAGE, PermissionLevel.READ,
                PermissionLevel.WRITE, PermissionLevel.DELETE));

        assertThat(inverted.names()).containsExactly("READ", "WRITE", "DELETE", "MANAGE");
        assertThat(inverted).isEqualTo(AclCapabilities.upTo(PermissionLevel.MANAGE));
    }

    @Test
    @DisplayName("whenUpperCapabilityIsIsolated_thenNotCumulative")
    void whenUpperCapabilityIsIsolated_thenNotCumulative() {
        assertThat(AclCapabilities.of(Set.of(PermissionLevel.WRITE)).isCumulative()).isFalse();
        assertThat(AclCapabilities.of(Set.of(PermissionLevel.DELETE)).isCumulative()).isFalse();
        assertThat(AclCapabilities.of(Set.of(PermissionLevel.READ, PermissionLevel.DELETE)).isCumulative()).isFalse();
    }

    @Test
    @DisplayName("whenLevelIsExpanded_thenEveryLowerCapabilityIsImplied")
    void whenLevelIsExpanded_thenEveryLowerCapabilityIsImplied() {
        assertThat(AclCapabilities.upTo(PermissionLevel.WRITE).names()).containsExactly("READ", "WRITE");
        assertThat(AclCapabilities.upTo(PermissionLevel.DELETE).names())
                .containsExactly("READ", "WRITE", "DELETE");
        assertThat(AclCapabilities.upTo(PermissionLevel.MANAGE).isCumulative()).isTrue();
        assertThat(AclCapabilities.upTo(PermissionLevel.READ).level()).isEqualTo(PermissionLevel.READ);
    }

    @Test
    @DisplayName("whenCollectionIsNullEmptyOrHoldsNull_thenCapabilitiesAreEmpty")
    void whenCollectionIsNullEmptyOrHoldsNull_thenCapabilitiesAreEmpty() {
        assertThat(AclCapabilities.of(null).isEmpty()).isTrue();
        assertThat(AclCapabilities.of(List.of()).isEmpty()).isTrue();
        assertThat(AclCapabilities.of(java.util.Arrays.asList(PermissionLevel.READ, null)).isEmpty()).isTrue();
        assertThat(AclCapabilities.upTo(null).isEmpty()).isTrue();
        assertThat(AclCapabilities.none().level()).isNull();
        assertThat(AclCapabilities.none().isCumulative()).isTrue();
    }
}
