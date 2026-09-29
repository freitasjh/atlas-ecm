package br.com.fusionlf.ecm.accesscontrol.api.domain;

import br.com.fusionlf.ecm.accesscontrol.api.exception.GrantNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.InheritanceRequiresOwnGrantException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.LastManageRequiredException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.TooManyGrantsException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResolutionRecordsTest {

    @Test
    void whenPathNodeInvalid_thenThrow() {
        assertThatThrownBy(() -> new PathNode(null, 0, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PathNode(UUID.randomUUID(), -1, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenNodeRefInvalid_thenThrow() {
        assertThatThrownBy(() -> new NodeRef(null, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NodeRef(ResourceType.FOLDER, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenNodeSubjectWithoutUser_thenThrow() {
        assertThatThrownBy(() -> new NodeSubject(UUID.randomUUID(), null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenNodeSubjectScopeless_thenNoTenantScope() {
        NodeSubject subject = new NodeSubject(null, UUID.randomUUID(), null);
        assertThat(subject.hasTenantScope()).isFalse();
        assertThat(subject.activeGroupIds()).isEmpty();
    }

    @Test
    void whenQueriesConstructed_thenValuesHeld() {
        UUID id = UUID.randomUUID();
        PathNode node = new PathNode(id, 0, true);
        PermissionQuery query = new PermissionQuery(ResourceType.DOCUMENT, id, List.of(node));
        assertThat(query.ancestors()).containsExactly(node);
        PermissionBatchQuery batch = new PermissionBatchQuery(ResourceType.DOCUMENT,
                List.of(new NodeRef(ResourceType.DOCUMENT, id)), Map.of(id, List.of(node)));
        assertThat(batch.nodes()).hasSize(1);
        assertThat(batch.ancestorsByNode()).containsKey(id);
    }

    @Test
    void whenGrantRequestInvalid_thenThrow() {
        SubjectRef subject = SubjectRef.ofUser(UUID.randomUUID());
        assertThatThrownBy(() -> new GrantRequest(null, UUID.randomUUID(), subject, PermissionLevel.READ))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GrantRequest(ResourceType.FOLDER, UUID.randomUUID(), null,
                PermissionLevel.READ)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenGrantViewConstructed_thenValuesHeld() {        UUID id = UUID.randomUUID();
        GrantView view = new GrantView(id, SubjectType.USER, UUID.randomUUID(), null,
                "Ana", PermissionLevel.MANAGE, UUID.randomUUID(), Instant.now());
        assertThat(view.id()).isEqualTo(id);
        assertThat(view.level()).isEqualTo(PermissionLevel.MANAGE);
    }

    @Test
    void whenAclExceptions_thenHttpStatus() {
        assertThat(new NodeAccessDeniedException().getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(new NodeAccessDeniedException("denied").getMessage()).isEqualTo("denied");
        assertThat(new GrantNotFoundException().getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(new GrantNotFoundException("missing").getMessage()).isEqualTo("missing");
        assertThat(new TooManyGrantsException().getHttpStatus())
                .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(new TooManyGrantsException("many").getMessage()).isEqualTo("many");
        assertThat(new LastManageRequiredException().getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(new LastManageRequiredException("last").getMessage()).isEqualTo("last");
        assertThat(new InheritanceRequiresOwnGrantException().getHttpStatus())
                .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(new InheritanceRequiresOwnGrantException("own").getMessage()).isEqualTo("own");
    }

    @Test
    void whenSubjectTypeMismatch_thenThrow() {
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() -> new SubjectRef(SubjectType.USER, null, id))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SubjectRef(SubjectType.GROUP, id, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SubjectRef(SubjectType.EVERYONE, id, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SubjectRef(null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenNullCollections_thenEmpty() {
        UUID id = UUID.randomUUID();
        PermissionQuery query = new PermissionQuery(ResourceType.FOLDER, id, null);
        assertThat(query.ancestors()).isEmpty();
        PermissionBatchQuery batch = new PermissionBatchQuery(ResourceType.FOLDER, null, null);
        assertThat(batch.nodes()).isEmpty();
        assertThat(batch.ancestorsByNode()).isEmpty();
    }

    @Test
    void whenNodeGrantAccessors_thenValuesHeld() {
        UUID company = UUID.randomUUID();
        UUID resource = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID granter = UUID.randomUUID();
        NodeGrant grant = NodeGrant.of(company, ResourceType.DOCUMENT, resource, user, null,
                false, PermissionLevel.WRITE, granter);
        assertThat(grant.getCompanyId()).isEqualTo(company);
        assertThat(grant.getResourceType()).isEqualTo(ResourceType.DOCUMENT);
        assertThat(grant.getResourceId()).isEqualTo(resource);
        assertThat(grant.getSubjectUserId()).isEqualTo(user);
        assertThat(grant.getSubjectGroupId()).isNull();
        assertThat(grant.isSubjectEveryone()).isFalse();
        assertThat(grant.getLevel()).isEqualTo(PermissionLevel.WRITE);
        assertThat(grant.getGrantedBy()).isEqualTo(granter);
    }
}
