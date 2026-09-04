package br.com.fusionlf.ecm.identity.web.internal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;

public class InviteAcceptDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "token is required")
    @Pattern(regexp = "^[a-f0-9]{64}$", message = "token must be 64 hex chars")
    private String token;

    @NotBlank(message = "password is required")
    @Size(min = 8, max = 128, message = "password size 8..128")
    private String password;

    public InviteAcceptDTO() {
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}
