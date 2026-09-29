package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.organization.api.service.GroupMembershipQuery;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Single place that resolves the writing subject and enforces {@code MANAGE} on a node. Shared by
 * the permission application service (B6.1) and by the read/legacy paths of
 * {@code NodeGrantServiceImpl} so authorization cannot diverge between them: {@code 404}
 * anti-oracle when the resource is unknown or belongs to another tenant, {@code 403} when the
 * effective level is below {@code MANAGE}.
 */
@Component
public class AclManageGuard {

    private final NodeGrantRepository repository;
    private final AclGate gate;
    private final NodeInheritanceReader inheritanceReader;
    private final GroupMembershipQuery membershipQuery;

    public AclManageGuard(NodeGrantRepository repository,
                          AclGate gate,
                          NodeInheritanceReader inheritanceReader,
                          GroupMembershipQuery membershipQuery) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.gate = Objects.requireNonNull(gate, "gate must not be null");
        this.inheritanceReader = Objects.requireNonNull(inheritanceReader, "inheritanceReader must not be null");
        this.membershipQuery = Objects.requireNonNull(membershipQuery, "membershipQuery must not be null");
    }

    public NodeSubject subjectOf(UUID companyId, UUID actor) {
        if (companyId == null || actor == null) {
            throw new TenantResourceNotFoundException("Resource not found");
        }
        return new NodeSubject(companyId, actor, membershipQuery.findActiveGroupIds(actor));
    }

    /**
     * Enforces {@code MANAGE} on a node with the anti-oracle answer of RN-11: an effective level
     * that is absent, null or below {@code READ} - and a node that belongs to another tenant - is
     * an indistinguishable generic {@code 404}; only a confirmed {@code READ} below {@code MANAGE}
     * is a {@code 403}. The message never carries a uuid, a path or any other PII.
     */
    public void requireManage(NodeSubject subject, ResourceType type, UUID resourceId) {
        List<PathNode> chain = ancestorChain(subject.companyId(), type, resourceId);
        EffectivePermission effective = gate.resolvePage(subject, type,
                List.of(new NodeRef(type, resourceId)), Map.of(resourceId, chain)).get(resourceId);
        if (effective != null && effective.level() != null
                && effective.level().isAtLeast(PermissionLevel.MANAGE)) {
            return;
        }
        if (!hasRead(effective) || repository.existsInOtherCompany(subject.companyId(), type, resourceId)) {
            throw new TenantResourceNotFoundException("Resource not found");
        }
        throw new NodeAccessDeniedException();
    }

    /** Type of an ancestor of {@code type}, delegated to the reader that owns the node tree. */
    public ResourceType ancestorType(ResourceType type) {
        return inheritanceReader.ancestorType(type);
    }

    /**
     * Ancestor chain of a node, nearest ancestor first, with the inheritance flag of each node.
     * The flag is read with the <b>ancestor</b> type: a {@code DOCUMENT} ancestor is a
     * {@code FOLDER}, so asking with {@code DOCUMENT} would make the reader look a folder id up in
     * the document table and fail closed with a {@code 404} (B6.2 fix).
     */
    public List<PathNode> ancestorChain(UUID companyId, ResourceType type, UUID resourceId) {
        List<UUID> ancestors = inheritanceReader.ancestorIds(companyId, type, resourceId);
        if (ancestors == null || ancestors.isEmpty()) {
            return List.of();
        }
        ResourceType ancestorType = inheritanceReader.ancestorType(type);
        if (ancestorType == null) {
            throw new BaseException("ACL inheritance snapshot is invalid", HttpStatus.SERVICE_UNAVAILABLE);
        }
        List<PathNode> chain = new ArrayList<>(ancestors.size());
        for (int i = 0; i < ancestors.size(); i++) {
            UUID id = ancestors.get(i);
            if (id != null) {
                chain.add(new PathNode(id, i + 1, inheritanceReader.inheritPermissions(companyId, ancestorType, id)));
            }
        }
        return chain;
    }

    private boolean hasRead(EffectivePermission effective) {
        return effective != null && effective.level() != null
                && effective.level().isAtLeast(PermissionLevel.READ);
    }
}
