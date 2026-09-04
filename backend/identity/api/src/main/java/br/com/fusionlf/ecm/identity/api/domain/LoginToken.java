package br.com.fusionlf.ecm.identity.api.domain;

import java.util.List;
import java.util.UUID;

public record LoginToken(String accessToken,
                         String tokenType,
                         long expiresIn,
                         UUID userId,
                         UUID companyId,
                         List<String> roles) {
}
