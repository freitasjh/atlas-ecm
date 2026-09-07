package br.com.fusionlf.ecm.registration.web.dto;

import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.UUID;

public class RegistrationResponseDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private CompanySummary company;
    private UUID userId;
    private UUID companyUserId;
    private String accessToken;
    private String tokenType;
    private long expiresIn;
    private UUID companyId;
    private List<String> roles;

    public RegistrationResponseDTO() {
    }

    public CompanySummary getCompany() {
        return company;
    }

    public void setCompany(CompanySummary company) {
        this.company = company;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getCompanyUserId() {
        return companyUserId;
    }

    public void setCompanyUserId(UUID companyUserId) {
        this.companyUserId = companyUserId;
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

    public static class CompanySummary implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        private UUID id;
        private String slug;
        private CompanyStatus status;

        public CompanySummary() {
        }

        public UUID getId() {
            return id;
        }

        public void setId(UUID id) {
            this.id = id;
        }

        public String getSlug() {
            return slug;
        }

        public void setSlug(String slug) {
            this.slug = slug;
        }

        public CompanyStatus getStatus() {
            return status;
        }

        public void setStatus(CompanyStatus status) {
            this.status = status;
        }
    }
}
