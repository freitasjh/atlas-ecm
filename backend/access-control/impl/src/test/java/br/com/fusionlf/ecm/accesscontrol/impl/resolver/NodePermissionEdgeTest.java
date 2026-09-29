package br.com.fusionlf.ecm.accesscontrol.impl.resolver;

import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.accesscontrol.impl.fake.NodeGrantFake;
import br.com.fusionlf.ecm.accesscontrol.impl.fake.PathNodeFake;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.service.AclGateImpl;
import br.com.fusionlf.ecm.accesscontrol.impl.service.AclMembershipStatusProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;

@ExtendWith(MockitoExtension.class)
class NodePermissionEdgeTest {

    @Mock
    private NodeGrantRepository repository;

    @Mock
    private NodeInheritanceReader inheritanceReader;
    @Mock
    private AclMembershipStatusProvider membershipStatusProvider;

    private AclGateImpl service() {
        org.mockito.Mockito.lenient().doReturn(true).when(inheritanceReader)
                .inheritPermissions(any(), any(), any());
        org.mockito.Mockito.lenient().doReturn(true).when(membershipStatusProvider)
                .isActive(any(), any());
        return new AclGateImpl(repository, inheritanceReader, membershipStatusProvider, true);
    }

    @Test
    void whenEmptyPage_thenEmptyMap() {
        AclGateImpl service = service();
        NodeSubject subject = new NodeSubject(UUID.randomUUID(), UUID.randomUUID(), List.of());

        Map<UUID, EffectivePermission> result = service.resolvePage(
                subject, ResourceType.FOLDER, List.of(), Map.of());

        assertThat(result).isEmpty();
    }

    @Test
    void whenNoActiveGroups_thenOnlyUserAndEveryone() {
        UUID company = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID node = UUID.randomUUID();
        UUID group = UUID.randomUUID();
        NodeGrant userGrant = NodeGrantFake.fakeDomain(company, node, user, PermissionLevel.READ);
        NodeGrant groupGrant = NodeGrant.of(company, ResourceType.FOLDER, node,
                null, group, false, PermissionLevel.MANAGE, UUID.randomUUID());
        NodeSubject subject = new NodeSubject(company, user, List.of());

        EffectivePermission result = NodePermissionResolver.resolve(
                subject, PathNodeFake.fake(node, true), List.of(), List.of(userGrant, groupGrant));

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isFalse();
    }

    @Test
    void whenMaxDepth_thenNoStackOverflow() {
        UUID company = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID node = UUID.randomUUID();
        List<PathNode> chain = PathNodeFake.chain(500);
        NodeGrant rootGrant = NodeGrantFake.fakeEveryone(company, chain.get(chain.size() - 1).id(),
                PermissionLevel.READ);
        NodeSubject subject = new NodeSubject(company, user, List.of());

        EffectivePermission result = NodePermissionResolver.resolve(
                subject, PathNodeFake.fake(node, true), chain, List.of(rootGrant));

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isTrue();
    }

    @Test
    void whenBatchOver100_thenThrow422() {
        AclGateImpl service = service();
        NodeSubject subject = new NodeSubject(UUID.randomUUID(), UUID.randomUUID(), List.of());
        List<NodeRef> nodes = new java.util.ArrayList<>();
        for (int i = 0; i < 101; i++) {
            nodes.add(new NodeRef(ResourceType.FOLDER, UUID.randomUUID()));
        }

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.resolvePage(
                subject, ResourceType.FOLDER, nodes, Map.of()))
                .isInstanceOf(br.com.fusionlf.ecm.accesscontrol.api.exception.TooManyGrantsException.class);
    }

    @Test
    void whenAncestorGrantsDifferentCompany_thenIgnored() {
        UUID company = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID node = UUID.randomUUID();
        UUID ancestor = UUID.randomUUID();
        NodeGrant foreign = NodeGrantFake.fakeDomain(UUID.randomUUID(), ancestor, user,
                PermissionLevel.MANAGE);
        NodeSubject subject = new NodeSubject(company, user, List.of());

        EffectivePermission result = NodePermissionResolver.resolve(
                subject, PathNodeFake.fake(node, true),
                List.of(PathNodeFake.fake(ancestor, true)), List.of(foreign));

        assertThat(result.level()).isNull();
    }
}
