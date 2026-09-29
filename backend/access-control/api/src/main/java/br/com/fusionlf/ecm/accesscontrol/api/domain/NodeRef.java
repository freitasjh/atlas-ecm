package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.UUID;

public record NodeRef(ResourceType type, UUID id) {

    public NodeRef {
        if (type == null) {
            throw new IllegalArgumentException("NodeRef type is required");
        }
        if (id == null) {
            throw new IllegalArgumentException("NodeRef id is required");
        }
    }
}
