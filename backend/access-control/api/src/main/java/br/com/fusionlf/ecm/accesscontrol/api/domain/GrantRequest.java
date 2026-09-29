package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.UUID;

public record GrantRequest(ResourceType resourceType, UUID resourceId,
                           SubjectRef subject, PermissionLevel level) {

    public GrantRequest {
        if (resourceType == null) {
            throw new IllegalArgumentException("GrantRequest resourceType is required");
        }
        if (resourceId == null) {
            throw new IllegalArgumentException("GrantRequest resourceId is required");
        }
        if (subject == null) {
            throw new IllegalArgumentException("GrantRequest subject is required");
        }
        if (level == null) {
            throw new IllegalArgumentException("GrantRequest level is required");
        }
    }
}
