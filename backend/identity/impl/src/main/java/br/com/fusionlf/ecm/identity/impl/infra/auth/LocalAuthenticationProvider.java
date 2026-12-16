package br.com.fusionlf.ecm.identity.impl.infra.auth;

import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.service.AuthResult;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.mapper.UserDomainMapper;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class LocalAuthenticationProvider implements AuthenticationProvider {

    private static final Logger log = LoggerFactory.getLogger(LocalAuthenticationProvider.class);
    private static final int BCRYPT_STRENGTH = 10;

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;

    @Autowired
    public LocalAuthenticationProvider(UserRepository userRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = new BCryptPasswordEncoder(BCRYPT_STRENGTH);
    }

    // Constructor for testing with custom encoder
    LocalAuthenticationProvider(UserRepository userRepository, BCryptPasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public AuthResult authenticate(String email, String rawPassword) {
        if (email == null || email.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            log.warn("Authentication failed: empty email or password");
            return AuthResult.failure();
        }
        String masked = maskEmail(email);
        Optional<UserEntity> opt = userRepository.findByEmailLower(email);
        if (opt.isEmpty()) {
            log.warn("Authentication failed: user not found for email {}", masked);
            return AuthResult.failure();
        }
        UserEntity entity = opt.get();
        if (entity.getGlobalStatus() == UserStatus.BLOCKED_GLOBAL) {
            log.warn("Authentication failed: user blocked globally {}", masked);
            return AuthResult.failure();
        }
        // C-11 / LG-005 (SPEC-002 §7.3, R-02): o gate é o STATUS explícito, nunca o hash NULL.
        // A falha é idêntica à de credencial inválida (mesmo AuthResult.failure(), sem vazar
        // "erased" nem distinguir da senha errada — anti-oráculo). Log com email mascarado.
        if (entity.getGlobalStatus() == UserStatus.ERASED) {
            log.warn("Authentication failed: invalid credentials for {}", masked);
            return AuthResult.failure();
        }
        String hash = entity.getPasswordHash();
        if (hash == null || !passwordEncoder.matches(rawPassword, hash)) {
            log.warn("Authentication failed: invalid password for {}", masked);
            return AuthResult.failure();
        }
        return AuthResult.success(entity.getId(), UserDomainMapper.of().toDomain(entity));
    }

    @Override
    public String hash(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new IllegalArgumentException("rawPassword cannot be blank");
        }
        return passwordEncoder.encode(rawPassword);
    }

    @Override
    public boolean matches(String rawPassword, String hash) {
        if (rawPassword == null || hash == null) {
            return false;
        }
        return passwordEncoder.matches(rawPassword, hash);
    }

    @Override
    public boolean supports(String type) {
        return "local".equalsIgnoreCase(type);
    }

    @Override
    public String getType() {
        return "local";
    }

    private static String maskEmail(String email) {
        if (email == null) {
            return "***";
        }
        String trimmed = email.trim();
        if (trimmed.length() <= 3) {
            return "***";
        }
        return trimmed.substring(0, 3) + "***";
    }
}
