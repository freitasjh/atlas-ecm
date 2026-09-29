package br.com.fusionlf.atlas.ecm.security.api.auth;

import java.util.List;

public final class AuthenticatedPrincipal {

    private final String subject;
    private final String companyId;
    private final String companyUserId;
    private final List<String> roles;
    private final boolean mustChangePassword;

    public AuthenticatedPrincipal(String subject, String companyId, String companyUserId, List<String> roles) {
        this(subject, companyId, companyUserId, roles, false);
    }

    public AuthenticatedPrincipal(String subject, String companyId, String companyUserId, List<String> roles, boolean mustChangePassword) {
        this.subject = subject;
        this.companyId = companyId;
        this.companyUserId = companyUserId;
        this.roles = roles == null ? List.of() : List.copyOf(roles);
        this.mustChangePassword = mustChangePassword;
    }

    public String getSubject() {
        return subject;
    }

    public String getCompanyId() {
        return companyId;
    }

    public String getCompanyUserId() {
        return companyUserId;
    }

    public List<String> getRoles() {
        return roles;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public SimpleClaim getClaim(String name) {
        if (name == null) {
            return new SimpleClaim(null);
        }
        return switch (name) {
            case "company_id" -> new SimpleClaim(companyId);
            case "company_user_id" -> new SimpleClaim(companyUserId);
            case "sub", "subject" -> new SimpleClaim(subject);
            case "mcp" -> new SimpleClaim(mustChangePassword ? "true" : "false");
            default -> new SimpleClaim(null);
        };
    }

    public static final class SimpleClaim {

        private final String value;

        public SimpleClaim(String value) {
            this.value = value;
        }

        public String asString() {
            return value;
        }
    }
}
