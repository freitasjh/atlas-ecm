package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.List;
import java.util.UUID;

public record PermissionQuery(ResourceType type, UUID resourceId, List<PathNode> ancestors) {

    public PermissionQuery {
        if (type == null) {
            throw new IllegalArgumentException("PermissionQuery type is required");
        }
        if (resourceId == null) {
            throw new IllegalArgumentException("PermissionQuery resourceId is required");
        }
        ancestors = ancestors == null ? List.of() : List.copyOf(ancestors);
    }
}
