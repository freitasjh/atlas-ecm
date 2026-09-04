package br.com.fusionlf.ecm.identity.impl.infra.jwt;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.Role;
import br.com.fusionlf.ecm.identity.api.domain.User;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtProviderTest {

    private JwtProvider provider() {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            KeyPair kp = gen.generateKeyPair();
            return new JwtProvider((RSAPrivateKey) kp.getPrivate(), (RSAPublicKey) kp.getPublic());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private User user(UUID id) {
        User u = new User();
        u.setId(id);
        return u;
    }

    private CompanyUser companyUser(UUID companyId) {
        CompanyUser cu = new CompanyUser();
        cu.setId(UUID.randomUUID());
        cu.setCompanyId(companyId);
        return cu;
    }

    private Role role(String code) {
        Role r = new Role();
        r.setId(UUID.randomUUID());
        r.setCode(code);
        return r;
    }

    @Test
    void whenGenerate_thenVerifyWithClaims() {
        JwtProvider provider = provider();
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        String token = provider.generateToken(user(userId), companyUser(companyId), List.of(role("COMPANY_ADMIN")));

        DecodedJWT decoded = provider.validateToken(token);
        assertThat(decoded.getSubject()).isEqualTo(userId.toString());
        assertThat(decoded.getClaim("company_id").asString()).isEqualTo(companyId.toString());
        assertThat(decoded.getIssuer()).isEqualTo("atlas-ecm");
        assertThat(decoded.getAudience()).containsExactly("atlas-ecm-api");
        assertThat(decoded.getAlgorithm()).isEqualTo("RS256");
    }

    @Test
    void whenTokenExpired_thenThrow() throws Exception {
        JwtProvider provider = provider();
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair kp = gen.generateKeyPair();
        Algorithm alg = Algorithm.RSA256((RSAPublicKey) kp.getPublic(), (RSAPrivateKey) kp.getPrivate());
        String expired = JWT.create()
                .withIssuer("atlas-ecm")
                .withAudience("atlas-ecm-api")
                .withSubject(UUID.randomUUID().toString())
                .withExpiresAt(Date.from(Instant.now().minusSeconds(60)))
                .sign(alg);

        JwtProvider verifier = new JwtProvider((RSAPrivateKey) kp.getPrivate(), (RSAPublicKey) kp.getPublic());
        assertThatThrownBy(() -> verifier.validateToken(expired))
                .isInstanceOf(JWTVerificationException.class);
        assertThat(provider).isNotNull();
    }

    @Test
    void whenTokenNoneAlg_thenThrow() {
        JwtProvider provider = provider();
        String noneToken = JWT.create()
                .withIssuer("atlas-ecm")
                .withSubject(UUID.randomUUID().toString())
                .sign(Algorithm.none());

        assertThatThrownBy(() -> provider.validateToken(noneToken))
                .isInstanceOf(Exception.class);
    }

    @Test
    void whenRevoke_thenValidateThrows() {
        JwtProvider provider = provider();
        String token = provider.generateToken(user(UUID.randomUUID()), companyUser(UUID.randomUUID()), List.of());
        DecodedJWT decoded = JWT.decode(token);
        provider.revoke(decoded.getId());

        assertThatThrownBy(() -> provider.validateToken(token))
                .isInstanceOf(JWTVerificationException.class);
    }

    @Test
    void whenGenerateWithNullCompany_thenTokenOk() {
        JwtProvider provider = provider();
        String token = provider.generateToken(user(UUID.randomUUID()), null, null);
        DecodedJWT decoded = provider.validateToken(token);
        assertThat(decoded.getSubject()).isNotBlank();
    }
}
