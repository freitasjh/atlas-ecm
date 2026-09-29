package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.UUID;

public record PathNode(UUID id, int depth, boolean inheritPermissions) {

    public PathNode {
        if (id == null) {
            throw new IllegalArgumentException("PathNode id is required");
        }
        if (depth < 0) {
            throw new IllegalArgumentException("PathNode depth must be >= 0");
        }
    }
}
