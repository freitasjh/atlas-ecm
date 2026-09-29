package br.com.fusionlf.ecm.accesscontrol.impl.acl;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.TooManyGrantsException;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.mapper.NodeGrantDomainMapper;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Single assembly point for the ACL evaluation chain (SPEC §4.7 / RF-SEC-10, RF-SEC-11).
 *
 * <p>Responsibilities, all in one place so no caller can diverge:</p>
 * <ol>
 *   <li><b>Inclusive nearest-first chain</b> - {@code target -> closest ancestor -> ... -> root}.
 *       The first ancestor with {@code inherit=false} participates and stops the walk; every
 *       grand-parent beyond the break is excluded. A closed target uses only its own grant.</li>
 *   <li><b>Budget</b> - at most {@link #MAX_BATCH_NODES} nodes per batch and
 *       {@link #MAX_BATCH_WINDOWS} windows of at most {@link #MAX_BATCH_IDS} ids, so no
 *       {@code IN} list is ever unbounded.</li>
 *   <li><b>Zero N+1</b> - grants are fetched once per window, scoped by company, never per item.</li>
 *   <li><b>Fail-closed</b> - an absent, incomplete or inconsistent snapshot answers 503.
 *       A phantom id is never treated as permissive inheritance.</li>
 * </ol>
 */
public final class AclChainBuilder {

    /** Maximum number of nodes resolved by a single batch operation (RF-SEC-10). */
    public static final int MAX_BATCH_NODES = 100;

    /** Maximum number of {@code IN} ids of a single grant query. */
    public static final int MAX_BATCH_IDS = 100;

    /** Conservative budget of 10 windows / 1.000 candidates per operation (RF-SEC-10). */
    public static final int MAX_BATCH_WINDOWS = 10;

    private static final NodeGrantDomainMapper MAPPER = NodeGrantDomainMapper.of();

    private final NodeGrantRepository repository;

    private AclChainBuilder(NodeGrantRepository repository) {
        this.repository = repository;
    }

    public static AclChainBuilder of(NodeGrantRepository repository) {
        return new AclChainBuilder(repository);
    }

    /**
     * Inclusive chain for a single target. {@code ancestors} must be ordered nearest-first;
     * a violation is an invalid snapshot and fails closed.
     */
    public Chain chain(ResourceType type, UUID targetId, List<PathNode> ancestors, boolean inherit) {
        if (type == null) {
            throw unavailable("ACL target is invalid");
        }
        return assemble(type, targetId, validateAncestors(targetId, ancestors), inherit);
    }

    /**
     * Same inclusive chain, but the inheritance flag is read lazily. The snapshot is validated
     * first, so an invalid request never reaches the database.
     */
    public Chain chain(ResourceType type, UUID targetId, List<PathNode> ancestors,
                       BooleanSupplier inheritFlag) {
        if (type == null) {
            throw unavailable("ACL target is invalid");
        }
        List<PathNode> validated = validateAncestors(targetId, ancestors);
        if (inheritFlag == null) {
            throw unavailable("ACL inheritance state is unavailable");
        }
        return assemble(type, targetId, validated, inheritFlag.getAsBoolean());
    }

    /**
     * Same inclusive chain without a resource type, for callers that already own the type
     * (the type does not influence the chain shape).
     */
    public Chain chain(UUID targetId, List<PathNode> ancestors, boolean inherit) {
        return assemble(null, targetId, validateAncestors(targetId, ancestors), inherit);
    }

    private Chain assemble(ResourceType type, UUID targetId, List<PathNode> validated, boolean inherit) {
        List<PathNode> nodes = new ArrayList<>(validated.size() + 1);
        nodes.add(new PathNode(targetId, 0, inherit));
        boolean closed = !inherit;
        if (!closed) {
            for (PathNode ancestor : validated) {
                nodes.add(ancestor);
                if (!ancestor.inheritPermissions()) {
                    closed = true;
                    break;
                }
            }
        }
        List<PathNode> chain = List.copyOf(nodes);
        List<UUID> participants = new ArrayList<>(chain.size());
        for (PathNode node : chain) {
            participants.add(node.id());
        }
        return new Chain(type, targetId, closed, chain, List.copyOf(participants));
    }

    /**
     * Inclusive chains for a whole page plus the deduplicated participant set used to load grants.
     */
    public Batch batch(ResourceType type, List<NodeRef> nodes,
                       Map<UUID, List<PathNode>> ancestorsByNode, Map<UUID, Boolean> inheritFlags) {
        if (type == null) {
            throw unavailable("ACL target is invalid");
        }
        if (ancestorsByNode == null || inheritFlags == null) {
            throw unavailable("ACL inheritance snapshot is unavailable");
        }
        List<NodeRef> refs = nodes == null ? List.of() : new ArrayList<>(nodes);
        if (refs.size() > MAX_BATCH_NODES) {
            throw new TooManyGrantsException("Batch limited to " + MAX_BATCH_NODES + " nodes");
        }
        Map<UUID, Chain> chainsByNode = new LinkedHashMap<>();
        Set<UUID> participants = new LinkedHashSet<>();
        for (NodeRef ref : refs) {
            if (ref == null || ref.id() == null) {
                throw unavailable("ACL batch node is invalid");
            }
            if (!ancestorsByNode.containsKey(ref.id())) {
                throw unavailable("ACL inheritance snapshot is incomplete");
            }
            Boolean inherit = inheritFlags.get(ref.id());
            if (inherit == null) {
                throw unavailable("ACL inheritance snapshot is incomplete");
            }
            Chain chain = chain(type, ref.id(), ancestorsByNode.get(ref.id()), inherit);
            chainsByNode.put(ref.id(), chain);
            participants.addAll(chain.participantIds());
        }
        List<UUID> participantIds = List.copyOf(participants);
        int windowCount = windowCount(participantIds);
        if (windowCount > MAX_BATCH_WINDOWS) {
            throw unavailable("ACL batch budget exceeded");
        }
        return new Batch(List.copyOf(chainsByNode.keySet()), Map.copyOf(chainsByNode),
                participantIds, windowCount);
    }

    /**
     * Loads every grant of the participating nodes with exactly one query per window,
     * always scoped by company. Never issues a query per item.
     */
    public Map<UUID, List<NodeGrant>> loadGrants(UUID companyId, Collection<UUID> participantIds) {
        if (participantIds == null || participantIds.isEmpty()) {
            return Map.of();
        }
        if (companyId == null) {
            throw unavailable("ACL tenant scope is required");
        }
        if (repository == null) {
            throw unavailable("ACL grant repository is unavailable");
        }
        List<UUID> ids = dedup(participantIds);
        Map<UUID, List<NodeGrant>> byResource = new LinkedHashMap<>();
        for (List<UUID> window : windows(ids)) {
            List<NodeGrantEntity> entities = repository.findByResourceIdsInAndCompany(companyId, window);
            if (entities == null) {
                throw unavailable("ACL grant repository returned an inconsistent snapshot");
            }
            for (NodeGrantEntity entity : entities) {
                if (entity == null || entity.getResourceId() == null) {
                    throw unavailable("ACL grant repository returned an inconsistent snapshot");
                }
                byResource.computeIfAbsent(entity.getResourceId(), key -> new ArrayList<>())
                        .add(MAPPER.toDomain(entity));
            }
        }
        return Map.copyOf(byResource);
    }

    /** Splits ids into windows of at most {@link #MAX_BATCH_IDS}, preserving order. */
    public static List<List<UUID>> windows(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<UUID> distinct = dedup(ids);
        List<List<UUID>> windows = new ArrayList<>((distinct.size() / MAX_BATCH_IDS) + 1);
        for (int start = 0; start < distinct.size(); start += MAX_BATCH_IDS) {
            windows.add(List.copyOf(distinct.subList(start, Math.min(start + MAX_BATCH_IDS, distinct.size()))));
        }
        return Collections.unmodifiableList(windows);
    }

    private static int windowCount(Collection<UUID> ids) {
        int size = dedup(ids).size();
        return size == 0 ? 0 : ((size - 1) / MAX_BATCH_IDS) + 1;
    }

    private static List<UUID> dedup(Collection<UUID> ids) {
        Set<UUID> unique = new LinkedHashSet<>();
        for (UUID id : ids) {
            if (id != null) {
                unique.add(id);
            }
        }
        return List.copyOf(unique);
    }

    private static List<PathNode> validateAncestors(UUID targetId, List<PathNode> ancestors) {
        if (targetId == null) {
            throw unavailable("ACL target is invalid");
        }
        if (ancestors == null) {
            throw unavailable("ACL inheritance snapshot is unavailable");
        }
        Set<UUID> seen = new HashSet<>();
        List<PathNode> validated = new ArrayList<>(ancestors.size());
        for (PathNode ancestor : ancestors) {
            if (ancestor == null || ancestor.id() == null || targetId.equals(ancestor.id())
                    || !seen.add(ancestor.id())) {
                throw unavailable("ACL inheritance snapshot is invalid");
            }
            validated.add(ancestor);
        }
        return validated;
    }

    private static BaseException unavailable(String message) {
        return new BaseException(message, HttpStatus.SERVICE_UNAVAILABLE);
    }

    /**
     * Inclusive nearest-first chain of one node. {@code closed} is true when the target itself
     * is closed or when a closed ancestor stopped the walk.
     */
    public record Chain(ResourceType type, UUID targetId, boolean closed,
                         List<PathNode> nodes, List<UUID> participantIds) {

        public Chain {
            nodes = nodes == null ? List.of() : List.copyOf(nodes);
            participantIds = participantIds == null ? List.of() : List.copyOf(participantIds);
        }

        public boolean inherits() {
            return !closed;
        }
    }

    /**
     * Chains of a whole page with the deduplicated participant set and the number of grant
     * windows the batch will issue.
     */
    public record Batch(List<UUID> nodeIds, Map<UUID, Chain> chainsByNode,
                        List<UUID> participantIds, int windowCount) {

        public Batch {
            nodeIds = nodeIds == null ? List.of() : List.copyOf(nodeIds);
            chainsByNode = chainsByNode == null ? Map.of() : Map.copyOf(chainsByNode);
            participantIds = participantIds == null ? List.of() : List.copyOf(participantIds);
        }
    }
}
