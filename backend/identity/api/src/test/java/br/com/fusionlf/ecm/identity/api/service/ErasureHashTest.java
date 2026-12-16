package br.com.fusionlf.ecm.identity.api.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LG-002 (C-11/ADR-002, SPEC §6.3): the confirmation hash is a frozen canonical
 * string hashed with SHA-256 into lowercase 64-hex. The known-answer vector
 * below pins the exact separator/field order — any change to the canonical
 * form breaks two-admin confirmation for every already-frozen run.
 */
class ErasureHashTest {

    private static final UUID USER = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Test
    @DisplayName("canonical vector is stable and 64 lowercase hex")
    void whenCanonicalCounts_thenKnownAnswerAndShape() {
        String hash = UserErasureService.confirmationHash(USER, 5L, 3L, 4L, 2L);

        assertThat(hash).isEqualTo("2580eff61eebc5d14d5d35de910fab9257078d41ca5fa72196d03035a1926139");
        assertThat(hash).hasSize(64).matches("[0-9a-f]{64}");
    }

    @Test
    @DisplayName("same counts computed twice give the same hash")
    void whenComputedTwice_thenSameHash() {
        String first = UserErasureService.confirmationHash(USER, 5L, 3L, 4L, 2L);
        String second = UserErasureService.confirmationHash(USER, 5L, 3L, 4L, 2L);

        assertThat(second).isEqualTo(first);
    }

    @Test
    @DisplayName("hash is sensitive to every canonical field")
    void whenAnyFieldChanges_thenHashChanges() {
        String baseline = UserErasureService.confirmationHash(USER, 5L, 3L, 4L, 2L);

        assertThat(UserErasureService.confirmationHash(
                UUID.fromString("22222222-2222-2222-2222-222222222222"), 5L, 3L, 4L, 2L))
                .isNotEqualTo(baseline);
        assertThat(UserErasureService.confirmationHash(USER, 6L, 3L, 4L, 2L)).isNotEqualTo(baseline);
        assertThat(UserErasureService.confirmationHash(USER, 5L, 4L, 4L, 2L)).isNotEqualTo(baseline);
        assertThat(UserErasureService.confirmationHash(USER, 5L, 3L, 5L, 2L)).isNotEqualTo(baseline);
        assertThat(UserErasureService.confirmationHash(USER, 5L, 3L, 4L, 3L)).isNotEqualTo(baseline);
    }
}
