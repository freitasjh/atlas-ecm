package br.com.fusionlf.ecm.accesscontrol.impl.acl;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.TooManyGrantsException;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AclChainBuilderTest {

    private static final UUID COMPANY = UUID.fromString("c0000000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_USER = UUID.fromString("c0000000-0000-4000-8000-000000000002");

    @Mock
    private NodeGrantRepository repository;

    private AclChainBuilder builder;

    @BeforeEach
    void setUp() {
        builder = AclChainBuilder.of(repository);
    }

    // ---------------------------------------------------------------- MT-B5.3-01 nearest-first + inclusive break

    @Test
    @DisplayName("nearest-first: target is first, closest ancestor next, root last")
    void whenChainIsBuilt_thenTargetThenNearestAncestorThenRoot() {
        UUID target = UUID.randomUUID();
        UUID parent = UUID.randomUUID();
        UUID root = UUID.randomUUID();

        AclChainBuilder.Chain chain = builder.chain(ResourceType.DOCUMENT, target,
                List.of(new PathNode(parent, 2, true), new PathNode(root, 1, true)), true);

        assertThat(chain.targetId()).isEqualTo(target);
        assertThat(chain.nodes()).extracting(PathNode::id)
                .containsExactly(target, parent, root);
        assertThat(chain.participantIds()).containsExactly(target, parent, root);
        assertThat(chain.closed()).isFalse();
    }

    @Test
    @DisplayName("first inherit=false ancestor participates (inclusive break)")
    void whenFirstAncestorIsClosed_thenItParticipates() {
        UUID target = UUID.randomUUID();
        UUID closed = UUID.randomUUID();

        AclChainBuilder.Chain chain = builder.chain(ResourceType.FOLDER, target,
                List.of(new PathNode(closed, 1, false)), true);

        assertThat(chain.closed()).isTrue();
        assertThat(chain.participantIds()).containsExactly(target, closed);
    }

    @Test
    @DisplayName("grandparent beyond the break never participates")
    void whenAncestorIsClosed_thenGrandparentIsExcluded() {
        UUID target = UUID.randomUUID();
        UUID parent = UUID.randomUUID();
        UUID grandparent = UUID.randomUUID();
        UUID root = UUID.randomUUID();

        AclChainBuilder.Chain chain = builder.chain(ResourceType.FOLDER, target,
                List.of(new PathNode(parent, 3, true), new PathNode(grandparent, 2, false),
                        new PathNode(root, 1, true)), true);

        assertThat(chain.participantIds()).containsExactly(target, parent, grandparent);
        assertThat(chain.participantIds()).doesNotContain(root);
    }

    @Test
    @DisplayName("closed target uses only its own grant")
    void whenTargetIsClosed_thenOnlyOwnNodeParticipates() {
        UUID target = UUID.randomUUID();
        UUID parent = UUID.randomUUID();
        UUID root = UUID.randomUUID();

        AclChainBuilder.Chain chain = builder.chain(ResourceType.DOCUMENT, target,
                List.of(new PathNode(parent, 2, true), new PathNode(root, 1, true)), false);

        assertThat(chain.closed()).isTrue();
        assertThat(chain.participantIds()).containsExactly(target);
    }

    @Test
    @DisplayName("cross-type folder ancestors of a document share the same window")
    void whenDocumentHasFolderAncestors_thenChainIsCrossType() {
        UUID document = UUID.randomUUID();
        UUID folder = UUID.randomUUID();
        UUID root = UUID.randomUUID();

        AclChainBuilder.Chain chain = builder.chain(ResourceType.DOCUMENT, document,
                List.of(new PathNode(folder, 1, true), new PathNode(root, 0, false)), true);

        assertThat(chain.type()).isEqualTo(ResourceType.DOCUMENT);
        assertThat(chain.participantIds()).containsExactly(document, folder, root);
        assertThat(builder.windows(chain.participantIds())).hasSize(1);
    }

    // ---------------------------------------------------------------- snapshot validation (fail-closed)

    @Test
    void whenAncestorSnapshotIsNull_thenFailClosed503() {
        UUID target = UUID.randomUUID();

        assertUnavailable(() -> builder.chain(ResourceType.DOCUMENT, target, null, true),
                "ACL inheritance snapshot is unavailable");
    }

    @Test
    void whenAncestorSnapshotHasNullNode_thenFailClosed503() {
        UUID target = UUID.randomUUID();
        List<PathNode> invalid = new ArrayList<>();
        invalid.add(new PathNode(UUID.randomUUID(), 1, true));
        invalid.add(null);

        assertUnavailable(() -> builder.chain(ResourceType.DOCUMENT, target, invalid, true),
                "ACL inheritance snapshot is invalid");
    }

    @Test
    void whenAncestorSnapshotContainsTargetItself_thenFailClosed503() {
        UUID target = UUID.randomUUID();

        assertUnavailable(() -> builder.chain(ResourceType.DOCUMENT, target,
                List.of(new PathNode(target, 1, true)), true), "ACL inheritance snapshot is invalid");
    }

    @Test
    void whenAncestorSnapshotHasDuplicatedNode_thenFailClosed503() {
        UUID target = UUID.randomUUID();
        UUID repeated = UUID.randomUUID();

        assertUnavailable(() -> builder.chain(ResourceType.DOCUMENT, target,
                List.of(new PathNode(repeated, 2, true), new PathNode(repeated, 1, true)), true),
                "ACL inheritance snapshot is invalid");
    }

    // ---------------------------------------------------------------- MT-B5.3-02 limit 100/101 + query count

    @Test
    @DisplayName("100 candidates in a single window resolve with exactly one grant query")
    void whenBatchHas100NodesInOneWindow_thenOneGrantQuery() {
        List<NodeRef> refs = new ArrayList<>();
        Map<UUID, List<PathNode>> chains = new LinkedHashMap<>();
        Map<UUID, Boolean> flags = new LinkedHashMap<>();
        for (int i = 0; i < 100; i++) {
            UUID id = UUID.randomUUID();
            refs.add(new NodeRef(ResourceType.DOCUMENT, id));
            chains.put(id, List.of());
            flags.put(id, true);
        }
        doReturn(List.of()).when(repository).findByResourceIdsInAndCompany(any(), anyList());

        AclChainBuilder.Batch batch = builder.batch(ResourceType.DOCUMENT, refs, chains, flags);
        builder.loadGrants(COMPANY, batch.participantIds());

        assertThat(batch.nodeIds()).hasSize(AclChainBuilder.MAX_BATCH_NODES);
        assertThat(batch.windowCount()).isOne();
        assertThat(batch.participantIds()).hasSize(100);
        verify(repository, times(1)).findByResourceIdsInAndCompany(any(), anyList());
    }

    @Test
    @DisplayName("101 nodes violate MAX_BATCH_NODES and are rejected before any query")
    void whenBatchHas101Nodes_thenLimitViolation() {
        List<NodeRef> refs = new ArrayList<>();
        Map<UUID, List<PathNode>> chains = new LinkedHashMap<>();
        Map<UUID, Boolean> flags = new LinkedHashMap<>();
        for (int i = 0; i < 101; i++) {
            UUID id = UUID.randomUUID();
            refs.add(new NodeRef(ResourceType.DOCUMENT, id));
            chains.put(id, List.of());
            flags.put(id, true);
        }

        assertThatThrownBy(() -> builder.batch(ResourceType.DOCUMENT, refs, chains, flags))
                .isInstanceOf(TooManyGrantsException.class)
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(422));
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("every window issues exactly one query: no per-item query (zero N+1)")
    void whenParticipantsSpanTwoWindows_thenExactlyTwoGrantQueries() {
        List<NodeRef> refs = new ArrayList<>();
        Map<UUID, List<PathNode>> chains = new LinkedHashMap<>();
        Map<UUID, Boolean> flags = new LinkedHashMap<>();
        for (int i = 0; i < 30; i++) {
            UUID id = UUID.randomUUID();
            List<PathNode> ancestors = new ArrayList<>();
            for (int depth = 1; depth <= 5; depth++) {
                ancestors.add(new PathNode(UUID.randomUUID(), depth, true));
            }
            refs.add(new NodeRef(ResourceType.FOLDER, id));
            chains.put(id, ancestors);
            flags.put(id, true);
        }
        doReturn(List.of()).when(repository).findByResourceIdsInAndCompany(any(), anyList());

        AclChainBuilder.Batch batch = builder.batch(ResourceType.FOLDER, refs, chains, flags);
        Map<UUID, List<NodeGrant>> grants = builder.loadGrants(COMPANY, batch.participantIds());

        assertThat(batch.participantIds()).hasSize(180);
        assertThat(batch.windowCount()).isEqualTo(2);
        assertThat(grants).isEmpty();
        verify(repository, times(2)).findByResourceIdsInAndCompany(any(), anyList());
    }

    @Test
    void whenWindowHasNoIds_thenNoQueryIsIssued() {
        assertThat(builder.loadGrants(COMPANY, List.of())).isEmpty();

        verifyNoInteractions(repository);
    }

    @Test
    void whenRepositoryIsMissing_thenFailClosed503() {
        AclChainBuilder offline = AclChainBuilder.of(null);

        assertUnavailable(() -> offline.loadGrants(COMPANY, List.of(UUID.randomUUID())),
                "ACL grant repository is unavailable");
    }

    @Test
    void whenRepositoryReturnsNull_thenFailClosed503() {
        UUID id = UUID.randomUUID();
        doReturn(null).when(repository).findByResourceIdsInAndCompany(COMPANY, List.of(id));

        assertUnavailable(() -> builder.loadGrants(COMPANY, List.of(id)),
                "ACL grant repository returned an inconsistent snapshot");
    }

    @Test
    void whenCompanyScopeIsMissing_thenFailClosed503WithoutQuery() {
        assertUnavailable(() -> builder.loadGrants(null, List.of(UUID.randomUUID())),
                "ACL tenant scope is required");

        verifyNoInteractions(repository);
    }

    @Test
    void whenWindowExceedsTenWindows_thenFailClosed503() {
        List<NodeRef> refs = new ArrayList<>();
        Map<UUID, List<PathNode>> chains = new LinkedHashMap<>();
        Map<UUID, Boolean> flags = new LinkedHashMap<>();
        for (int i = 0; i < AclChainBuilder.MAX_BATCH_NODES; i++) {
            UUID id = UUID.randomUUID();
            List<PathNode> ancestors = new ArrayList<>();
            for (int depth = 1; depth <= 10; depth++) {
                ancestors.add(new PathNode(UUID.randomUUID(), depth, true));
            }
            refs.add(new NodeRef(ResourceType.FOLDER, id));
            chains.put(id, ancestors);
            flags.put(id, true);
        }

        assertUnavailable(() -> builder.batch(ResourceType.FOLDER, refs, chains, flags),
                "ACL batch budget exceeded");
    }

    @Test
    void whenExactlyTenWindows_thenBudgetIsRespected() {
        List<NodeRef> refs = new ArrayList<>();
        Map<UUID, List<PathNode>> chains = new LinkedHashMap<>();
        Map<UUID, Boolean> flags = new LinkedHashMap<>();
        for (int i = 0; i < AclChainBuilder.MAX_BATCH_NODES; i++) {
            UUID id = UUID.randomUUID();
            List<PathNode> ancestors = new ArrayList<>();
            for (int depth = 1; depth <= 9; depth++) {
                ancestors.add(new PathNode(UUID.randomUUID(), depth, true));
            }
            refs.add(new NodeRef(ResourceType.FOLDER, id));
            chains.put(id, ancestors);
            flags.put(id, true);
        }

        AclChainBuilder.Batch batch = builder.batch(ResourceType.FOLDER, refs, chains, flags);

        assertThat(batch.participantIds()).hasSize(1000);
        assertThat(batch.windowCount()).isEqualTo(AclChainBuilder.MAX_BATCH_WINDOWS);
    }

    // ---------------------------------------------------------------- phantom UUID / incomplete snapshot

    @Test
    @DisplayName("phantom UUID without inheritance flag is fail-closed, never permissive")
    void whenInheritFlagIsMissingForNode_thenFailClosed503() {
        UUID real = UUID.randomUUID();
        UUID phantom = UUID.randomUUID();
        List<NodeRef> refs = List.of(new NodeRef(ResourceType.DOCUMENT, real),
                new NodeRef(ResourceType.DOCUMENT, phantom));
        Map<UUID, List<PathNode>> chains = Map.of(real, List.of(), phantom, List.of());
        Map<UUID, Boolean> flags = new HashMap<>();
        flags.put(real, true);

        assertUnavailable(() -> builder.batch(ResourceType.DOCUMENT, refs, chains, flags),
                "ACL inheritance snapshot is incomplete");
    }

    @Test
    void whenInheritFlagValueIsNull_thenFailClosed503() {
        UUID node = UUID.randomUUID();
        Map<UUID, Boolean> flags = new HashMap<>();
        flags.put(node, null);

        assertUnavailable(() -> builder.batch(ResourceType.DOCUMENT, List.of(new NodeRef(
                ResourceType.DOCUMENT, node)), Map.of(node, List.of()), flags),
                "ACL inheritance snapshot is incomplete");
    }

    @Test
    void whenAncestorChainIsMissingForNode_thenFailClosed503() {
        UUID node = UUID.randomUUID();

        assertUnavailable(() -> builder.batch(ResourceType.DOCUMENT,
                List.of(new NodeRef(ResourceType.DOCUMENT, node)), Map.of(), Map.of(node, true)),
                "ACL inheritance snapshot is incomplete");
    }

    @Test
    void whenSnapshotArgumentIsNull_thenFailClosed503() {
        UUID node = UUID.randomUUID();

        assertUnavailable(() -> builder.batch(ResourceType.DOCUMENT,
                List.of(new NodeRef(ResourceType.DOCUMENT, node)), null, Map.of(node, true)),
                "ACL inheritance snapshot is unavailable");
        assertUnavailable(() -> builder.batch(ResourceType.DOCUMENT,
                List.of(new NodeRef(ResourceType.DOCUMENT, node)), Map.of(node, List.of()), null),
                "ACL inheritance snapshot is unavailable");
    }

    @Test
    void whenNodeRefIsNullOrIdIsNull_thenFailClosed503() {
        UUID node = UUID.randomUUID();

        assertUnavailable(() -> builder.batch(ResourceType.DOCUMENT,
                Collections.singletonList((NodeRef) null), Map.of(), Map.of()),
                "ACL batch node is invalid");
        assertUnavailable(() -> builder.chain(ResourceType.DOCUMENT, null, List.of(), true),
                "ACL target is invalid");
        assertUnavailable(() -> builder.chain(null, node, List.of(), true), "ACL target is invalid");
    }

    @Test
    void whenEmptyBatch_thenNoChainAndNoQuery() {
        AclChainBuilder.Batch batch = builder.batch(ResourceType.DOCUMENT, List.of(), Map.of(), Map.of());

        assertThat(batch.nodeIds()).isEmpty();
        assertThat(batch.chainsByNode()).isEmpty();
        assertThat(batch.windowCount()).isZero();
    }

    // ---------------------------------------------------------------- company scope on every window

    @Test
    void whenGrantsAreLoaded_thenEveryWindowIsScopedByCompany() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        doReturn(List.of(grant(COMPANY, first, PermissionLevel.READ),
                grant(COMPANY, second, PermissionLevel.MANAGE)))
                .when(repository).findByResourceIdsInAndCompany(COMPANY, List.of(first, second));

        Map<UUID, List<NodeGrant>> result = builder.loadGrants(COMPANY, List.of(first, second));

        assertThat(result).containsOnlyKeys(first, second);
        assertThat(result.get(first)).extracting(NodeGrant::getLevel)
                .containsExactly(PermissionLevel.READ);
        assertThat(result.get(second)).extracting(NodeGrant::getLevel)
                .containsExactly(PermissionLevel.MANAGE);
        verify(repository, times(1)).findByResourceIdsInAndCompany(COMPANY, List.of(first, second));
    }

    private NodeGrantEntity grant(UUID companyId, UUID resourceId, PermissionLevel level) {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setCompanyId(companyId);
        entity.setResourceType(ResourceType.DOCUMENT);
        entity.setResourceId(resourceId);
        entity.setSubjectUserId(COMPANY_USER);
        entity.setLevel(level.value());
        return entity;
    }

    private void assertUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable action,
                                   String message) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo(message);
                });
    }
}
