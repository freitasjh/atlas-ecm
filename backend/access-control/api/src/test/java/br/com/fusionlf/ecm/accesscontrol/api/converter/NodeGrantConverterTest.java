package br.com.fusionlf.ecm.accesscontrol.api.converter;

import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NodeGrantConverterTest {

    @Test
    @DisplayName("whenRoundTrip_thenSameValues")
    void whenRoundTrip_thenSameValues() {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID subjectUserId = UUID.randomUUID();
        UUID grantedBy = UUID.randomUUID();
        LocalDateTime createdAt = LocalDateTime.now().minusDays(1);
        LocalDateTime updatedAt = LocalDateTime.now();

        NodeGrant first = NodeGrantConverter.of().toDomain(id, companyId, ResourceType.FOLDER, resourceId,
                subjectUserId, null, false, PermissionLevel.MANAGE, grantedBy, createdAt, updatedAt);

        NodeGrant second = NodeGrantConverter.of().toDomain(first.getId(), first.getCompanyId(),
                first.getResourceType(), first.getResourceId(), first.getSubjectUserId(),
                first.getSubjectGroupId(), first.isSubjectEveryone(), first.getLevel(),
                first.getGrantedBy(), first.getCreatedAt(), first.getUpdatedAt());

        assertThat(second.getId()).isEqualTo(id);
        assertThat(second.getCompanyId()).isEqualTo(companyId);
        assertThat(second.getResourceType()).isEqualTo(ResourceType.FOLDER);
        assertThat(second.getResourceId()).isEqualTo(resourceId);
        assertThat(second.getSubjectUserId()).isEqualTo(subjectUserId);
        assertThat(second.getSubjectGroupId()).isNull();
        assertThat(second.isSubjectEveryone()).isFalse();
        assertThat(second.getLevel()).isEqualTo(PermissionLevel.MANAGE);
        assertThat(second.getGrantedBy()).isEqualTo(grantedBy);
        assertThat(second.getCreatedAt()).isEqualTo(createdAt);
    }

    @Test
    @DisplayName("whenGrantOriginProvided_thenPreserveValue")
    void whenGrantOriginProvided_thenPreserveValue() {
        for (GrantOrigin grantOrigin : GrantOrigin.values()) {
            NodeGrant grant = NodeGrantConverter.of().toDomain(UUID.randomUUID(), UUID.randomUUID(),
                    ResourceType.FOLDER, UUID.randomUUID(), UUID.randomUUID(), null, false,
                    PermissionLevel.READ, null, grantOrigin, null, null);

            assertThat(grant.getGrantOrigin()).isEqualTo(grantOrigin);
        }
    }

    @Test
    @DisplayName("whenGrantOriginNull_thenPreserveNullWithoutException")
    void whenGrantOriginNull_thenPreserveNullWithoutException() {
        assertThatCode(() -> {
            NodeGrant grant = NodeGrantConverter.of().toDomain(UUID.randomUUID(), UUID.randomUUID(),
                    ResourceType.FOLDER, UUID.randomUUID(), UUID.randomUUID(), null, false,
                    PermissionLevel.READ, null, null, null, null);

            assertThat(grant.getGrantOrigin()).isNull();
        }).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("whenEveryoneGrant_thenRoundTripEveryone")
    void whenEveryoneGrant_thenRoundTripEveryone() {
        NodeGrant grant = NodeGrantConverter.of().toDomain(UUID.randomUUID(), UUID.randomUUID(),
                ResourceType.DOCUMENT, UUID.randomUUID(), null, null, true,
                PermissionLevel.READ, null, null, null);

        assertThat(grant.isSubjectEveryone()).isTrue();
        assertThat(grant.getSubjectUserId()).isNull();
        assertThat(grant.getSubjectGroupId()).isNull();
    }

    @Test
    @DisplayName("whenTwoSubjects_thenThrowInvariant")
    void whenTwoSubjects_thenThrowInvariant() {
        assertThatThrownBy(() -> NodeGrant.of(UUID.randomUUID(), ResourceType.FOLDER, UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), true, PermissionLevel.READ, null))
                .isInstanceOf(br.com.fusionlf.ecm.commons.api.exceptions.DomainException.class);
    }

    @Test
    @DisplayName("whenNoSubject_thenThrowInvariant")
    void whenNoSubject_thenThrowInvariant() {
        assertThatThrownBy(() -> NodeGrant.of(UUID.randomUUID(), ResourceType.FOLDER, UUID.randomUUID(),
                null, null, false, PermissionLevel.READ, null))
                .isInstanceOf(br.com.fusionlf.ecm.commons.api.exceptions.DomainException.class);
    }
}
