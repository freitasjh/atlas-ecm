package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.identity.api.domain.User;

import java.util.UUID;

public class AuthResult {

    private final UUID userId;
    private final User user;
    private final boolean authenticated;

    private AuthResult(UUID userId, User user, boolean authenticated) {
        this.userId = userId;
        this.user = user;
        this.authenticated = authenticated;
    }

    public static AuthResult success(UUID userId, User user) {
        return new AuthResult(userId, user, true);
    }

    public static AuthResult failure() {
        return new AuthResult(null, null, false);
    }

    public UUID getUserId() {
        return userId;
    }

    public User getUser() {
        return user;
    }

    public boolean isAuthenticated() {
        return authenticated;
    }
}
