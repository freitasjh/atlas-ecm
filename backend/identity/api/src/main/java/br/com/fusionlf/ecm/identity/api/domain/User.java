package br.com.fusionlf.ecm.identity.api.domain;

import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;
import br.com.fusionlf.ecm.commons.api.vo.Email;

import java.io.Serial;
import java.time.LocalDateTime;

public class User extends BaseDomain {

    @Serial
    private static final long serialVersionUID = 1L;

    private Email email;
    private String name;
    private String username;
    private String passwordHash;
    private UserStatus globalStatus;
    private LocalDateTime updatedAt;

    public User() {
    }

    public Email getEmail() {
        return email;
    }

    public void setEmail(Email email) {
        this.email = email;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public UserStatus getGlobalStatus() {
        return globalStatus;
    }

    public void setGlobalStatus(UserStatus globalStatus) {
        this.globalStatus = globalStatus;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
