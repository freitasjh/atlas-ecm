package br.com.fusionlf.ecm.identity.impl.infra.jwt;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.Role;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.service.TokenClaims;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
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

class JwtProviderMcpTest {

    private KeyPair keyPair() {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            return gen.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private JwtProvider provider(KeyPair kp) {
        return new JwtProvider((RSAPrivateKey) kp.getPrivate(), (RSAPublicKey) kp.getPublic());
    }

    private User user(UUID id) {
        User u = new User();
        u.setId(id);
        return u;
    }

    private CompanyUser membership(UUID companyId, boolean mcp) {
        CompanyUser cu = new CompanyUser();
        cu.setId(UUID.randomUUID());
        cu.setCompanyId(companyId);
        cu.setMustChangePassword(mcp);
        return cu;
    }

    private Role role(String code) {
        Role r = new Role();
        r.setId(UUID.randomUUID());
        r.setCode(code);
        return r;
    }

    @Test
    void whenGenerateWithMcpTrue_thenClaimTrue() {
        JwtProvider provider = provider(keyPair());

        String token = provider.generateToken(user(UUID.randomUUID()), membership(UUID.randomUUID(), true), List.of());

        DecodedJWT decoded = JWT.decode(token);
        assertThat(decoded.getClaim("mcp").asBoolean()).isTrue();
    }

    @Test
    void whenGenerateWithMcpFalse_thenClaimFalse() {
        JwtProvider provider = provider(keyPair());

        String token = provider.generateToken(user(UUID.randomUUID()), membership(UUID.randomUUID(), false), List.of());

        DecodedJWT decoded = JWT.decode(token);
        assertThat(decoded.getClaim("mcp").asBoolean()).isFalse();
    }

    @Test
    void whenGenerateGlobalAdmin_thenClaimFalse() {
        JwtProvider provider = provider(keyPair());

        String token = provider.generateToken(user(UUID.randomUUID()), null, List.of(role("PLATFORM_ADMIN")));

        DecodedJWT decoded = JWT.decode(token);
        assertThat(decoded.getClaim("mcp").asBoolean()).isFalse();
    }

    @Test
    void whenValidateMcpTrue_thenClaimsCarryMcp() {
        JwtProvider provider = provider(keyPair());

        String token = provider.generateToken(user(UUID.randomUUID()), membership(UUID.randomUUID(), true), List.of());

        TokenClaims claims = provider.validate(token);
        assertThat(claims.mcp()).isTrue();
    }

    @Test
    void whenValidateLegacyWithoutMcp_thenClaimsDefaultFalse() {
        KeyPair kp = keyPair();
        JwtProvider provider = provider(kp);
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        String legacy = JWT.create()
                .withKeyId("v1")
                .withIssuer("atlas-ecm")
                .withAudience("atlas-ecm-api")
                .withSubject(userId.toString())
                .withJWTId(UUID.randomUUID().toString())
                .withIssuedAt(Date.from(Instant.now()))
                .withExpiresAt(Date.from(Instant.now().plusSeconds(900)))
                .withClaim("company_id", companyId.toString())
                .sign(Algorithm.RSA256((RSAPublicKey) kp.getPublic(), (RSAPrivateKey) kp.getPrivate()));

        TokenClaims claims = provider.validate(legacy);
        assertThat(claims.mcp()).isFalse();
        assertThat(claims.subject()).isEqualTo(userId.toString());
    }
}
