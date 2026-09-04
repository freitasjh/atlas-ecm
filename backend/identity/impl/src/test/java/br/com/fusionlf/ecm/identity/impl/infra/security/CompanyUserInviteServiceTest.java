package br.com.fusionlf.ecm.identity.impl.infra.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CompanyUserInviteServiceTest {

    private final CompanyUserInviteService service = new CompanyUserInviteService();

    @Test
    void whenGenerate_thenRaw64HexAndHash64Hex() {
        CompanyUserInviteService.InviteToken token = service.generate();

        assertThat(token.getRawToken()).matches("^[a-f0-9]{64}$");
        assertThat(token.getHash()).matches("^[a-f0-9]{64}$");
        assertThat(token.getExpiresAt()).isAfter(java.time.LocalDateTime.now().plusHours(71));
    }

    @Test
    void whenHash_thenDeterministic() {
        String raw = "a".repeat(64);

        assertThat(service.hash(raw)).isEqualTo(service.hash(raw));
    }

    @Test
    void whenHashBlank_thenThrow() {
        assertThatThrownBy(() -> service.hash(" "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenIsExpired_thenTrueForPast() {
        assertThat(service.isExpired(java.time.LocalDateTime.now().minusMinutes(1))).isTrue();
        assertThat(service.isExpired(java.time.LocalDateTime.now().plusHours(1))).isFalse();
        assertThat(service.isExpired(null)).isTrue();
    }

    @Test
    void whenGenerateTwice_thenDifferentTokens() {
        String first = service.generate().getRawToken();
        String second = service.generate().getRawToken();

        assertThat(first).isNotEqualTo(second);
    }
}
