package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclCapabilities;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclPayloadContract;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantRequest;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantView;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionDeleteCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand.GrantCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceResult;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.events.NodeGrantsReset;
import br.com.fusionlf.ecm.accesscontrol.api.exception.InheritanceRequiresOwnGrantException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.PersonalFolderInheritanceForbiddenException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.accesscontrol.api.service.PermissionApplicationService;
import br.com.fusionlf.ecm.accesscontrol.api.service.PersonalNodeAwareness;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Adapter over {@link PermissionApplicationService} plus the read paths that are not part of the
 * B6.1 write contract.
 *
 * <p>Every {@code node_grant} mutation ({@link #replace} and {@link #deleteGrant}) is delegated to
 * the single application service, which owns the lock, the canonical capabilities, the idempotency
 * key and the transactional audit. The legacy {@code level} DTO is normalized into the cumulative
 * capabilities it stands for ({@code level=WRITE} is exactly {@code permissions:[READ,WRITE]},
 * ADR-018 C1) and is declared as {@link AclPayloadContract#LEGACY_INTERNAL_DTO} so the transitional
 * EVERYONE behaviour stays explicit and audited instead of mutating grants without audit.</p>
 *
 * <p>{@link #setInheritance} still mutates {@code folders.inherit_permissions}, an aggregate owned
 * by the document bounded context whose audit action ({@code GRANT_INHERITANCE}) has no defined
 * child subject yet; it is deliberately left out of the B6.1 write contract.</p>
 */
@Service
public class NodeGrantServiceImpl implements NodeGrantService {

    private static final Logger log = LoggerFactory.getLogger(NodeGrantServiceImpl.class);

    private final NodeGrantRepository repository;
    private final AclManageGuard manageGuard;
    private final AclGrantViewFactory viewFactory;
    private final AclGate permissionService;
    private final NodeInheritanceReader inheritanceReader;
    private final DomainEventPublisher eventPublisher;
    private final PermissionApplicationService applicationService;
    private final RootWriteGuard rootWriteGuard;
    private final PersonalNodeAwareness personalNodeAwareness;

    public NodeGrantServiceImpl(NodeGrantRepository repository,
                                AclManageGuard manageGuard,
                                AclGrantViewFactory viewFactory,
                                AclGate permissionService,
                                NodeInheritanceReader inheritanceReader,
                                DomainEventPublisher eventPublisher,
                                PermissionApplicationService applicationService,
                                RootWriteGuard rootWriteGuard,
                                PersonalNodeAwareness personalNodeAwareness) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.manageGuard = Objects.requireNonNull(manageGuard, "manageGuard must not be null");
        this.viewFactory = Objects.requireNonNull(viewFactory, "viewFactory must not be null");
        this.permissionService = Objects.requireNonNull(permissionService, "permissionService must not be null");
        this.inheritanceReader = Objects.requireNonNull(inheritanceReader, "inheritanceReader must not be null");
        this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
        this.applicationService = Objects.requireNonNull(applicationService, "applicationService must not be null");
        this.rootWriteGuard = Objects.requireNonNull(rootWriteGuard, "rootWriteGuard must not be null");
        this.personalNodeAwareness = Objects.requireNonNull(personalNodeAwareness,
                "personalNodeAwareness must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<GrantView> list(UUID companyId, ResourceType type, UUID resourceId, UUID actor) {
        try {
            NodeSubject subject = manageGuard.subjectOf(companyId, actor);
            manageGuard.requireManage(subject, type, resourceId);
            return viewFactory.toViews(repository.findByResource(companyId, type, resourceId));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to list grants", e);
        }
    }

    @Override
    public List<GrantView> replace(UUID companyId, ResourceType type, UUID resourceId, List<GrantRequest> grants,
                                   UUID actor) {
        try {
            List<GrantRequest> requested = grants == null ? List.of() : List.copyOf(grants);
            assertSameNode(requested, type, resourceId);
            PermissionReplaceResult result = applicationService.replaceAll(new PermissionReplaceCommand(
                    companyId, type, resourceId, actor, null, AclPayloadContract.LEGACY_INTERNAL_DTO, null,
                    toCapabilities(requested)));
            return result.grants();
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to replace grants", e);
        }
    }

    @Override
    public void deleteGrant(UUID companyId, ResourceType type, UUID resourceId, UUID grantId, UUID actor) {
        try {
            applicationService.deleteGrant(new PermissionDeleteCommand(companyId, type, resourceId, grantId, actor,
                    null, AclPayloadContract.LEGACY_INTERNAL_DTO));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to delete grant", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void setInheritance(UUID companyId, ResourceType type, UUID resourceId, boolean inherit, UUID actor) {
        try {
            NodeSubject subject = manageGuard.subjectOf(companyId, actor);
            repository.acquireWriteLock(companyId, type, resourceId);
            manageGuard.requireManage(subject, type, resourceId);
            // BE-02 (ADR-023): after requireManage, so 403 keeps dominating and the root's own state
            // is never disclosed to a caller that could not have changed it; and before the node's
            // grants are read, because the root has no own-grant question to answer. Reopening the
            // root's inheritance used to answer 200 and then lock every content endpoint of the
            // tenant - the same P0, reached with no EVERYONE involved, over a different aggregate.
            rootWriteGuard.requireRootInheritanceClosed(companyId, type, resourceId, inherit);
            // BE-10 / F-03 (ADR-022 rev.3): this route does NOT pass through replaceAll, so the
            // personal-area inheritance veto lives here. Reopening inheritance on a personal area
            // would let the corporate tree above it (including the root baseline) propagate inside
            // the private area; inherit=false is never refused (it is already the area's state).
            if (inherit && personalNodeAwareness
                    .isWithinPersonalArea(companyId, type, resourceId)) {
                throw new PersonalFolderInheritanceForbiddenException();
            }
            List<NodeGrantEntity> own = repository.findByResource(companyId, type, resourceId);
            if (!inherit) {
                if (own.isEmpty()) {
                    throw new InheritanceRequiresOwnGrantException();
                }
                List<UUID> ancestors = inheritanceReader.ancestorIds(companyId, type, resourceId);
                if (ancestors != null && !ancestors.isEmpty()) {
                    // The parent of a document is a folder, so it is resolved with the ancestor
                    // type: loading it as the target type would look a folder id up in the document
                    // table and fail closed with a 404 instead of the MANAGE decision (B6.2 fix).
                    ResourceType ancestorType = manageGuard.ancestorType(type);
                    UUID parentId = ancestors.getFirst();
                    EffectivePermission parent = permissionService.load(subject, ancestorType, parentId,
                            manageGuard.ancestorChain(companyId, ancestorType, parentId));
                    if (parent.level() == null || !parent.level().isAtLeast(PermissionLevel.MANAGE)) {
                        throw new NodeAccessDeniedException("INHERITANCE_REQUIRES_MANAGE_BOTH");
                    }
                }
            }
            inheritanceReader.setInheritPermissions(companyId, type, resourceId, inherit);
            log.info("acl_action=SET_INHERITANCE actorCompanyId={} actorCompanyUserId={} resourceType={} "
                    + "resourceId={} action={}", companyId, actor, type, resourceId, "inherit:" + inherit);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to set inheritance", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteAllForResources(UUID companyId, ResourceType type, Collection<UUID> resourceIds) {
        try {
            if (companyId == null || type == null || resourceIds == null || resourceIds.isEmpty()) {
                return;
            }
            List<UUID> ids = List.copyOf(resourceIds);
            int removed = repository.deleteByResourcesBulk(companyId, type, ids);
            eventPublisher.publish(new NodeGrantsReset(companyId, type, ids, null,
                    NodeGrantsReset.ACTION_MOVE_RESET));
            log.info("acl_action=MOVE_RESET actorCompanyId={} actorCompanyUserId={} resourceType={} "
                    + "resourceId={} action={}", companyId, null, type, ids.size(), "reset:" + removed);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to reset grants", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void ensureCreatorManage(UUID companyId, ResourceType type, UUID resourceId,
                                    UUID creatorCompanyUserId, UUID actor) {
        try {
            if (companyId == null || type == null || resourceId == null || creatorCompanyUserId == null) {
                throw new TenantResourceNotFoundException("Resource not found");
            }
            repository.acquireWriteLock(companyId, type, resourceId);
            List<NodeGrantEntity> existing = repository.findByResource(companyId, type, resourceId);
            for (NodeGrantEntity grant : existing) {
                if (creatorCompanyUserId.equals(grant.getSubjectUserId())) {
                    if (grant.getLevel() < PermissionLevel.MANAGE.value()) {
                        grant.setLevel(PermissionLevel.MANAGE.value());
                        repository.update(grant);
                    }
                    return;
                }
            }
            NodeGrantEntity entity = new NodeGrantEntity();
            entity.setCompanyId(companyId);
            entity.setResourceType(type);
            entity.setResourceId(resourceId);
            entity.setSubjectUserId(creatorCompanyUserId);
            entity.setSubjectGroupId(null);
            entity.setSubjectEveryone(false);
            entity.setLevel(PermissionLevel.MANAGE.value());
            entity.setGrantedBy(actor);
            repository.save(entity);
            log.info("acl_action=CREATOR_GRANT actorCompanyId={} actorCompanyUserId={} resourceType={} "
                    + "resourceId={} action={}", companyId, creatorCompanyUserId, type, resourceId,
                    "manage:auto-grant");
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to grant creator manage", e);
        }
    }

    private List<GrantCommand> toCapabilities(List<GrantRequest> grants) {
        List<GrantCommand> commands = new ArrayList<>(grants.size());
        for (GrantRequest grant : grants) {
            commands.add(new GrantCommand(grant.subject(), AclCapabilities.upTo(grant.level())));
        }
        return commands;
    }

    private void assertSameNode(List<GrantRequest> grants, ResourceType type, UUID resourceId) {
        for (GrantRequest grant : grants) {
            if (grant == null || grant.resourceType() != type || !resourceId.equals(grant.resourceId())) {
                throw new DomainException("Grant resource must match the target node");
            }
        }
    }
}
