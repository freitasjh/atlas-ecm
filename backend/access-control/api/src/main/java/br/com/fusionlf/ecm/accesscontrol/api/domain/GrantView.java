package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.time.Instant;
import java.util.UUID;

public record GrantView(UUID id, SubjectType subjectType, UUID subjectUserId, UUID subjectGroupId,
                        String subjectLabel, PermissionLevel level, UUID grantedBy, Instant createdAt) {
}
