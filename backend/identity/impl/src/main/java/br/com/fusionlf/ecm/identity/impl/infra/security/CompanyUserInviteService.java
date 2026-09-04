package br.com.fusionlf.ecm.identity.impl.infra.security;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;

@Component
public class CompanyUserInviteService {

    private static final int TOKEN_BYTES = 32;
    private static final long TTL_HOURS = 72L;
    private final SecureRandom secureRandom = new SecureRandom();

    public static class InviteToken {
        private final String rawToken;
        private final String hash;
        private final LocalDateTime expiresAt;

        public InviteToken(String rawToken, String hash, LocalDateTime expiresAt) {
            this.rawToken = rawToken;
            this.hash = hash;
            this.expiresAt = expiresAt;
        }

        public String getRawToken() {
            return rawToken;
        }

        public String getHash() {
            return hash;
        }

        public LocalDateTime getExpiresAt() {
            return expiresAt;
        }
    }

    public InviteToken generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String raw = HexFormat.of().formatHex(bytes);
        String hash = sha256Hex(raw);
        LocalDateTime expiresAt = LocalDateTime.now().plusHours(TTL_HOURS);
        return new InviteToken(raw, hash, expiresAt);
    }

    public String hash(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("rawToken blank");
        }
        return sha256Hex(rawToken);
    }

    public boolean isExpired(LocalDateTime expiresAt) {
        if (expiresAt == null) {
            return true;
        }
        return LocalDateTime.now().isAfter(expiresAt);
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
