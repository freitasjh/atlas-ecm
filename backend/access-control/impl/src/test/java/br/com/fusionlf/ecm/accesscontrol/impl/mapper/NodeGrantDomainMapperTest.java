package br.com.fusionlf.ecm.accesscontrol.impl.mapper;

import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class NodeGrantDomainMapperTest {

    private final NodeGrantDomainMapper mapper = NodeGrantDomainMapper.of();

    @Test
    @DisplayName("whenEntity_thenDomainRoundTrip")
    void whenEntity_thenDomainRoundTrip() {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(UUID.randomUUID());
        entity.setResourceType(ResourceType.FOLDER);
        entity.setResourceId(UUID.randomUUID());
        entity.setSubjectGroupId(UUID.randomUUID());
        entity.setLevel(PermissionLevel.DELETE.value());
        entity.setGrantedBy(UUID.randomUUID());

        NodeGrant domain = mapper.toDomain(entity);

        assertThat(domain.getId()).isEqualTo(entity.getId());
        assertThat(domain.getCompanyId()).isEqualTo(entity.getCompanyId());
        assertThat(domain.getResourceType()).isEqualTo(ResourceType.FOLDER);
        assertThat(domain.getResourceId()).isEqualTo(entity.getResourceId());
        assertThat(domain.getSubjectGroupId()).isEqualTo(entity.getSubjectGroupId());
        assertThat(domain.getLevel()).isEqualTo(PermissionLevel.DELETE);
        assertThat(domain.getGrantedBy()).isEqualTo(entity.getGrantedBy());

        NodeGrantEntity back = mapper.toEntity(domain);
        assertThat(back.getId()).isEqualTo(entity.getId());
        assertThat(back.getLevel()).isEqualTo(PermissionLevel.DELETE.value());
        assertThat(back.isSubjectEveryone()).isFalse();
    }

    @Test
    @DisplayName("whenEntityWithGrantOrigin_thenDomainAndEntityRoundTripPreserveValue")
    void whenEntityWithGrantOrigin_thenDomainAndEntityRoundTripPreserveValue() {
        for (GrantOrigin grantOrigin : GrantOrigin.values()) {
            NodeGrantEntity entity = new NodeGrantEntity();
            entity.setResourceType(ResourceType.FOLDER);
            entity.setResourceId(UUID.randomUUID());
            entity.setSubjectUserId(UUID.randomUUID());
            entity.setLevel(PermissionLevel.READ.value());
            entity.setGrantOrigin(grantOrigin);

            NodeGrant domain = mapper.toDomain(entity);
            NodeGrantEntity roundTrip = mapper.toEntity(domain);

            assertThat(domain.getGrantOrigin()).isEqualTo(grantOrigin);
            assertThat(roundTrip.getGrantOrigin()).isEqualTo(grantOrigin);
        }
    }

    @Test
    @DisplayName("whenEntityGrantOriginNull_thenDomainAndEntityPreserveNull")
    void whenEntityGrantOriginNull_thenDomainAndEntityPreserveNull() {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setResourceType(ResourceType.FOLDER);
        entity.setResourceId(UUID.randomUUID());
        entity.setSubjectUserId(UUID.randomUUID());
        entity.setLevel(PermissionLevel.READ.value());
        entity.setGrantOrigin(null);

        NodeGrant domain = mapper.toDomain(entity);
        NodeGrantEntity roundTrip = mapper.toEntity(domain);

        assertThat(domain.getGrantOrigin()).isNull();
        assertThat(roundTrip.getGrantOrigin()).isNull();
    }

    @Test
    @DisplayName("whenEveryoneEntity_thenDomainEveryone")
    void whenEveryoneEntity_thenDomainEveryone() {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setCompanyId(UUID.randomUUID());
        entity.setResourceType(ResourceType.DOCUMENT);
        entity.setResourceId(UUID.randomUUID());
        entity.setSubjectEveryone(true);
        entity.setLevel(PermissionLevel.READ.value());

        NodeGrant domain = mapper.toDomain(entity);

        assertThat(domain.isSubjectEveryone()).isTrue();
        assertThat(domain.getSubjectUserId()).isNull();
        assertThat(domain.getSubjectGroupId()).isNull();
        assertThat(domain.getLevel()).isEqualTo(PermissionLevel.READ);
    }

    @Test
    @DisplayName("whenNull_thenNull")
    void whenNull_thenNull() {
        assertThat(mapper.toDomain(null)).isNull();
        assertThat(mapper.toEntity(null)).isNull();
    }
}
