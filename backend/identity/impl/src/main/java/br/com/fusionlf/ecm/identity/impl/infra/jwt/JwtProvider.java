package br.com.fusionlf.ecm.identity.impl.infra.jwt;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.Role;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.service.TokenClaims;
import br.com.fusionlf.ecm.identity.api.service.TokenIssuer;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.auth0.jwt.interfaces.JWTVerifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class JwtProvider implements TokenIssuer {

    private static final Logger log = LoggerFactory.getLogger(JwtProvider.class);

    private static final String ISSUER = "atlas-ecm";
    private static final String AUDIENCE = "atlas-ecm-api";
    private static final long EXPIRATION_MINUTES = 15L;
    private static final String KID = "v1";

    private final RSAPrivateKey privateKey;
    private final RSAPublicKey publicKey;
    private final Algorithm algorithm;
    private final JWTVerifier verifier;

    // jti blacklist: jti -> expiry epoch millis (TTL 15m after revocation)
    private final ConcurrentHashMap<String, Long> revokedTokens = new ConcurrentHashMap<>();

    @Autowired
    public JwtProvider(
            @Value("${atlas.jwt.private-key:${JWT_PRIVATE_KEY:}}") String privateKeyPem,
            @Value("${atlas.jwt.public-key:${JWT_PUBLIC_KEY:}}") String publicKeyPem
    ) {
        KeyPair kp = resolveKeyPair(privateKeyPem, publicKeyPem);
        this.privateKey = (RSAPrivateKey) kp.getPrivate();
        this.publicKey = (RSAPublicKey) kp.getPublic();
        this.algorithm = Algorithm.RSA256(publicKey, privateKey);
        this.verifier = JWT.require(algorithm)
                .withIssuer(ISSUER)
                .withAudience(AUDIENCE)
                .build();
    }

    // For testing injection
    JwtProvider(RSAPrivateKey privateKey, RSAPublicKey publicKey) {
        this.privateKey = privateKey;
        this.publicKey = publicKey;
        this.algorithm = Algorithm.RSA256(publicKey, privateKey);
        this.verifier = JWT.require(algorithm)
                .withIssuer(ISSUER)
                .withAudience(AUDIENCE)
                .build();
    }

    @Override
    public String generateToken(User user, CompanyUser companyUser, List<Role> roles) {
        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("user and userId required");
        }
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(EXPIRATION_MINUTES * 60);
        String jti = UUID.randomUUID().toString();
        List<String> roleCodes = roles == null ? List.of() : roles.stream().map(Role::getCode).toList();

        return JWT.create()
                .withKeyId(KID)
                .withIssuer(ISSUER)
                .withAudience(AUDIENCE)
                .withSubject(user.getId().toString())
                .withJWTId(jti)
                .withIssuedAt(Date.from(now))
                .withExpiresAt(Date.from(exp))
                .withClaim("company_id", companyUser != null && companyUser.getCompanyId() != null ? companyUser.getCompanyId().toString() : null)
                .withClaim("company_user_id", companyUser != null && companyUser.getId() != null ? companyUser.getId().toString() : null)
                .withClaim("mcp", companyUser != null && companyUser.isMustChangePassword())
                .withArrayClaim("roles", roleCodes.toArray(new String[0]))
                .sign(algorithm);
    }

    public DecodedJWT validateToken(String token) {        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("token blank");
        }
        // cleanup expired revoked entries lazily
        evictExpiredRevoked();

        DecodedJWT decoded;
        try {
            decoded = verifier.verify(token);
        } catch (JWTVerificationException e) {
            log.warn("JWT validation failed: {}", e.getMessage());
            throw e;
        }
        // verify alg is RS256 (auth0 already verifies, but double-check header)
        String alg = decoded.getAlgorithm();
        if (!"RS256".equals(alg)) {
            throw new JWTVerificationException("Invalid alg: " + alg);
        }
        String jti = decoded.getId();
        if (jti != null && revokedTokens.containsKey(jti)) {
            throw new JWTVerificationException("Token revoked: " + jti);
        }
        return decoded;
    }

    @Override
    public TokenClaims validate(String token) {
        DecodedJWT decoded = validateToken(token);
        List<String> roles = decoded.getClaim("roles").asList(String.class);
        Boolean mcp = decoded.getClaim("mcp").asBoolean();
        return new TokenClaims(
                decoded.getSubject(),
                decoded.getClaim("company_id").asString(),
                decoded.getClaim("company_user_id").asString(),
                roles == null ? List.of() : roles,
                Boolean.TRUE.equals(mcp));
    }

    public void revoke(String jti) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        long expiry = System.currentTimeMillis() + EXPIRATION_MINUTES * 60 * 1000;
        revokedTokens.put(jti, expiry);
    }

    public void revokeToken(String token) {
        DecodedJWT decoded = JWT.decode(token);
        String jti = decoded.getId();
        revoke(jti);
    }

    public boolean isRevoked(String jti) {
        evictExpiredRevoked();
        return jti != null && revokedTokens.containsKey(jti);
    }

    private void evictExpiredRevoked() {
        long now = System.currentTimeMillis();
        revokedTokens.entrySet().removeIf(e -> e.getValue() < now);
    }

    public String getKid() {
        return KID;
    }

    public String getIssuer() {
        return ISSUER;
    }

    public String getAudience() {
        return AUDIENCE;
    }

    private static KeyPair resolveKeyPair(String privatePem, String publicPem) {
        try {
            if (privatePem != null && !privatePem.isBlank() && publicPem != null && !publicPem.isBlank()) {
                RSAPrivateKey priv = parsePrivateKey(privatePem);
                RSAPublicKey pub = parsePublicKey(publicPem);
                return new KeyPair(pub, priv);
            }
        } catch (Exception e) {
            log.warn("Failed to parse JWT keys from env, generating ephemeral keypair: {}", e.getMessage());
        }
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            return gen.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate RSA keypair", e);
        }
    }

    private static RSAPrivateKey parsePrivateKey(String pem) throws Exception {
        String clean = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replace("-----BEGIN RSA PRIVATE KEY-----", "")
                .replace("-----END RSA PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        byte[] bytes = Base64.getDecoder().decode(clean);
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(bytes);
        KeyFactory kf = KeyFactory.getInstance("RSA");
        return (RSAPrivateKey) kf.generatePrivate(spec);
    }

    private static RSAPublicKey parsePublicKey(String pem) throws Exception {
        String clean = pem.replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");
        byte[] bytes = Base64.getDecoder().decode(clean);
        X509EncodedKeySpec spec = new X509EncodedKeySpec(bytes);
        KeyFactory kf = KeyFactory.getInstance("RSA");
        return (RSAPublicKey) kf.generatePublic(spec);
    }
}
