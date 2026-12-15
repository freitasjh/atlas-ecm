package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.RootAccessState;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.PersonalNodeAwareness;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootAccessStateReader;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.RootRepairRequiredException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.TenantSuspendedException;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.api.domain.FolderFilter;
import br.com.fusionlf.ecm.document.api.domain.FolderTreeNode;
import br.com.fusionlf.ecm.document.api.events.FolderCreated;
import br.com.fusionlf.ecm.document.api.events.FolderDeleted;
import br.com.fusionlf.ecm.document.api.events.FolderEventPublisher;
import br.com.fusionlf.ecm.document.api.events.FolderMoved;
import br.com.fusionlf.ecm.document.api.events.FolderRenamed;
import br.com.fusionlf.ecm.document.api.exception.CyclicMoveException;
import br.com.fusionlf.ecm.document.api.exception.DepthExceededException;
import br.com.fusionlf.ecm.document.api.exception.FolderHasDocumentsException;
import br.com.fusionlf.ecm.document.api.exception.FolderNameConflictException;
import br.com.fusionlf.ecm.document.api.exception.FolderNotEmptyException;
import br.com.fusionlf.ecm.document.api.exception.FolderNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.RootImmutableException;
import br.com.fusionlf.ecm.document.api.exception.PersonalFolderImmutableException;
import br.com.fusionlf.ecm.document.api.exception.PersonalFolderMoveForbiddenException;
import br.com.fusionlf.ecm.document.api.port.TenantStatusProvider;
import br.com.fusionlf.ecm.document.api.service.FolderService;
import br.com.fusionlf.ecm.document.api.vo.FolderName;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.mapper.FolderDomainMapper;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import jakarta.persistence.PessimisticLockException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class FolderServiceImpl implements FolderService {

    private static final Logger log = LoggerFactory.getLogger(FolderServiceImpl.class);
    private static final int MAX_LOCK_RETRIES = 3;

    /**
     * B7.1: candidates projected by a single ACL batch. Mirrors
     * {@code AclChainBuilder.MAX_BATCH_NODES} / {@code MAX_BATCH_IDS}, so one window is exactly
     * one {@code IN} list of at most 100 ids and one grant query.
     */
    static final int ACL_WINDOW_SIZE = 100;

    /** B7.1: hard budget - a single projection may not open more than 10 ACL windows. */
    static final int ACL_MAX_WINDOWS = 10;

    /** B7.1: hard budget - a single projection may not project more than 1.000 candidates. */
    static final int ACL_MAX_CANDIDATES = ACL_WINDOW_SIZE * ACL_MAX_WINDOWS;

    private static final String OP_FOLDER_LIST = "folders.filter";
    private static final String OP_FOLDER_CHILDREN = "folders.children";
    private static final String OP_FOLDER_TREE = "folders.tree";
    private static final String OP_DOCUMENTS_IN_FOLDER = "folders.documentsInFolder";

    private final FolderRepository repository;
    private final DocumentRepository documentRepository;
    private final FolderEventPublisher publisher;
    private final TenantStatusProvider tenantStatus;
    private final RootGrantSeeder rootGrantSeeder;
    private final RootAccessStateReader rootAccessStateReader;
    private final AclGate permissionService;
    private final NodeGrantService grantService;
    private final AclContextAssembler acl;
    private final RootFolderCreationGuard rootFolderCreationGuard;
    private final PersonalNodeAwareness personalNodeAwareness;
    private final DocumentAuditRecorder audit;
    private final boolean enforcementEnabled;
    private final long projectionDeadlineMs;
    private final FolderDomainMapper mapper;

    public FolderServiceImpl(FolderRepository repository,
                             DocumentRepository documentRepository,
                             FolderEventPublisher publisher,
                             TenantStatusProvider tenantStatus,
                             RootGrantSeeder rootGrantSeeder,
                             RootAccessStateReader rootAccessStateReader,
                             AclGate permissionService,
                             NodeGrantService grantService,
                             AclContextAssembler acl,
                             RootFolderCreationGuard rootFolderCreationGuard,
                             PersonalNodeAwareness personalNodeAwareness,
                             AuditRecorder auditRecorder,
                             @Value("${atlas.acl.enforcement.enabled:true}") boolean enforcementEnabled,
                             @Value("${atlas.acl.projection.deadline-ms:2000}") long projectionDeadlineMs) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.documentRepository = Objects.requireNonNull(documentRepository, "documentRepository must not be null");
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.tenantStatus = Objects.requireNonNull(tenantStatus, "tenantStatus must not be null");
        this.rootGrantSeeder = Objects.requireNonNull(rootGrantSeeder, "rootGrantSeeder must not be null");
        // Non-null by contract, and that is now what makes ROOT_STATE_UNAVAILABLE a REAL cause
        // (a reader that could not answer) instead of a null check nobody can reach. `permissionService`
        // and `acl` deliberately keep their lenient assignment: `requireAclAvailable` fails closed on
        // their absence, which is a different and still reachable answer.
        this.rootAccessStateReader = Objects.requireNonNull(rootAccessStateReader,
                "rootAccessStateReader must not be null");
        this.permissionService = permissionService;
        this.grantService = grantService;
        this.acl = acl;
        this.rootFolderCreationGuard = Objects.requireNonNull(rootFolderCreationGuard,
                "rootFolderCreationGuard must not be null");
        this.personalNodeAwareness = Objects.requireNonNull(personalNodeAwareness,
                "personalNodeAwareness must not be null");
        this.audit = new DocumentAuditRecorder(auditRecorder);
        this.enforcementEnabled = enforcementEnabled;
        this.projectionDeadlineMs = projectionDeadlineMs;
        this.mapper = FolderDomainMapper.of();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Folder ensureRoot() throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            FolderEntity root = repository.findRootByCompany(companyId).orElse(null);
            if (root == null) {
                rootGrantSeeder.seedRoot(companyId, CompanyContext.getCurrentCompanyUserId());
                root = repository.findRootByCompany(companyId)
                        .orElseThrow(() -> rootRepairRequired("root seeder did not create a root", RootRepairRequiredException.Reason.ROOT_SEED_FAILED));
            }
            return mapper.toDomain(root);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error ensuring folder root", e);
            throw new BaseException("Error ensuring folder root", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Folder create(String name, UUID parentId) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            guardTenantWritable(companyId);
            String clean = FolderName.of(name).value();

            FolderEntity parent = parentId == null ? loadRoot(companyId) : loadFolder(parentId, companyId);
            requireFolder(companyId, parent.getId(), aclChain(parent.getId(), companyId),
                    PermissionLevel.WRITE);
            // BE-20 / SEC-07: a create directly in the collaborative root is quota- and rate-limited,
            // after authorization and before any insert, so a refused create writes nothing.
            if (parent.getCode() == FolderCode.ROOT) {
                rootFolderCreationGuard.check(companyId, parent.getId(), CompanyContext.getCurrentUserId(),
                        CompanyContext.getCurrentCompanyUserId());
            }
            int depth = parent.getDepth() + 1;
            if (depth > Folder.MAX_DEPTH) {
                throw new DepthExceededException("DEPTH_EXCEEDED: max depth " + Folder.MAX_DEPTH);
            }
            if (repository.existsByCompanyAndParentAndName(companyId, parent.getId(), clean)) {
                throw new FolderNameConflictException("FOLDER_NAME_CONFLICT: " + clean);
            }

            FolderEntity entity = new FolderEntity();
            entity.setCompanyId(companyId);
            entity.setParentId(parent.getId());
            entity.setCode(FolderCode.CUSTOM);
            entity.setName(clean);
            entity.setDepth(depth);
            entity.setPath(parent.getPath() + "pending/");
            entity.setCreatedBy(CompanyContext.getCurrentUserId());

            FolderEntity saved = repository.save(entity);
            saved.setPath(parent.getPath() + saved.getId() + "/");
            FolderEntity updated = repository.update(saved);

            autoGrantCreator(companyId, saved.getId());
            Folder result = mapper.toDomain(updated);
            // A folder created inside the personal area is itself within it (walk-up).
            result.setPersonal(personalArea(companyId, ResourceType.FOLDER, result.getId()));
            log.info("folder_action=CREATE folder={} parent={} company={} by={}",
                    saved.getId(), parent.getId(), companyId, CompanyContext.getCurrentUserId());
            safePublish(new FolderCreated(saved.getId(), companyId, parent.getId(), clean,
                    updated.getPath(), depth, CompanyContext.getCurrentUserId(), Instant.now()));
            audit.record(AuditAction.FOLDER_CREATED, "FOLDER", saved.getId(),
                    "folder:" + saved.getId() + ":create", null, "{\"parentId\":\"" + parent.getId() + "\"}");
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error creating folder", e);
            throw new BaseException("Error creating folder", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Folder rename(UUID id, String name) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            guardTenantWritable(companyId);
            String clean = FolderName.of(name).value();
            FolderEntity existing = loadFolder(id, companyId);
            requireFolder(companyId, existing.getId(), aclChain(existing.getId(), companyId),
                    PermissionLevel.WRITE);
            requirePersonalFolderMutable(existing);
            if (existing.getCode() == FolderCode.ROOT) {
                throw new RootImmutableException("ROOT_IMMUTABLE: root cannot be renamed");
            }
            if (clean.equals(existing.getName())) {
                return mapper.toDomain(existing);
            }
            if (repository.existsByCompanyAndParentAndNameExcluding(companyId, existing.getParentId(), clean, existing.getId())) {
                throw new FolderNameConflictException("FOLDER_NAME_CONFLICT: " + clean);
            }
            String oldName = existing.getName();
            existing.setName(clean);
            FolderEntity updated = repository.update(existing);
            Folder result = mapper.toDomain(updated);
            result.setPersonal(personalArea(companyId, ResourceType.FOLDER, result.getId()));
            log.info("folder_action=RENAME folder={} company={} by={}", id, companyId, CompanyContext.getCurrentUserId());
            safePublish(new FolderRenamed(id, companyId, oldName, clean,
                    CompanyContext.getCurrentUserId(), Instant.now()));
            audit.record(AuditAction.FOLDER_UPDATED, "FOLDER", id,
                    "folder:" + id + ":rename", null, null);
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error renaming folder {}", id, e);
            throw new BaseException("Error renaming folder", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Folder findById(UUID id) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            FolderEntity entity = loadFolder(id, companyId);
            requireReadableRoot(companyId);
            requireFolder(companyId, entity.getId(), aclChain(entity.getId(), companyId),
                    PermissionLevel.READ);
            return withEffective(mapper.toDomain(entity), companyId);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error finding folder {}", id, e);
            throw new BaseException("Error finding folder", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Folder> filter(FolderFilter filter, Pageable pageable) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            requireReadableRoot(companyId);
            Pageable capped = cap(pageable);
            String q = filter == null ? null : filter.getQ();
            Projection<FolderEntity> projection = scanProjected(OP_FOLDER_LIST, companyId,
                    new CompanyFolderWindow(repository, companyId, q), this::projectFolderWindow, FOLDER_ID);
            return toPage(projection, capped, entity -> {
                Folder folder = mapper.toDomain(entity);
                folder.setEffectivePermission(levelName(projection.levels().get(entity.getId())));
                // ADR-025: filter has no loaded parent, so the walk-up is asked per row (the page is
                // bounded by the ACL projection window, never the whole table).
                folder.setPersonal(personalArea(companyId, ResourceType.FOLDER, entity.getId()));
                return folder;
            });
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error filtering folders", e);
            throw projectionUnavailable(OP_FOLDER_LIST);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Folder> children(UUID id, Pageable pageable) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            FolderEntity parent = loadFolder(id, companyId);
            requireReadableRoot(companyId);
            requireFolder(companyId, parent.getId(), aclChain(parent.getId(), companyId),
                    PermissionLevel.READ);
            Pageable capped = cap(pageable);
            Projection<FolderEntity> projection = scanProjected(OP_FOLDER_CHILDREN, companyId,
                    new ChildFolderWindow(repository, companyId, parent.getId()),
                    this::projectFolderWindow, FOLDER_ID);
            // ADR-025: the parent is loaded, so the walk-up collapses to one question. If the parent
            // is inside the personal area every child is too; otherwise a child is personal exactly
            // when it is the personal folder itself (no personal ancestor can sit above the parent).
            boolean parentPersonal = personalArea(companyId, ResourceType.FOLDER, parent.getId());
            return toPage(projection, capped, entity -> {
                Folder folder = mapper.toDomain(entity);
                folder.setEffectivePermission(levelName(projection.levels().get(entity.getId())));
                folder.setPersonal(parentPersonal || folder.isPersonalFolder());
                return folder;
            });
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error listing children of folder {}", id, e);
            throw projectionUnavailable(OP_FOLDER_CHILDREN);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<FolderTreeNode> tree(Integer depth, UUID rootId) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            FolderEntity root = rootId == null ? requireReadableRoot(companyId) : loadFolder(rootId, companyId);
            if (rootId != null) {
                requireReadableRoot(companyId);
            }
            requireFolder(companyId, root.getId(), aclChain(root.getId(), companyId),
                    PermissionLevel.READ);
            int maxDepth = depth == null ? Integer.MAX_VALUE : root.getDepth() + Math.max(depth, 0);
            Projection<FolderEntity> projection = scanProjected(OP_FOLDER_TREE, companyId,
                    new SubtreeFolderWindow(repository, companyId, root.getPath(), maxDepth),
                    this::projectFolderWindow, FOLDER_ID);
            Map<UUID, FolderTreeNode> nodes = new LinkedHashMap<>();
            Map<UUID, Boolean> ownedByNode = new LinkedHashMap<>();
            for (FolderEntity entity : projection.items()) {
                nodes.put(entity.getId(), new FolderTreeNode(entity.getId(), entity.getParentId(),
                        entity.getName(), entity.getDepth(),
                        levelName(projection.levels().get(entity.getId()))));
                ownedByNode.put(entity.getId(), entity.getOwnerCompanyUserId() != null);
            }
            List<FolderTreeNode> roots = new ArrayList<>();
            for (FolderTreeNode node : nodes.values()) {
                FolderTreeNode parent = nodes.get(node.getParentId());
                if (parent == null) {
                    roots.add(node);
                } else {
                    parent.getChildren().add(node);
                }
            }
            // ADR-025: the walk-up inside the materialised subtree. The tree root is either the
            // company root (not personal) or a loaded corporate folder; a node is personal when the
            // root is personal or any ancestor on the path within the tree owns the area. Resolved
            // once over the collected nodes, never per row (RNF-02: no N+1).
            boolean rootPersonal = personalArea(companyId, ResourceType.FOLDER, root.getId());
            for (FolderTreeNode node : roots) {
                markPersonalSubtree(node, ownedByNode, rootPersonal);
            }
            sortTree(roots);
            return roots;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error building folder tree", e);
            throw projectionUnavailable(OP_FOLDER_TREE);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<Folder> breadcrumb(UUID id) throws BaseException {
        // RF-01: the trail is built from the path, whose first segment IS the root id. The same
        // predicate of the projection drops it, so a first-level folder answers one crumb.
        try {
            UUID companyId = requireCompanyId();
            FolderEntity self = loadFolder(id, companyId);
            requireReadableRoot(companyId);
            requireFolder(companyId, self.getId(), aclChain(self.getId(), companyId),
                    PermissionLevel.READ);
            List<UUID> ids = new ArrayList<>();
            for (String part : self.getPath().split("/")) {
                if (part.isBlank()) {
                    continue;
                }
                ids.add(UUID.fromString(part));
            }
            List<Folder> trail = new ArrayList<>();
            // ADR-025: `ids` is the path root -> self, so the walk-up accumulates left to right.
            boolean personal = false;
            for (UUID folderId : ids) {
                FolderEntity entity = repository.findByIdAndCompany(folderId, companyId)
                        .orElseThrow(() -> new FolderNotFoundException("Resource not found"));
                if (HiddenStructuralRow.isHiddenStructuralRow(entity)) {
                    continue;
                }
                boolean owns = entity.getOwnerCompanyUserId() != null;
                personal = personal || owns;
                Folder crumb = mapper.toDomain(entity);
                crumb.setPersonal(personal);
                trail.add(crumb);
            }
            return trail;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error building breadcrumb for folder {}", id, e);
            throw new BaseException("Error building breadcrumb", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Document> documentsInFolder(UUID id, Pageable pageable) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            FolderEntity folder = loadFolder(id, companyId);
            requireReadableRoot(companyId);
            requireFolder(companyId, folder.getId(), aclChain(folder.getId(), companyId),
                    PermissionLevel.READ);
            Pageable capped = cap(pageable);
            Projection<DocumentEntity> projection = scanProjected(OP_DOCUMENTS_IN_FOLDER, companyId,
                    new FolderDocumentWindow(documentRepository, companyId, folder.getId()),
                    this::projectDocumentWindow, DOCUMENT_ID);
            // ADR-025: every document of the folder shares the folder's walk-up verdict, so it is
            // resolved once for the parent and copied to each row (no per-document N+1).
            boolean folderPersonal = personalArea(companyId, ResourceType.FOLDER, folder.getId());
            return toPage(projection, capped, entity -> {
                Document doc = toDocument(entity);
                doc.setEffectivePermission(levelName(projection.levels().get(entity.getId())));
                doc.setPersonal(folderPersonal);
                return doc;
            });
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error listing documents in folder {}", id, e);
            throw projectionUnavailable(OP_DOCUMENTS_IN_FOLDER);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Folder move(UUID id, UUID destinationParentId) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            guardTenantWritable(companyId);
            if (destinationParentId == null) {
                throw new DomainException("destinationParentId is required");
            }
            int attempt = 0;
            while (true) {
                try {
                    return doMove(id, destinationParentId, companyId);
                } catch (PessimisticLockException e) {
                    attempt++;
                    if (attempt >= MAX_LOCK_RETRIES) {
                        throw new BaseException("Error moving folder: lock contention", e);
                    }
                    log.warn("folder_action=MOVE_RETRY folder={} attempt={}", id, attempt);
                }
            }
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error moving folder {}", id, e);
            throw new BaseException("Error moving folder", e);
        }
    }

    private Folder doMove(UUID id, UUID destinationParentId, UUID companyId) {
        FolderEntity locked = repository.lockForUpdate(id);
        if (locked == null || !companyId.equals(locked.getCompanyId())) {
            throw new FolderNotFoundException("Resource not found");
        }
        requireFolder(companyId, locked.getId(), aclChain(locked.getId(), companyId),
                PermissionLevel.WRITE);
        requirePersonalFolderNotMoved(locked);
        if (locked.getCode() == FolderCode.ROOT) {
            throw new RootImmutableException("ROOT_IMMUTABLE: root cannot be moved");
        }
        if (locked.getParentId() != null && locked.getParentId().equals(destinationParentId)) {
            // Named exception (COV-006, batch 5.1): move to the CURRENT parent persists
            // nothing and records 0 audit rows -- denominator is persisted operations.
            return mapper.toDomain(locked);
        }
        FolderEntity dest = loadFolder(destinationParentId, companyId);
        requireFolder(companyId, dest.getId(), aclChain(dest.getId(), companyId),
                PermissionLevel.WRITE);
        if (dest.getId().equals(locked.getId())) {
            throw new CyclicMoveException("CYCLIC_MOVE: destination is self");
        }
        if (dest.getPath() != null && locked.getPath() != null && dest.getPath().startsWith(locked.getPath())) {
            throw new CyclicMoveException("CYCLIC_MOVE: destination is a descendant");
        }
        int depthDelta = (dest.getDepth() + 1) - locked.getDepth();
        List<FolderEntity> subtree = repository.findSubtree(companyId, locked.getPath(), Folder.TREE_CAP);
        int maxDepthAfter = subtree.stream().mapToInt(e -> e.getDepth() + depthDelta).max().orElse(dest.getDepth() + 1);
        if (maxDepthAfter > Folder.MAX_DEPTH) {
            throw new DepthExceededException("DEPTH_EXCEEDED: max depth " + Folder.MAX_DEPTH);
        }
        if (repository.existsByCompanyAndParentAndNameExcluding(companyId, dest.getId(), locked.getName(), locked.getId())) {
            throw new FolderNameConflictException("FOLDER_NAME_CONFLICT: " + locked.getName());
        }
        resetSubtreeGrants(companyId, locked.getId());
        String oldPath = locked.getPath();
        UUID oldParent = locked.getParentId();
        String newPrefix = dest.getPath() + locked.getId() + "/";
        repository.updateSubtreePaths(companyId, oldPath, newPrefix, depthDelta);
        repository.flush();
        locked.setParentId(dest.getId());
        locked.setPath(newPrefix);
        locked.setDepth(dest.getDepth() + 1);
        FolderEntity merged = repository.update(locked);

        Folder result = mapper.toDomain(merged);
        result.setPersonal(personalArea(companyId, ResourceType.FOLDER, result.getId()));
        log.info("folder_action=MOVE folder={} from={} to={} company={} by={}",
                id, oldParent, dest.getId(), companyId, CompanyContext.getCurrentUserId());
        safePublish(new FolderMoved(id, companyId, oldParent, dest.getId(), oldPath, newPrefix,
                CompanyContext.getCurrentUserId(), Instant.now()));
        audit.recordBatch(AuditAction.FOLDER_MOVED, "FOLDER", id,
                "folder:" + id + ":move:" + dest.getId(),
                subtree.stream().map(FolderEntity::getId).toList());
        return result;
    }

    private void resetSubtreeGrants(UUID companyId, UUID movedFolderId) {
        if (grantService == null) {
            throw aclUnavailable("ACL grant service is unavailable");
        }
        List<UUID> folderIds = repository.findSubtreeIdsRecursive(companyId, movedFolderId);
        if (folderIds.isEmpty()) {
            folderIds = List.of(movedFolderId);
        }
        List<FolderEntity> lockedRows = repository.lockOrderedForUpdate(folderIds);
        List<UUID> lockedIds = new ArrayList<>(lockedRows.size());
        for (FolderEntity row : lockedRows) {
            if (!companyId.equals(row.getCompanyId())) {
                throw new FolderNotFoundException("Resource not found");
            }
            lockedIds.add(row.getId());
        }
        if (lockedIds.isEmpty()) {
            return;
        }
        List<UUID> documentIds = documentRepository.findIdsByFolderIds(companyId, lockedIds);
        grantService.deleteAllForResources(companyId, ResourceType.FOLDER, lockedIds);
        if (!documentIds.isEmpty()) {
            grantService.deleteAllForResources(companyId, ResourceType.DOCUMENT, documentIds);
            documentRepository.resetInheritInDocuments(companyId, documentIds);
        }
        repository.resetInheritInFolders(companyId, lockedIds);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void delete(UUID id, boolean force) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            guardTenantWritable(companyId);
            FolderEntity existing = loadFolder(id, companyId);
            requireFolder(companyId, existing.getId(), aclChain(existing.getId(), companyId),
                    PermissionLevel.DELETE);
            requirePersonalFolderMutable(existing);
            if (existing.getCode() == FolderCode.ROOT) {
                throw new RootImmutableException("ROOT_IMMUTABLE: root cannot be deleted");
            }
            List<FolderEntity> subtree = repository.findSubtree(companyId, existing.getPath(), Folder.TREE_CAP);
            List<UUID> subtreeIds = subtree.stream().map(FolderEntity::getId).collect(Collectors.toList());
            long childCount = subtree.size() - 1;
            long docCount = documentRepository.countLiveInSubtree(companyId, subtreeIds);
            if (!force) {
                if (childCount > 0 || docCount > 0) {
                    throw new FolderNotEmptyException("FOLDER_NOT_EMPTY: folder has "
                            + childCount + " subfolders and " + docCount + " documents");
                }
                repository.delete(existing);
                purgeFolderGrants(companyId, List.of(existing.getId()));
                log.warn("folder_action=DELETE folder={} company={} force=false by={}",
                        id, companyId, CompanyContext.getCurrentUserId());
                safePublish(new FolderDeleted(id, companyId, existing.getPath(), false,
                        CompanyContext.getCurrentUserId(), Instant.now()));
                audit.record(AuditAction.FOLDER_DELETED, "FOLDER", id,
                        "folder:" + id + ":delete:false", null, "{\"force\":false}");
                return;
            }
            if (docCount > 0) {
                throw new FolderHasDocumentsException("FOLDER_HAS_DOCUMENTS: move or archive "
                        + docCount + " documents before deleting");
            }
            Deque<FolderEntity> stack = new ArrayDeque<>();
            subtree.stream()
                    .sorted(Comparator.comparingInt(FolderEntity::getDepth).reversed())
                    .forEach(stack::push);
            List<FolderEntity> ordered = new ArrayList<>(stack);
            ordered.sort(Comparator.comparingInt(FolderEntity::getDepth).reversed());
            for (FolderEntity entity : ordered) {
                repository.delete(entity);
            }
            purgeFolderGrants(companyId, subtreeIds);
            log.warn("folder_action=DELETE folder={} company={} force=true cascade={} by={}",
                    id, companyId, ordered.size(), CompanyContext.getCurrentUserId());
            safePublish(new FolderDeleted(id, companyId, existing.getPath(), true,
                    CompanyContext.getCurrentUserId(), Instant.now()));
            audit.recordBatch(AuditAction.FOLDER_DELETED, "FOLDER", id,
                    "folder:" + id + ":delete:true", subtreeIds);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error deleting folder {}", id, e);
            throw new BaseException("Error deleting folder", e);
        }
    }

    FolderEntity loadFolder(UUID id, UUID companyId) {
        if (id == null) {
            throw new DomainException("Folder id is required");
        }
        return repository.findByIdAndCompany(id, companyId)
                .orElseThrow(() -> new FolderNotFoundException("Resource not found"));
    }

    private FolderEntity loadRoot(UUID companyId) {
        return repository.findRootByCompany(companyId)
                .orElseThrow(() -> rootRepairRequired("root is missing", RootRepairRequiredException.Reason.ROOT_MISSING));
    }

    private FolderEntity requireReadableRoot(UUID companyId) {
        FolderEntity root = loadRoot(companyId);
        if (root.isInheritPermissions()) {
            throw rootRepairRequired("root inheritance must be closed", RootRepairRequiredException.Reason.ROOT_INHERITANCE_OPEN);
        }
        requireAclAvailable();
        return requireRootReady(companyId, root);
    }

    /**
     * The readiness read, and the mapping of its failure into the root family.
     *
     * <p><strong>{@code ROOT_STATE_UNAVAILABLE} is a real path, not a defensive branch.</strong>
     * {@code RootAccessStateReaderImpl} answers {@code 503} whenever the query cannot be run — that
     * is the only honest answer to "I could not decide" — and it does so with a plain
     * {@code BaseException} that carries no root vocabulary, because the reader is an ACL component
     * and cannot know it is being asked on behalf of a root. Left alone, that {@code 503} reached the
     * client <b>anonymous</b>: no {@code code}, no {@code reason}, so "this tenant's root needs a
     * human" was indistinguishable from "the database is down". A client that cannot name the family
     * falls back to a sentence match, and when that misses, to a generic failure whose recovery is a
     * RETRY — on a GET whose answer cannot change until a human repairs the root.</p>
     *
     * <p>So the failure is re-stated here, where the root is known, and the cause it carries is
     * preserved for the log while {@code message} and {@code status} stay the literals this endpoint
     * has always answered for this reason. The reader itself is untouched: it is not this service's
     * job to teach an ACL component about roots, and the alternative — making the reader throw a
     * root exception — would couple {@code access-control} to the document aggregate's vocabulary.
     * Both facts are in {@code RootRepairReasonRealPathIT}.</p>
     */
    private FolderEntity requireRootReady(UUID companyId, FolderEntity root) {
        RootAccessState state;
        try {
            state = rootAccessStateReader.read(companyId, root.getId());
        } catch (RuntimeException failure) {
            log.error("root_access_state_unavailable companyId={} rootId={} reason=ROOT_STATE_UNAVAILABLE",
                    companyId, root.getId());
            throw new RootRepairRequiredException("root access state is unavailable",
                    RootRepairRequiredException.Reason.ROOT_STATE_UNAVAILABLE, failure);
        }
        if (state == null || !state.isReady()) {
            throw rootRepairRequired("root has no valid MANAGE grant", RootRepairRequiredException.Reason.ROOT_MANAGE_MISSING);
        }
        return root;
    }

    /**
     * The tenant-root lockout, in the stable shape {@code acl-root-everyone-permissao-perdida}
     * defined: {@code message} and {@code status} are the literals this method has always produced
     * (a broken tenant in production and the support grep depend on them), and the machine {@code
     * reason} travels beside them so a client can name the CAUSE instead of parsing the sentence.
     * The reason is passed per call site on purpose: it is a fact about the root, not about this
     * method, and folding it into a single constant here is how a second call site would end up
     * asserting a cause it never checked.
     */
    private BaseException rootRepairRequired(String humanReason, RootRepairRequiredException.Reason reason) {
        return new RootRepairRequiredException(humanReason, reason);
    }

    private void guardTenantWritable(UUID companyId) {
        if (tenantStatus.isSuspended(companyId)) {
            throw new TenantSuspendedException(companyId.toString());
        }
    }

    private void safePublish(Object event) {
        try {
            publisher.publish(event);
        } catch (Exception e) {
            log.warn("folder_event_publish_failed event={}", event, e);
        }
    }

    private void sortTree(List<FolderTreeNode> nodes) {
        nodes.sort(Comparator.comparing(FolderTreeNode::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(FolderTreeNode::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        for (FolderTreeNode node : nodes) {
            sortTree(node.getChildren());
        }
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.clamp(pageable.getPageSize(), 1, 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }

    private Document toDocument(DocumentEntity entity) {
        Document doc = new Document();
        doc.setId(entity.getId());
        doc.setCompanyId(entity.getCompanyId());
        doc.setDocumentTypeId(entity.getDocumentTypeId());
        doc.setParentFolderId(entity.getParentFolderId());
        doc.setTitle(entity.getTitle());
        doc.setDescription(entity.getDescription());
        doc.setStatus(entity.getStatus());
        doc.setCurrentVersionId(entity.getCurrentVersionId());
        doc.setDeletedAt(entity.getDeletedAt());
        doc.setCreatedBy(entity.getCreatedBy());
        doc.setCreatedAt(entity.getCreatedAt());
        doc.setUpdatedAt(entity.getUpdatedAt());
        return doc;
    }

    private String levelName(EffectivePermission effective) {
        if (effective == null || effective.level() == null) {
            return null;
        }
        return effective.level().name();
    }

    /**
     * RF-01 / INV-06 / INV-09 / INV-16: the single point where a hidden structural row is dropped
     * from a folder projection. It is a step of the projection that already decides visibility by
     * permission - not a step of the repository - so {@code filter} (F2), {@code children} (F8) and
     * {@code tree} (F3) share it and the total reported by {@link #toPage} is the size of the set
     * <em>after</em> the cut. It never runs on a cascade, so {@code move} and {@code delete} keep
     * the whole ancestry.
     *
     * <p>Cost: the root spends one of the 1.000 candidates of the budget (INV-11). That is the
     * correct price; the alternative - reordering the window - is the anti-duplicate guarantee.</p>
     */
    private WindowOutcome<FolderEntity> projectFolderWindow(UUID companyId, List<FolderEntity> window) {
        Map<UUID, EffectivePermission> levels = resolveFolderLevels(companyId, window);
        return new WindowOutcome<>(HiddenStructuralRow.withoutHiddenStructuralRows(
                filterByLevels(window, levels)), levels);
    }

    /**
     * B7.1: one ACL batch per window. A DRAFT document only survives when the winning grant is its
     * own (direct or creator {@code MANAGE}); folder inheritance never makes a DRAFT visible.
     */
    private WindowOutcome<DocumentEntity> projectDocumentWindow(UUID companyId, List<DocumentEntity> window) {
        requireAclAvailable();
        Map<UUID, UUID> parentByDoc = new LinkedHashMap<>();
        List<NodeRef> refs = new ArrayList<>(window.size());
        for (DocumentEntity entity : window) {
            parentByDoc.put(entity.getId(), entity.getParentFolderId());
            refs.add(new NodeRef(ResourceType.DOCUMENT, entity.getId()));
        }
        Map<UUID, List<PathNode>> chains = acl.documentAncestorsFor(companyId, parentByDoc);
        if (chains == null) {
            throw aclUnavailable("ACL inheritance snapshot is unavailable");
        }
        Map<UUID, EffectivePermission> levels = resolveInChunks(acl.currentSubject(),
                ResourceType.DOCUMENT, refs, chains);
        List<DocumentEntity> visible = new ArrayList<>(window.size());
        for (DocumentEntity entity : window) {
            EffectivePermission effective = levels.get(entity.getId());
            if (effective == null || effective.level() == null
                    || !effective.level().isAtLeast(PermissionLevel.READ)) {
                continue;
            }
            if (entity.getStatus() == DocumentStatus.DRAFT && effective.inherited()) {
                continue;
            }
            visible.add(entity);
        }
        return new WindowOutcome<>(visible, levels);
    }

    /**
     * B7.1 exact projection. Candidates come from the repository in windows of at most
     * {@link #ACL_WINDOW_SIZE} ordered by a total order with a uuid tie-breaker; every window is
     * resolved by exactly one ACL batch and only READ-or-above rows survive. The returned size is
     * therefore the exact size of the visible set - never {@code count - hidden} and never a
     * guess derived from the requested page.
     *
     * <p>Fail-closed budget: more than {@link #ACL_MAX_WINDOWS} windows / {@link
     * #ACL_MAX_CANDIDATES} candidates, a blown deadline, an inconsistent window or any query
     * failure answers a generic 503 with no partial content and no partial total.</p>
     */
    private <T> Projection<T> scanProjected(String operation, UUID companyId, CandidateWindow<T> source,
                                             ProjectionStep<T> step, CandidateId<T> candidateId) {
        long startedAtNanos = System.nanoTime();
        requireWithinDeadline(operation, companyId, startedAtNanos, 0, 0);
        List<T> visible = new ArrayList<>();
        Map<UUID, EffectivePermission> levels = new LinkedHashMap<>();
        Set<UUID> consumed = new HashSet<>();
        int offset = 0;
        int windows = 0;
        try {
            while (true) {
                List<T> window = source.load(offset, ACL_WINDOW_SIZE);
                if (window == null || (!window.isEmpty() && window.size() > ACL_WINDOW_SIZE)) {
                    throw projectionUnavailable(operation);
                }
                if (window.isEmpty()) {
                    break;
                }
                windows++;
                if (windows > ACL_MAX_WINDOWS) {
                    throw budgetExceeded(operation, companyId, windows - 1, consumed.size());
                }
                for (T candidate : window) {
                    if (candidate == null || !consumed.add(candidateId.apply(candidate))) {
                        log.error("acl_projection_inconsistent operation={} company={} windows={}",
                                operation, companyId, windows);
                        throw projectionUnavailable(operation);
                    }
                }
                WindowOutcome<T> outcome = step.apply(companyId, window);
                if (outcome == null || outcome.levels() == null || outcome.items() == null) {
                    throw projectionUnavailable(operation);
                }
                levels.putAll(outcome.levels());
                visible.addAll(outcome.items());
                offset += ACL_WINDOW_SIZE;
                requireWithinDeadline(operation, companyId, startedAtNanos, windows, consumed.size());
                if (window.size() < ACL_WINDOW_SIZE) {
                    break;
                }
                if (consumed.size() >= ACL_MAX_CANDIDATES && source.hasBeyond(offset)) {
                    throw budgetExceeded(operation, companyId, windows, consumed.size());
                }
            }
        } catch (BaseException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("acl_projection_failed operation={} company={} windows={} candidates={}",
                    operation, companyId, windows, consumed.size(), e);
            throw projectionUnavailable(operation);
        }
        log.info("acl_projection operation={} company={} windows={} candidates={} visible={} elapsed_ms={}",
                operation, companyId, windows, consumed.size(), visible.size(), elapsedMs(startedAtNanos));
        return new Projection<>(visible, levels);
    }

    private <T, R> Page<R> toPage(Projection<T> projection, Pageable capped, Function<T, R> mapperFunction) {
        List<T> items = projection.items();
        int from = (int) Math.min(capped.getOffset(), items.size());
        int to = Math.min(from + capped.getPageSize(), items.size());
        List<R> content = new ArrayList<>(Math.max(to - from, 0));
        for (T item : items.subList(from, to)) {
            content.add(mapperFunction.apply(item));
        }
        return new PageImpl<>(content, capped, items.size());
    }

    private void requireWithinDeadline(String operation, UUID companyId, long startedAtNanos,
                                       int windows, int candidates) {
        long elapsed = elapsedMs(startedAtNanos);
        if (projectionDeadlineMs <= 0 || elapsed > projectionDeadlineMs) {
            log.warn("acl_projection_timeout operation={} company={} windows={} candidates={} elapsed_ms={}",
                    operation, companyId, windows, candidates, elapsed);
            throw new BaseException("ACL projection timed out", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private long elapsedMs(long startedAtNanos) {
        return (System.nanoTime() - startedAtNanos) / 1_000_000L;
    }

    private BaseException budgetExceeded(String operation, UUID companyId, int windows, int candidates) {
        log.warn("acl_projection_budget_exceeded operation={} company={} windows={} candidates={}",
                operation, companyId, windows, candidates);
        return new BaseException("ACL projection budget exceeded", HttpStatus.SERVICE_UNAVAILABLE);
    }

    private BaseException projectionUnavailable(String operation) {
        return new BaseException("ACL projection is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    }

    private void requireFolder(UUID companyId, UUID folderId, List<PathNode> chain, PermissionLevel minimum) {
        requireAclAvailable();
        permissionService.require(acl.currentSubject(), ResourceType.FOLDER, folderId, chain, minimum);
    }

    /**
     * RF-07 / C5 (ADR-022 rev.3): the personal folder ("Meus Documentos") is immutable — it cannot be
     * renamed or deleted. The check is scoped to the node that carries the owner; subfolders of the
     * area are ordinary folders and stay mutable. Runs after authorization so a non-owner still gets
     * the anti-oracle {@code 404} instead of a disclosure of the area's shape.
     */
    private void requirePersonalFolderMutable(FolderEntity folder) {
        if (folder.getOwnerCompanyUserId() != null) {
            throw new PersonalFolderImmutableException();
        }
    }

    /** RF-07 / C5 (ADR-022 rev.3): the personal folder itself cannot be moved. */
    private void requirePersonalFolderNotMoved(FolderEntity folder) {
        if (folder.getOwnerCompanyUserId() != null) {
            throw new PersonalFolderMoveForbiddenException();
        }
    }

    private List<PathNode> aclChain(UUID folderId, UUID companyId) {
        requireAclAvailable();
        List<PathNode> chain = acl.folderChain(folderId, companyId);
        if (chain == null || chain.stream().anyMatch(Objects::isNull)) {
            throw aclUnavailable("ACL inheritance snapshot is unavailable");
        }
        return List.copyOf(chain);
    }

    private void autoGrantCreator(UUID companyId, UUID folderId) {
        requireAclAvailable();
        if (grantService == null) {
            throw aclUnavailable("ACL grant service is unavailable");
        }
        UUID creator = CompanyContext.getCurrentCompanyUserId();
        if (companyId == null || creator == null) {
            return;
        }
        grantService.ensureCreatorManage(companyId, ResourceType.FOLDER, folderId, creator,
                CompanyContext.getCurrentUserId());
    }

    private void purgeFolderGrants(UUID companyId, List<UUID> folderIds) {
        if (grantService == null) {
            throw aclUnavailable("ACL grant service is unavailable");
        }
        if (folderIds == null || folderIds.isEmpty()) {
            return;
        }
        grantService.deleteAllForResources(companyId, ResourceType.FOLDER, folderIds);
    }

    private Folder withEffective(Folder folder, UUID companyId) {
        requireAclAvailable();
        if (folder == null || folder.getId() == null) {
            return folder;
        }
        NodeSubject subject = acl.currentSubject();
        EffectivePermission effective = permissionService.load(subject, ResourceType.FOLDER,
                folder.getId(), aclChain(folder.getId(), companyId));
        if (effective == null) {
            throw aclUnavailable("ACL permission snapshot is unavailable");
        }
        folder.setEffectivePermission(levelName(effective));
        // ADR-025: single-node reads resolve the walk-up through the port (one node, no N+1).
        folder.setPersonal(personalArea(companyId, ResourceType.FOLDER, folder.getId()));
        return folder;
    }

    /** ADR-025 — walk-up personal-area question, delegated to the single owning port. */
    private boolean personalArea(UUID companyId, ResourceType type, UUID resourceId) {
        return personalNodeAwareness.isWithinPersonalArea(companyId, type, resourceId);
    }

    /**
     * ADR-025 / G8 — propagates the personal flag down a tree once the owning ancestor is known. The
     * node that carries the owner is the personal folder itself and shows the fixed display label;
     * its descendants inherit {@code personal} but keep their own names.
     */
    private void markPersonalSubtree(FolderTreeNode node, Map<UUID, Boolean> ownedByNode, boolean ancestorPersonal) {
        boolean owns = ownedByNode.get(node.getId()) == Boolean.TRUE;
        node.setPersonal(ancestorPersonal || owns);
        if (owns) {
            node.setDisplayName(Folder.PERSONAL_DISPLAY_NAME);
        }
        for (FolderTreeNode child : node.getChildren()) {
            markPersonalSubtree(child, ownedByNode, ancestorPersonal || owns);
        }
    }

    private Map<UUID, EffectivePermission> resolveFolderLevels(UUID companyId, List<FolderEntity> all) {
        requireAclAvailable();
        if (all.isEmpty()) {
            return Map.of();
        }
        NodeSubject subject = acl.currentSubject();
        List<NodeRef> refs = new ArrayList<>(all.size());
        for (FolderEntity entity : all) {
            refs.add(new NodeRef(ResourceType.FOLDER, entity.getId()));
        }
        Map<UUID, List<PathNode>> chains = acl.folderChainsForEntities(companyId, all);
        if (chains == null) {
            throw aclUnavailable("ACL inheritance snapshot is unavailable");
        }
        return resolveInChunks(subject, ResourceType.FOLDER, refs, chains);
    }

    private List<FolderEntity> filterByLevels(List<FolderEntity> all,
                                              Map<UUID, EffectivePermission> levels) {
        if (all.isEmpty()) {
            return all;
        }
        List<FolderEntity> visible = new ArrayList<>(all.size());
        for (FolderEntity entity : all) {
            EffectivePermission effective = levels.get(entity.getId());
            if (effective != null && effective.level() != null
                    && effective.level().isAtLeast(PermissionLevel.READ)) {
                visible.add(entity);
            }
        }
        return visible;
    }

    private Map<UUID, EffectivePermission> resolveInChunks(NodeSubject subject, ResourceType type,
                                                           List<NodeRef> refs,
                                                           Map<UUID, List<PathNode>> chains) {
        Map<UUID, EffectivePermission> resolved = new LinkedHashMap<>();
        int chunk = ACL_WINDOW_SIZE;
        for (int i = 0; i < refs.size(); i += chunk) {
            List<NodeRef> slice = refs.subList(i, Math.min(i + chunk, refs.size()));
            Map<UUID, List<PathNode>> sliceChains = new LinkedHashMap<>();
            for (NodeRef ref : slice) {
                if (!chains.containsKey(ref.id())) {
                    throw aclUnavailable("ACL inheritance snapshot is incomplete");
                }
                List<PathNode> chain = chains.get(ref.id());
                if (chain == null || chain.stream().anyMatch(Objects::isNull)) {
                    throw aclUnavailable("ACL inheritance snapshot is unavailable");
                }
                sliceChains.put(ref.id(), List.copyOf(chain));
            }
            Map<UUID, EffectivePermission> batch = permissionService.resolvePage(
                    subject, type, slice, sliceChains);
            if (batch == null) {
                throw aclUnavailable("ACL permission snapshot is unavailable");
            }
            resolved.putAll(batch);
        }
        return resolved;
    }

    private void requireAclAvailable() {
        if (!enforcementEnabled || permissionService == null || acl == null) {
            throw aclUnavailable("ACL authorization is unavailable");
        }
    }

    private BaseException aclUnavailable(String message) {
        return new BaseException(message, HttpStatus.SERVICE_UNAVAILABLE);
    }

    private UUID requireCompanyId() {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new DomainException("companyId is required");
        }
        return companyId;
    }

    /**
     * B7.1 candidate source. {@code load} returns at most {@code limit} candidates of the total
     * order starting at {@code offset}; {@code hasBeyond} answers whether the budget is exhausted
     * without reading another window.
     */
    private interface CandidateWindow<T> {

        List<T> load(int offset, int limit);

        boolean hasBeyond(int offset);
    }

    @FunctionalInterface
    private interface ProjectionStep<T> {

        WindowOutcome<T> apply(UUID companyId, List<T> window);
    }

    @FunctionalInterface
    private interface CandidateId<T> {

        UUID apply(T candidate);
    }

    private static final CandidateId<FolderEntity> FOLDER_ID = FolderEntity::getId;

    private static final CandidateId<DocumentEntity> DOCUMENT_ID = DocumentEntity::getId;

    /** Visible rows of one window plus the effective permission resolved for every candidate. */
    private record WindowOutcome<T>(List<T> items, Map<UUID, EffectivePermission> levels) {
    }

    /** Result of a full projection: every visible row in total order and their resolved levels. */
    private record Projection<T>(List<T> items, Map<UUID, EffectivePermission> levels) {
    }

    private record CompanyFolderWindow(FolderRepository repository, UUID companyId, String q)
            implements CandidateWindow<FolderEntity> {

        @Override
        public List<FolderEntity> load(int offset, int limit) {
            return repository.findCompanyWindow(companyId, q, offset, limit);
        }

        @Override
        public boolean hasBeyond(int offset) {
            return repository.hasCompanyCandidateBeyond(companyId, q, offset);
        }
    }

    private record ChildFolderWindow(FolderRepository repository, UUID companyId, UUID parentId)
            implements CandidateWindow<FolderEntity> {

        @Override
        public List<FolderEntity> load(int offset, int limit) {
            return repository.findChildrenWindow(companyId, parentId, offset, limit);
        }

        @Override
        public boolean hasBeyond(int offset) {
            return repository.hasChildCandidateBeyond(companyId, parentId, offset);
        }
    }

    private record SubtreeFolderWindow(FolderRepository repository, UUID companyId, String pathPrefix,
                                       int maxDepth) implements CandidateWindow<FolderEntity> {

        @Override
        public List<FolderEntity> load(int offset, int limit) {
            return repository.findSubtreeWindow(companyId, pathPrefix, maxDepth, offset, limit);
        }

        @Override
        public boolean hasBeyond(int offset) {
            return repository.hasSubtreeCandidateBeyond(companyId, pathPrefix, maxDepth, offset);
        }
    }

    private record FolderDocumentWindow(DocumentRepository repository, UUID companyId, UUID folderId)
            implements CandidateWindow<DocumentEntity> {

        @Override
        public List<DocumentEntity> load(int offset, int limit) {
            return repository.findLiveByFolderWindow(companyId, folderId, offset, limit);
        }

        @Override
        public boolean hasBeyond(int offset) {
            return repository.hasLiveByFolderCandidateBeyond(companyId, folderId, offset);
        }
    }
}
