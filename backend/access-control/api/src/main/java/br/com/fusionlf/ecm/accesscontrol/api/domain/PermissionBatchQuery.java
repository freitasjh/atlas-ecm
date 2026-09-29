package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record PermissionBatchQuery(ResourceType type, List<NodeRef> nodes,
                                   Map<UUID, List<PathNode>> ancestorsByNode) {

    public PermissionBatchQuery {
        if (type == null) {
            throw new IllegalArgumentException("PermissionBatchQuery type is required");
        }
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        ancestorsByNode = ancestorsByNode == null ? Map.of() : Map.copyOf(ancestorsByNode);
    }
}
