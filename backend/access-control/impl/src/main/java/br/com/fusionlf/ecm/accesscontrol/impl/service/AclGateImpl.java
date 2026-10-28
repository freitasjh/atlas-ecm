package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.TooManyGrantsException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.accesscontrol.impl.acl.AclChainBuilder;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.resolver.NodePermissionResolver;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

@Service
public class AclGateImpl implements AclGate {

    private static final Logger log = LoggerFactory.getLogger(AclGateImpl.class);

    private final NodeGrantRepository repository;
    private final NodeInheritanceReader inheritanceReader;
    private final AclMembershipStatusProvider membershipStatusProvider;
    private final AclChainBuilder chainBuilder;
    private final boolean enforcementEnabled;

    public AclGateImpl(NodeGrantRepository repository,
                       NodeInheritanceReader inheritanceReader,
                       AclMembershipStatusProvider membershipStatusProvider,
                       @Value("${atlas.acl.enforcement.enabled:true}") boolean enforcementEnabled) {
        this.repository = repository;
        this.inheritanceReader = inheritanceReader;
        this.membershipStatusProvider = membershipStatusProvider;
        this.chainBuilder = AclChainBuilder.of(repository);
        this.enforcementEnabled = enforcementEnabled;
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public EffectivePermission load(NodeSubject subject, ResourceType type, UUID resourceId,
                                    List<PathNode> ancestors) {
        return resolve(subject, type, resourceId, ancestors,
                () -> targetInherits(subject.companyId(), type, resourceId));
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public EffectivePermission loadIncludingDeletedTarget(NodeSubject subject, ResourceType type,
                                                          UUID resourceId, List<PathNode> ancestors) {
        return resolve(subject, type, resourceId, ancestors,
                () -> targetInheritsIncludingDeleted(subject.companyId(), type, resourceId));
    }

    /**
     * Single evaluation path of both load variants (ADENDO-03 §8): the guards, the chain assembly,
     * the fold and the {@code 503} conversion exist once, so the two variants cannot diverge on the
     * first correction. The only free variable is the supplier reading the target's own flag.
     */
    private EffectivePermission resolve(NodeSubject subject, ResourceType type, UUID resourceId,
                                        List<PathNode> ancestors, BooleanSupplier inheritFlag) {
        requireEnforcementAvailable();
        requireTenantScope(subject);
        requireTarget(type, resourceId);
        try {
            AclChainBuilder.Chain chain = chainBuilder.chain(type, resourceId, ancestors, inheritFlag);
            return NodePermissionResolver.resolve(subject, chain,
                    chainBuilder.loadGrants(subject.companyId(), chain.participantIds()));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("ACL permission resolution dependency unavailable");
            throw unavailable("ACL permission resolution is unavailable");
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public void require(NodeSubject subject, ResourceType type, UUID resourceId,
                        List<PathNode> ancestors, PermissionLevel minimum) {
        requireEnforcementAvailable();
        requireTenantScope(subject);
        requireTarget(type, resourceId);
        if (minimum == null) {
            throw notFound();
        }
        requireActiveMembership(subject);
        EffectivePermission permission = load(subject, type, resourceId, ancestors);
        if (permission == null || permission.level() == null
                || !permission.level().isAtLeast(PermissionLevel.READ)) {
            throw notFound();
        }
        if (!permission.level().isAtLeast(minimum)) {
            throw new NodeAccessDeniedException();
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Map<UUID, EffectivePermission> resolvePage(NodeSubject subject, ResourceType type,
                                                       List<NodeRef> nodes,
                                                       Map<UUID, List<PathNode>> ancestorsByNode) {
        requireEnforcementAvailable();
        requireTenantScope(subject);
        requireType(type);
        requireActiveMembership(subject);
        try {
            List<NodeRef> refs = nodes == null ? List.of() : List.copyOf(nodes);
            if (refs.size() > AclChainBuilder.MAX_BATCH_NODES) {
                throw new TooManyGrantsException("Batch limited to " + AclChainBuilder.MAX_BATCH_NODES
                        + " nodes");
            }
            AclChainBuilder.Batch batch = chainBuilder.batch(type, refs, ancestorsByNode,
                    inheritFlags(subject.companyId(), type, refs));
            Map<UUID, List<NodeGrant>> grants = chainBuilder.loadGrants(subject.companyId(),
                    batch.participantIds());
            Map<UUID, EffectivePermission> result = new LinkedHashMap<>();
            for (UUID nodeId : batch.nodeIds()) {
                AclChainBuilder.Chain chain = batch.chainsByNode().get(nodeId);
                result.put(nodeId, NodePermissionResolver.resolve(subject, chain, grants));
            }
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("ACL batch permission resolution dependency unavailable");
            throw unavailable("ACL batch permission resolution is unavailable");
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Map<UUID, EffectivePermission> filter(NodeSubject subject, ResourceType type,
                                                 List<NodeRef> nodes,
                                                 Map<UUID, List<PathNode>> ancestorsByNode) {
        Map<UUID, EffectivePermission> resolved = resolvePage(subject, type, nodes, ancestorsByNode);
        Map<UUID, EffectivePermission> visible = new LinkedHashMap<>();
        for (Map.Entry<UUID, EffectivePermission> entry : resolved.entrySet()) {
            EffectivePermission permission = entry.getValue();
            if (permission != null && permission.level() != null
                    && permission.level().isAtLeast(PermissionLevel.READ)) {
                visible.put(entry.getKey(), permission);
            }
        }
        return visible;
    }

    private void requireEnforcementAvailable() {
        if (!enforcementEnabled || repository == null || inheritanceReader == null
                || membershipStatusProvider == null) {
            throw unavailable("ACL authorization is unavailable");
        }
    }

    private void requireActiveMembership(NodeSubject subject) {
        boolean active;
        try {
            active = membershipStatusProvider.isActive(subject.companyId(), subject.companyUserId());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("ACL membership status dependency unavailable");
            throw unavailable("ACL membership status is unavailable");
        }
        if (!active) {
            throw notFound();
        }
    }

    private void requireTenantScope(NodeSubject subject) {
        if (subject == null || !subject.hasTenantScope() || subject.companyUserId() == null) {
            throw notFound();
        }
    }

    private void requireTarget(ResourceType type, UUID resourceId) {
        if (type == null || resourceId == null) {
            throw notFound();
        }
    }

    private void requireType(ResourceType type) {
        if (type == null) {
            throw notFound();
        }
    }

    private BaseException notFound() {
        return new TenantResourceNotFoundException("Resource not found");
    }

    private BaseException unavailable(String message) {
        return new BaseException(message, HttpStatus.SERVICE_UNAVAILABLE);
    }

    private boolean targetInherits(UUID companyId, ResourceType type, UUID resourceId) {
        try {
            return inheritanceReader.inheritPermissions(companyId, type, resourceId);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("ACL inheritance dependency unavailable");
            throw unavailable("ACL inheritance state is unavailable");
        }
    }

    /**
     * Same fail-closed conversion for the inclusive-deleted read: a reader that does not implement
     * the variant throws {@link UnsupportedOperationException} (the interface default), which lands
     * here and becomes a neutral {@code 503} — never a silent fallback to the filtered read.
     */
    private boolean targetInheritsIncludingDeleted(UUID companyId, ResourceType type, UUID resourceId) {
        try {
            return inheritanceReader.inheritPermissionsIncludingDeleted(companyId, type, resourceId);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("ACL inheritance dependency unavailable");
            throw unavailable("ACL inheritance state is unavailable");
        }
    }

    /**
     * Reads the batch inheritance flags. An absent flag is not defaulted to {@code true} here:
     * {@link AclChainBuilder} rejects an incomplete snapshot so a phantom id can never
     * inherit permissions permissively.
     */
    private Map<UUID, Boolean> inheritFlags(UUID companyId, ResourceType type, List<NodeRef> refs) {
        List<UUID> ids = new ArrayList<>(refs.size());
        for (NodeRef ref : refs) {
            if (ref != null && ref.id() != null) {
                ids.add(ref.id());
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            Map<UUID, Boolean> flags = inheritanceReader.inheritPermissionsBatch(companyId, type, ids);
            if (flags == null) {
                throw unavailable("ACL inheritance snapshot is unavailable");
            }
            return flags;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("ACL inheritance dependency unavailable");
            throw unavailable("ACL inheritance state is unavailable");
        }
    }
}
