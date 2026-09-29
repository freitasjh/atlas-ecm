package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.List;
import java.util.UUID;

public record NodeSubject(UUID companyId, UUID companyUserId, List<UUID> activeGroupIds) {

    public NodeSubject {
        if (companyUserId == null) {
            throw new IllegalArgumentException("NodeSubject companyUserId is required");
        }
        activeGroupIds = activeGroupIds == null ? List.of() : List.copyOf(activeGroupIds);
    }

    public boolean hasTenantScope() {
        return companyId != null;
    }
}
