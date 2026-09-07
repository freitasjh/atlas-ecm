package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.Role;
import br.com.fusionlf.ecm.identity.api.domain.User;

import java.util.List;

/**
 * Outbound port for issuing signed access tokens.
 *
 * <p>ADR (registration-extraction, TokenIssuer A): registration must not depend on
 * identity impl. {@code JwtProvider} (identity-impl) implements this port; registration
 * injects only the port. Contract mirrors {@code JwtProvider.generateToken} exactly
 * (RS256, iss/aud/exp, company_id claim) — zero behavior change.</p>
 */
public interface TokenIssuer {

    String generateToken(User user, CompanyUser companyUser, List<Role> roles);

    TokenClaims validate(String token);
}
