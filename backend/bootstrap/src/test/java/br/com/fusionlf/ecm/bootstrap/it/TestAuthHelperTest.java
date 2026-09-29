package br.com.fusionlf.ecm.bootstrap.it;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.Role;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.service.TokenClaims;
import br.com.fusionlf.ecm.identity.api.service.TokenIssuer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test for the IT auth helper (runs in Surefire, no Docker). Proves
 * {@code loginAs}/{@code bearer} produce a token through {@link TokenIssuer}
 * carrying the requested role code.
 */
class TestAuthHelperTest {

    static class CapturingTokenIssuer implements TokenIssuer {
        final List<List<String>> issuedRoles = new ArrayList<>();

        @Override
        public String generateToken(User user, CompanyUser companyUser, List<Role> roles) {
            List<String> codes = roles == null ? List.of() : roles.stream().map(Role::getCode).toList();
            issuedRoles.add(codes);
            return "token:" + String.join(",", codes);
        }

        @Override
        public TokenClaims validate(String token) {
            return new TokenClaims("s", "c", "cu", List.of());
        }
    }

    private final CapturingTokenIssuer tokenIssuer = new CapturingTokenIssuer();
    private final TestAuthHelper helper = new TestAuthHelper(tokenIssuer);

    @Test
    @DisplayName("whenLoginAs_thenTokenNotNull")
    void whenLoginAs_thenTokenNotNull() {
        assertThat(helper.loginAs("COMPANY_ADMIN")).isNotBlank();
    }

    @Test
    @DisplayName("whenLoginAsMember_thenRoleClaim")
    void whenLoginAsMember_thenRoleClaim() {
        String token = helper.loginAs("COMPANY_MEMBER");

        assertThat(token).contains("COMPANY_MEMBER");
        assertThat(tokenIssuer.issuedRoles).containsExactly(List.of("COMPANY_MEMBER"));
    }

    @Test
    @DisplayName("whenBearer_thenPrefixedToken")
    void whenBearer_thenPrefixedToken() {
        assertThat(helper.bearer("PLATFORM_ADMIN")).startsWith("Bearer ").contains("PLATFORM_ADMIN");
    }
}
