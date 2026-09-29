package br.com.fusionlf.ecm.identity.web.internal.dto;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.UUID;

public class LoginResponseDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String accessToken;
    private String tokenType;
    private long expiresIn;
    private UUID userId;
    /**
     * Tenant context. Null for global PLATFORM_ADMIN login (no companyId):
     * token carries company_id=null and roles include PLATFORM_ADMIN.
     */
    private UUID companyId;
    private List<String> roles;

    public LoginResponseDTO() {
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public String getTokenType() {
        return tokenType;
    }

    public void setTokenType(String tokenType) {
        this.tokenType = tokenType;
    }

    public long getExpiresIn() {
        return expiresIn;
    }

    public void setExpiresIn(long expiresIn) {
        this.expiresIn = expiresIn;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public List<String> getRoles() {
        return roles;
    }

    public void setRoles(List<String> roles) {
        this.roles = roles;
    }
}
