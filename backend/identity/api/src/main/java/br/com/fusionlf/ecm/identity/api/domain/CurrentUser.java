package br.com.fusionlf.ecm.identity.api.domain;

import java.util.List;
import java.util.UUID;

public record CurrentUser(UUID id,
                          String email,
                          String name,
                          UUID companyId,
                          boolean mustChangePassword,
                          List<String> roles) {

    public CurrentUser {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
