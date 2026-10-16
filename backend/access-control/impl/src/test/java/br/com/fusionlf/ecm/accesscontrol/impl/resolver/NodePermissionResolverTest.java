package br.com.fusionlf.ecm.accesscontrol.impl.resolver;

import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NodePermissionResolverTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID G1 = UUID.randomUUID();
    private static final UUID G2 = UUID.randomUUID();

    private NodeSubject subject() {
        return new NodeSubject(COMPANY, USER, List.of(G1, G2));
    }

    private NodeGrant grant(UUID resourceId, UUID subjectUserId, UUID subjectGroupId,
                            boolean everyone, PermissionLevel level) {
        return NodeGrant.of(COMPANY, ResourceType.FOLDER, resourceId,
                subjectUserId, subjectGroupId, everyone, level, UUID.randomUUID());
    }

    private NodeGrant baseline(UUID resourceId, PermissionLevel level) {
        NodeGrant grant = grant(resourceId, null, null, true, level);
        grant.setGrantOrigin(GrantOrigin.ROOT_BASELINE);
        return grant;
    }

    private PathNode node(UUID id, boolean inherit) {
        return new PathNode(id, 0, inherit);
    }

    @Test
    void whenOwnAndAncestorGrants_thenReturnMaxLevel() {
        UUID nodeId = UUID.randomUUID();
        UUID ancestorId = UUID.randomUUID();
        List<NodeGrant> grants = List.of(
                grant(nodeId, USER, null, false, PermissionLevel.READ),
                grant(nodeId, null, G2, false, PermissionLevel.MANAGE),
                grant(ancestorId, null, G1, false, PermissionLevel.WRITE));

        EffectivePermission result = NodePermissionResolver.resolve(
                subject(), node(nodeId, true), List.of(node(ancestorId, true)), grants);

        assertThat(result.level()).isEqualTo(PermissionLevel.MANAGE);
        assertThat(result.inherited()).isFalse();
        assertThat(result.sourceResourceId()).isEqualTo(nodeId);
    }

    @Test
    void whenNodeBreakInheritance_thenIgnoreAncestors() {
        UUID nodeId = UUID.randomUUID();
        UUID ancestorId = UUID.randomUUID();
        List<NodeGrant> grants = List.of(
                grant(nodeId, USER, null, false, PermissionLevel.READ),
                grant(ancestorId, null, G2, false, PermissionLevel.MANAGE));

        EffectivePermission result = NodePermissionResolver.resolve(
                subject(), node(nodeId, false), List.of(node(ancestorId, true)), grants);

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isFalse();
        assertThat(result.sourceResourceId()).isEqualTo(nodeId);
    }

    @Test
    void whenAncestorBreak_thenStopAtAncestorInclusive() {
        UUID nodeId = UUID.randomUUID();
        UUID ancestorA = UUID.randomUUID();
        UUID ancestorB = UUID.randomUUID();
        List<NodeGrant> grants = List.of(
                grant(ancestorB, null, null, true, PermissionLevel.MANAGE),
                grant(ancestorA, null, null, true, PermissionLevel.READ));

        EffectivePermission result = NodePermissionResolver.resolve(
                subject(), node(nodeId, true),
                List.of(node(ancestorA, false), node(ancestorB, true)), grants);

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isTrue();
        assertThat(result.sourceResourceId()).isEqualTo(ancestorA);
    }

    @Test
    void whenNoGrant_thenReturnNullLevel() {
        UUID nodeId = UUID.randomUUID();
        EffectivePermission result = NodePermissionResolver.resolve(
                subject(), node(nodeId, true), List.of(), List.of());

        assertThat(result.level()).isNull();
        assertThat(result.inherited()).isFalse();
        assertThat(result.sourceResourceId()).isNull();
    }

    @Test
    void whenWinnerIsAncestor_thenInheritedTrueAndSourceSet() {
        UUID nodeId = UUID.randomUUID();
        UUID ancestorId = UUID.randomUUID();
        List<NodeGrant> grants = List.of(
                grant(ancestorId, null, null, true, PermissionLevel.READ));

        EffectivePermission result = NodePermissionResolver.resolve(
                subject(), node(nodeId, true), List.of(node(ancestorId, true)), grants);

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isTrue();
        assertThat(result.sourceResourceId()).isEqualTo(ancestorId);
    }

    // ---------------------------------------------------------------- B5.3 inclusive break / determinism

    @Test
    @DisplayName("first closed ancestor participates and its grant wins over a lower ancestor grant")
    void whenBreakAncestorHasGrant_thenBreakAncestorIsSource() {
        UUID nodeId = UUID.randomUUID();
        UUID parent = UUID.randomUUID();
        UUID closed = UUID.randomUUID();
        List<NodeGrant> grants = List.of(
                grant(parent, null, null, true, PermissionLevel.MANAGE),
                grant(closed, null, null, true, PermissionLevel.READ));

        EffectivePermission result = NodePermissionResolver.resolve(subject(), node(nodeId, true),
                List.of(node(parent, true), node(closed, false)), grants);

        assertThat(result.level()).isEqualTo(PermissionLevel.MANAGE);
        assertThat(result.sourceResourceId()).isEqualTo(parent);
    }

    @Test
    @DisplayName("grandparent grant beyond the break never contributes")
    void whenGrandparentGrantIsStronger_thenItIsIgnored() {
        UUID nodeId = UUID.randomUUID();
        UUID closed = UUID.randomUUID();
        UUID grandparent = UUID.randomUUID();
        List<NodeGrant> grants = List.of(grant(grandparent, null, null, true, PermissionLevel.MANAGE));

        EffectivePermission result = NodePermissionResolver.resolve(subject(), node(nodeId, true),
                List.of(node(closed, false), node(grandparent, true)), grants);

        assertThat(result.level()).isNull();
        assertThat(result.sourceResourceId()).isNull();
        assertThat(result.inherited()).isFalse();
    }

    @Test
    @DisplayName("closed node only evaluates its own grants")
    void whenNodeIsClosed_thenAncestorGrantIsIgnored() {
        UUID nodeId = UUID.randomUUID();
        UUID ancestorId = UUID.randomUUID();
        List<NodeGrant> grants = List.of(grant(ancestorId, null, null, true, PermissionLevel.MANAGE));

        EffectivePermission result = NodePermissionResolver.resolve(subject(), node(nodeId, false),
                List.of(node(ancestorId, true)), grants);

        assertThat(result.level()).isNull();
        assertThat(result.sourceResourceId()).isNull();
    }

    @Test
    @DisplayName("equal levels resolve to the nearest node (deterministic source)")
    void whenLevelsAreEqual_thenNearestNodeIsSource() {
        UUID nodeId = UUID.randomUUID();
        UUID parent = UUID.randomUUID();
        UUID root = UUID.randomUUID();
        List<NodeGrant> grants = List.of(
                grant(nodeId, null, null, true, PermissionLevel.READ),
                grant(parent, null, null, true, PermissionLevel.READ),
                grant(root, null, null, true, PermissionLevel.READ));

        EffectivePermission result = NodePermissionResolver.resolve(subject(), node(nodeId, true),
                List.of(node(parent, true), node(root, true)), grants);

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.sourceResourceId()).isEqualTo(nodeId);
        assertThat(result.inherited()).isFalse();
    }

    @Test
    @DisplayName("tie between two ancestors resolves to the closest ancestor")
    void whenAncestorsAreTied_thenClosestAncestorIsSource() {
        UUID nodeId = UUID.randomUUID();
        UUID parent = UUID.randomUUID();
        UUID root = UUID.randomUUID();
        List<NodeGrant> grants = List.of(
                grant(parent, null, null, true, PermissionLevel.MANAGE),
                grant(root, null, null, true, PermissionLevel.MANAGE));

        EffectivePermission result = NodePermissionResolver.resolve(subject(), node(nodeId, true),
                List.of(node(parent, true), node(root, true)), grants);

        assertThat(result.sourceResourceId()).isEqualTo(parent);
        assertThat(result.inherited()).isTrue();
    }

    @Test
    @DisplayName("cross-type chain: folder ancestor grant applies to a document node")
    void whenDocumentInheritsFromFolder_thenFolderGrantApplies() {
        UUID documentId = UUID.randomUUID();
        UUID folderId = UUID.randomUUID();
        NodeGrant folderGrant = NodeGrant.of(COMPANY, ResourceType.FOLDER, folderId,
                USER, null, false, PermissionLevel.READ, UUID.randomUUID());

        EffectivePermission result = NodePermissionResolver.resolve(subject(),
                node(documentId, true), List.of(node(folderId, true)), List.of(folderGrant));

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isTrue();
        assertThat(result.sourceResourceId()).isEqualTo(folderId);
    }

    @Test
    @DisplayName("group subject resolves only while the group is active in the subject")
    void whenSubjectHasNoActiveGroup_thenGroupGrantIsIgnored() {
        UUID nodeId = UUID.randomUUID();
        UUID subjectUserId = UUID.randomUUID();
        NodeSubject solo = new NodeSubject(COMPANY, subjectUserId, List.of());
        NodeGrant groupGrant = NodeGrant.of(COMPANY, ResourceType.FOLDER, nodeId,
                null, G1, false, PermissionLevel.MANAGE, UUID.randomUUID());

        EffectivePermission result = NodePermissionResolver.resolve(
                solo, node(nodeId, true), List.of(), List.of(groupGrant));

        assertThat(result.level()).isNull();
    }

    // ---------------------------------------------------------------- BE-02 root baseline (node-local)

    @Test
    @DisplayName("BE-02: a ROOT_BASELINE grant on an ANCESTOR is ignored (does not propagate to content)")
    void whenRootBaselineOnAncestor_thenIgnored() {
        UUID childId = UUID.randomUUID();
        UUID rootId = UUID.randomUUID();
        List<NodeGrant> grants = List.of(baseline(rootId, PermissionLevel.WRITE));

        EffectivePermission result = NodePermissionResolver.resolve(
                subject(), node(childId, true), List.of(node(rootId, false)), grants);

        assertThat(result.level()).isNull();
        assertThat(result.sourceResourceId()).isNull();
        assertThat(result.inherited()).isFalse();
    }

    @Test
    @DisplayName("BE-02: a ROOT_BASELINE grant on the TARGET itself is applied")
    void whenRootBaselineOnTarget_thenApplied() {
        UUID rootId = UUID.randomUUID();
        List<NodeGrant> grants = List.of(baseline(rootId, PermissionLevel.WRITE));

        EffectivePermission result = NodePermissionResolver.resolve(
                subject(), node(rootId, false), List.of(), grants);

        assertThat(result.level()).isEqualTo(PermissionLevel.WRITE);
        assertThat(result.sourceResourceId()).isEqualTo(rootId);
        assertThat(result.inherited()).isFalse();
    }

    @Test
    @DisplayName("BE-02: a child with its own grant resolves by its own grant, not by the ignored ancestor baseline")
    void whenChildHasOwnGrantAndAncestorBaseline_thenOwnGrantWins() {
        UUID childId = UUID.randomUUID();
        UUID rootId = UUID.randomUUID();
        List<NodeGrant> grants = List.of(
                baseline(rootId, PermissionLevel.WRITE),
                grant(childId, USER, null, false, PermissionLevel.READ));

        EffectivePermission result = NodePermissionResolver.resolve(
                subject(), node(childId, true), List.of(node(rootId, false)), grants);

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.sourceResourceId()).isEqualTo(childId);
        assertThat(result.inherited()).isFalse();
    }

    @Test
    @DisplayName("BE-02: a plain MANUAL EVERYONE grant on an ancestor still propagates (only ROOT_BASELINE is node-local)")
    void whenManualEveryoneOnAncestor_thenStillPropagates() {
        UUID childId = UUID.randomUUID();
        UUID rootId = UUID.randomUUID();
        NodeGrant manual = grant(rootId, null, null, true, PermissionLevel.READ);
        manual.setGrantOrigin(GrantOrigin.MANUAL);

        EffectivePermission result = NodePermissionResolver.resolve(
                subject(), node(childId, true), List.of(node(rootId, false)), List.of(manual));

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.sourceResourceId()).isEqualTo(rootId);
        assertThat(result.inherited()).isTrue();
    }

    @Test
    void whenSubjectOrNodeIsNull_thenReject() {
        assertThatThrownBy(() -> NodePermissionResolver.resolve(null, node(UUID.randomUUID(), true),
                List.of(), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NodePermissionResolver.resolve(subject(), null,
                List.of(), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
