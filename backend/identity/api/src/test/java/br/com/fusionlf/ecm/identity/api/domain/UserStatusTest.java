package br.com.fusionlf.ecm.identity.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Value pin for {@link UserStatus} (C-11 / ADR-002 / LG-001): the enum has
 * exactly four constants, in the frozen order ACTIVE, INVITED, BLOCKED_GLOBAL,
 * ERASED. The CHECK-constraint proof is LgpdErasureIT (a later task), NOT this
 * pin — SchemaAlignmentTest does not cover the enum or the constraint (SPEC §9, D-I).
 */
class UserStatusTest {

    @Test
    @DisplayName("UserStatus is exactly ACTIVE, INVITED, BLOCKED_GLOBAL, ERASED")
    void whenUserStatusInspected_thenFrozenValues() {
        assertThat(UserStatus.values()).containsExactly(
                UserStatus.ACTIVE,
                UserStatus.INVITED,
                UserStatus.BLOCKED_GLOBAL,
                UserStatus.ERASED);
    }
}
