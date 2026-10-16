package br.com.fusionlf.ecm.accesscontrol.impl.resolver;

import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.impl.acl.AclChainBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure fold of an already assembled {@link AclChainBuilder.Chain} (SPEC §4.7).
 *
 * <p>The chain is inclusive and nearest-first: the builder guarantees that the first closed
 * ancestor participates and that grand-parents beyond the break were already dropped, so this
 * class only has to pick the winning level. Ties are resolved deterministically in favour of the
 * closest node (strictly greater wins), which makes {@code sourceResourceId} and
 * {@code inherited} reproducible.</p>
 */
public final class NodePermissionResolver {

    private NodePermissionResolver() {
    }

    /**
     * Resolves the effective permission by folding the inclusive chain nearest-first.
     *
     * @param chain          inclusive chain built by {@link AclChainBuilder}
     * @param grantsByResource company-scoped grants indexed by resource id
     */
    public static EffectivePermission resolve(NodeSubject subject, AclChainBuilder.Chain chain,
                                              Map<UUID, List<NodeGrant>> grantsByResource) {
        if (subject == null) {
            throw new IllegalArgumentException("NodePermissionResolver subject is required");
        }
        if (chain == null) {
            throw new IllegalArgumentException("NodePermissionResolver chain is required");
        }
        Map<UUID, List<NodeGrant>> grants = grantsByResource == null ? Map.of() : grantsByResource;

        PermissionLevel best = null;
        UUID source = null;
        for (PathNode node : chain.nodes()) {
            PermissionLevel level = maxFor(node.id(), chain.targetId(), subject, grants.get(node.id()));
            if (level != null && (best == null || level.value() > best.value())) {
                best = level;
                source = node.id();
            }
        }
        if (best == null) {
            return new EffectivePermission(null, false, null);
        }
        boolean inherited = !chain.targetId().equals(source);
        return new EffectivePermission(best, inherited, source);
    }

    /**
     * Convenience overload for callers that already hold a flat grant list. Chain assembly still
     * happens in exactly one place: {@link AclChainBuilder}.
     */
    public static EffectivePermission resolve(NodeSubject subject, PathNode node,
                                              List<PathNode> ancestors, List<NodeGrant> grants) {
        if (node == null) {
            throw new IllegalArgumentException("NodePermissionResolver node is required");
        }
        AclChainBuilder.Chain chain = AclChainBuilder.of(null)
                .chain(node.id(), ancestors, node.inheritPermissions());
        Map<UUID, List<NodeGrant>> indexed = new LinkedHashMap<>();
        for (NodeGrant grant : grants == null ? List.<NodeGrant>of() : grants) {
            if (grant != null && grant.getResourceId() != null) {
                indexed.computeIfAbsent(grant.getResourceId(), key -> new ArrayList<>()).add(grant);
            }
        }
        return resolve(subject, chain, indexed);
    }

    /**
     * Highest level the given node's grants give the subject.
     *
     * <p><strong>BE-02 / ADR-024 — the root baseline is node-local.</strong> A grant with
     * {@code grant_origin = ROOT_BASELINE} is evaluated only when the node being folded IS the
     * resolved target ({@code nodeId == targetId}). On an ancestor the grant is skipped entirely, so
     * a {@code WRITE} baseline on the root does not grant {@code WRITE} (nor {@code READ}) on the
     * corporate content below it. This is the single point where non-propagation is decided; every
     * other grant keeps the original propagating behaviour (C1).</p>
     */
    private static PermissionLevel maxFor(UUID nodeId, UUID targetId, NodeSubject subject,
                                          List<NodeGrant> grants) {
        if (subject.companyId() == null || nodeId == null || grants == null) {
            return null;
        }
        boolean isTarget = nodeId.equals(targetId);
        PermissionLevel best = null;
        for (NodeGrant grant : grants) {
            if (grant == null || grant.getLevel() == null) {
                continue;
            }
            if (grant.getGrantOrigin() == GrantOrigin.ROOT_BASELINE && !isTarget) {
                // System-owned baseline of the root: never enters the fold of an ancestor.
                continue;
            }
            if (!subject.companyId().equals(grant.getCompanyId())) {
                continue;
            }
            if (!nodeId.equals(grant.getResourceId())) {
                continue;
            }
            if (!appliesTo(grant, subject)) {
                continue;
            }
            if (best == null || grant.getLevel().value() > best.value()) {
                best = grant.getLevel();
            }
        }
        return best;
    }

    private static boolean appliesTo(NodeGrant grant, NodeSubject subject) {
        if (grant.isSubjectEveryone()) {
            return true;
        }
        if (grant.getSubjectUserId() != null && grant.getSubjectUserId().equals(subject.companyUserId())) {
            return true;
        }
        return grant.getSubjectGroupId() != null
                && subject.activeGroupIds().contains(grant.getSubjectGroupId());
    }
}
