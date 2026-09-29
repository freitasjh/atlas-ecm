package br.com.fusionlf.ecm.identity.api.service;

import java.util.List;

public record TokenClaims(String subject, String companyId, String companyUserId, List<String> roles, boolean mcp) {

    public TokenClaims {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }

    public TokenClaims(String subject, String companyId, String companyUserId, List<String> roles) {
        this(subject, companyId, companyUserId, roles, false);
    }
}
