package br.com.fusionlf.ecm.identity.impl.infra.auth;

import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.service.AuthResult;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;

/**
 * C-11 / LG-005 (ADR-002 §7.3, R-02, anti-oráculo): um titular {@code ERASED} recebe exatamente a
 * mesma falha genérica de uma credencial inválida — nunca "erased". Os testes usam um hash BCrypt
 * REAL e válido: sem o gate explícito por status, a linha tombstonada autenticaria (é exatamente
 * o falso gate "hash NULL" que a SPEC proíbe invocar como prova).
 */
@ExtendWith(MockitoExtension.class)
class LocalAuthenticationProviderTest {

    private static final String RAW_PASSWORD = "Secret123";

    @Mock
    private UserRepository userRepository;

    private final BCryptPasswordEncoder realEncoder = new BCryptPasswordEncoder(4);

    private LocalAuthenticationProvider provider() {
        return new LocalAuthenticationProvider(userRepository, realEncoder);
    }

    private UserEntity user(UserStatus status, String hash) {
        UserEntity entity = new UserEntity();
        entity.setId(UUID.randomUUID());
        entity.setEmail("erased+" + UUID.randomUUID() + "@removed.invalid");
        entity.setName("[titular removido]");
        entity.setPasswordHash(hash);
        entity.setGlobalStatus(status);
        return entity;
    }

    @Test
    void whenErased_thenGenericFailureEvenWithValidPasswordHash() {
        // O gate é o STATUS, não o hash: com hash válido e senha correta, a linha ERASED
        // ainda deve falhar como credencial inválida.
        UserEntity erased = user(UserStatus.ERASED, realEncoder.encode(RAW_PASSWORD));
        doReturn(Optional.of(erased)).when(userRepository).findByEmailLower("erased@example.com");

        AuthResult result = provider().authenticate("erased@example.com", RAW_PASSWORD);

        assertThat(result.isAuthenticated()).isFalse();
        assertThat(result.getUserId()).isNull();
        assertThat(result.getUser()).isNull();
    }

    @Test
    void whenErased_thenFailureIsByteIdenticalToBadCredentials() {
        UserEntity erased = user(UserStatus.ERASED, realEncoder.encode(RAW_PASSWORD));
        doReturn(Optional.of(erased)).when(userRepository).findByEmailLower("erased@example.com");

        UserEntity active = user(UserStatus.ACTIVE, realEncoder.encode(RAW_PASSWORD));
        doReturn(Optional.of(active)).when(userRepository).findByEmailLower("active@example.com");

        AuthResult erasedResult = provider().authenticate("erased@example.com", RAW_PASSWORD);
        AuthResult badCredentials = provider().authenticate("active@example.com", "wrong-password");

        // AuthResult.failure() é o mesmo objeto lógico nos dois caminhos: nenhum campo
        // distingue "erased" de senha errada (anti-oráculo).
        assertThat(erasedResult.isAuthenticated()).isEqualTo(badCredentials.isAuthenticated()).isFalse();
        assertThat(erasedResult.getUserId()).isEqualTo(badCredentials.getUserId()).isNull();
        assertThat(erasedResult.getUser()).isEqualTo(badCredentials.getUser()).isNull();
    }

    @Test
    void whenActiveWithCorrectPassword_thenSuccessNoRegression() {
        UUID id = UUID.randomUUID();
        UserEntity active = user(UserStatus.ACTIVE, realEncoder.encode(RAW_PASSWORD));
        active.setId(id);
        doReturn(Optional.of(active)).when(userRepository).findByEmailLower("active@example.com");

        AuthResult result = provider().authenticate("active@example.com", RAW_PASSWORD);

        assertThat(result.isAuthenticated()).isTrue();
        assertThat(result.getUserId()).isEqualTo(id);
    }

    @Test
    void whenBlockedGlobalWithValidHash_thenFailureNoRegression() {
        UserEntity blocked = user(UserStatus.BLOCKED_GLOBAL, realEncoder.encode(RAW_PASSWORD));
        doReturn(Optional.of(blocked)).when(userRepository).findByEmailLower("blocked@example.com");

        AuthResult result = provider().authenticate("blocked@example.com", RAW_PASSWORD);

        assertThat(result.isAuthenticated()).isFalse();
    }

    @Test
    void whenEmailUnknown_thenFailureNoRegression() {
        doReturn(Optional.empty()).when(userRepository).findByEmailLower(anyString());

        AuthResult result = provider().authenticate("missing@example.com", RAW_PASSWORD);

        assertThat(result.isAuthenticated()).isFalse();
    }
}
