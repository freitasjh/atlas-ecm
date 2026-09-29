package br.com.fusionlf.ecm.security.impl.permission;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Component
public class PermissionEvaluator {

    private final PermissionCatalog catalog;

    public PermissionEvaluator(PermissionCatalog catalog) {
        this.catalog = catalog;
    }

    public boolean isKnownCode(String code) {
        return catalog.isKnownCode(code);
    }

    public boolean isAllowed(Collection<String> roles, String code) {
        return catalog.grantsAny(code, normalize(roles));
    }

    private List<String> normalize(Collection<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return List.of();
        }
        List<String> normalized = new ArrayList<>(roles.size());
        for (String role : roles) {
            if (role == null || role.isBlank()) {
                continue;
            }
            String trimmed = role.trim();
            if (trimmed.startsWith("ROLE_")) {
                trimmed = trimmed.substring("ROLE_".length());
            }
            normalized.add(trimmed);
        }
        return normalized;
    }
}
