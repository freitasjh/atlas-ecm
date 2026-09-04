package br.com.fusionlf.ecm.identity.api.service;

/**
 * Port for authentication — Local BCrypt v1, future OAuth2/OIDC.
 * Implementation lives in impl/infra/auth; api stays framework-free.
 */
public interface AuthenticationProvider {

    AuthResult authenticate(String email, String rawPassword);

    String hash(String rawPassword);

    boolean matches(String rawPassword, String hash);

    boolean supports(String type);

    default String getType() {
        return "local";
    }
}
