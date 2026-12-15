package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.RootAccessState;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootAccessStateReader;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.RootRepairRequiredException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentFilter;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.api.events.DocumentCreated;
import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import br.com.fusionlf.ecm.document.api.events.StatusChanged;
import br.com.fusionlf.ecm.document.api.events.VersionCreated;
import br.com.fusionlf.ecm.document.api.exception.ArchivedImmutableException;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotDraftException;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.FolderNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.IllegalDocumentStatusException;
import br.com.fusionlf.ecm.document.api.exception.ParentFolderRequiredException;
import br.com.fusionlf.ecm.document.api.exception.RootCannotContainDocumentsException;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.document.api.port.MalwareScanner;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
import br.com.fusionlf.ecm.document.api.service.DocumentService;
import br.com.fusionlf.ecm.document.api.vo.DocumentTitle;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentVersionEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.filter.MetadataPredicateResolver;
import br.com.fusionlf.ecm.document.impl.infra.validation.MagicBytesValidator;
import br.com.fusionlf.ecm.document.impl.mapper.DocumentDomainMapper;
import br.com.fusionlf.ecm.document.impl.repository.ContentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentVersionRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

@Service
public class DocumentServiceImpl implements DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentServiceImpl.class);
    private static final long MAX_BYTES = 25L * 1024 * 1024;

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

    private static final String OP_DOCUMENT_LIST = "documents.filter";

    private final DocumentRepository repository;
    private final DocumentVersionRepository versionRepository;
    private final ContentRepository contentRepository;
    private final ContentStorage storage;
    private final DocumentTypeValidator typeValidator;
    private final MalwareScanner malwareScanner;
    private final DocumentEventPublisher publisher;
    private final UploadRateLimiter rateLimiter;
    private final DocumentDomainMapper mapper;
    private final FolderRepository folderRepository;
    private final RootAccessStateReader rootAccessStateReader;
    private final AclGate permissionService;
    private final NodeGrantService grantService;
    private final AclContextAssembler acl;
    private final MetadataPredicateResolver metadataPredicateResolver;
    private final DocumentAuditRecorder audit;
    private final boolean enforcementEnabled;
    private final long projectionDeadlineMs;

    public DocumentServiceImpl(DocumentRepository repository,
                               DocumentVersionRepository versionRepository,
                               ContentRepository contentRepository,
                               ContentStorage storage,
                               DocumentTypeValidator typeValidator,
                               MalwareScanner malwareScanner,
                               DocumentEventPublisher publisher,
                               UploadRateLimiter rateLimiter,
                               FolderRepository folderRepository,
                               RootAccessStateReader rootAccessStateReader,
                               AclGate permissionService,
                               NodeGrantService grantService,
                               AclContextAssembler acl,
                               MetadataPredicateResolver metadataPredicateResolver,
                               AuditRecorder auditRecorder,
                               @Value("${atlas.acl.enforcement.enabled:true}") boolean enforcementEnabled,
                               @Value("${atlas.acl.projection.deadline-ms:2000}") long projectionDeadlineMs) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.versionRepository = Objects.requireNonNull(versionRepository, "versionRepository must not be null");
        this.contentRepository = Objects.requireNonNull(contentRepository, "contentRepository must not be null");
        this.storage = Objects.requireNonNull(storage, "storage must not be null");
        this.typeValidator = Objects.requireNonNull(typeValidator, "typeValidator must not be null");
        this.malwareScanner = Objects.requireNonNull(malwareScanner, "malwareScanner must not be null");
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
        this.folderRepository = Objects.requireNonNull(folderRepository, "folderRepository must not be null");
        // Non-null by contract, and that is now what makes ROOT_STATE_UNAVAILABLE a REAL cause
        // (a reader that could not answer) instead of a null check nobody can reach. `permissionService`
        // and `acl` deliberately keep their lenient assignment: `requireAclAvailable` fails closed on
        // their absence, which is a different and still reachable answer.
        this.rootAccessStateReader = Objects.requireNonNull(rootAccessStateReader,
                "rootAccessStateReader must not be null");
        this.permissionService = permissionService;
        this.grantService = grantService;
        this.acl = acl;
        this.metadataPredicateResolver = Objects.requireNonNull(metadataPredicateResolver,
                "metadataPredicateResolver must not be null");
        this.audit = new DocumentAuditRecorder(auditRecorder);
        this.enforcementEnabled = enforcementEnabled;
        this.projectionDeadlineMs = projectionDeadlineMs;
        this.mapper = DocumentDomainMapper.of();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Document create(Document doc, InputStream content, String filename, String mimeType, String metadataJson) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            if (doc == null) {
                throw new DomainException("Document is required");
            }

            if (content == null) {
                throw new DomainException("File content is required");
            }

            String title = DocumentTitle.of(doc.getTitle()).value();
            rateLimiter.check(CompanyContext.getCurrentUserId(), companyId);
            typeValidator.validate(doc.getDocumentTypeId(), metadataJson, companyId);
            UUID parentFolderId = requireParentFolder(doc.getParentFolderId(), companyId);
            requireFolderNode(companyId, parentFolderId, PermissionLevel.WRITE);

            byte[] head = peekHead(content, 64);
            MagicBytesValidator.validate(filename, mimeType, head);
            malwareScanner.scan(new ByteArrayInputStream(head), filename);

            DocumentEntity entity = new DocumentEntity();
            entity.setCompanyId(companyId);
            entity.setDocumentTypeId(doc.getDocumentTypeId());
            entity.setTitle(title);
            entity.setDescription(doc.getDescription());
            entity.setParentFolderId(parentFolderId);
            entity.setStatus(DocumentStatus.DRAFT);
            entity.setCreatedBy(CompanyContext.getCurrentUserId());

            DocumentEntity saved = repository.save(entity);

            StoredRef ref = storeDeduped(head, content, companyId, filename, mimeType);
            DocumentVersionEntity version = insertVersion(saved.getId(), 1, ref, metadataJson);
            saved.setCurrentVersionId(version.getId());
            DocumentEntity updated = repository.update(saved);

            autoGrantCreator(companyId, saved.getId());
            Document result = mapper.toDomain(updated);
            result.setCurrentVersionNumber(1);
            log.info("doc_action=CREATE doc={} v=1 company={} by={}", saved.getId(), companyId,
                    CompanyContext.getCurrentUserId());

            publisher.publish(new DocumentCreated(saved.getId(), companyId, doc.getDocumentTypeId(), 1,
                    CompanyContext.getCurrentUserId(), Instant.now()));

            publisher.publish(new VersionCreated(saved.getId(), 1, ref.hash, ref.mime, ref.size,
                    CompanyContext.getCurrentUserId(), Instant.now()));

            audit.record(AuditAction.DOCUMENT_CREATED, "DOCUMENT", saved.getId(),
                    "document:" + saved.getId() + ":create", null, "{\"versionNumber\":1}");
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error creating document", e);
            throw new BaseException("Error creating document", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Document findById(UUID id) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentEntity entity = loadActive(id, companyId);
            requireReadableRoot(companyId);
            requireDocument(companyId, entity.getId(), PermissionLevel.READ);
            enforceDraftVisibility(entity, companyId);
            Document result = mapper.toDomain(entity);

            result.setCurrentVersionNumber(resolveCurrentNumber(entity));
            applyEffective(result, companyId);

            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error finding document {}", id, e);
            throw new BaseException("Error finding document", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Document> filter(DocumentFilter filter, Pageable pageable) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            String metadataField = filter == null ? null : filter.getMetadataField();
            String metadataValue = filter == null ? null : filter.getMetadataValue();
            String metadataPredicateJson = null;
            if (metadataField != null && metadataValue != null) {
                // RF-08: resolve the criterion before any root readiness check or candidate window,
                // so a 400/404/422 refusal cannot encode document existence or quantity.
                metadataPredicateJson = metadataPredicateResolver.resolve(companyId,
                        filter.getDocumentTypeId(), metadataField, metadataValue);
            }
            // RF-01: the readiness check runs first and hands the root id to the projection step, so
            // hiding a row never switches the readiness off (INV-08) and the total stays exact.
            UUID rootId = requireReadableRoot(companyId);
            Pageable capped = cap(pageable);

            String q = filter == null ? null : filter.getQ();
            DocumentStatus status = filter == null ? null : filter.getStatus();
            UUID typeId = filter == null ? null : filter.getDocumentTypeId();

            CandidateWindow<DocumentEntity> source = metadataPredicateJson == null
                    ? new CompanyDocumentWindow(repository, companyId, q, status, typeId)
                    : new CompanyDocumentMetadataWindow(repository, companyId, q, status, typeId,
                            metadataPredicateJson);
            Projection<DocumentEntity> projection = scanProjected(OP_DOCUMENT_LIST, companyId,
                    source,
                    (stepCompanyId, window) -> projectDocumentWindow(stepCompanyId, window, rootId));
            return toPage(projection, capped, entity -> {
                Document doc = mapper.toDomain(entity);
                doc.setCurrentVersionNumber(resolveCurrentNumber(entity));
                doc.setEffectivePermission(levelName(projection.levels().get(entity.getId())));
                return doc;
            });
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error filtering documents", e);
            throw projectionUnavailable(OP_DOCUMENT_LIST);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Document update(UUID id, Document patch) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentEntity existing = loadActive(id, companyId);
            requireDocument(companyId, existing.getId(), PermissionLevel.WRITE);
            if (existing.getStatus() == DocumentStatus.ARCHIVED) {
                throw new ArchivedImmutableException("ARCHIVED_IMMUTABLE: archived document cannot be updated");
            }

            if (patch == null) {
                throw new DomainException("Document patch is required");
            }
            if (patch.getTitle() != null) {
                existing.setTitle(DocumentTitle.of(patch.getTitle()).value());
            }

            if (patch.getDescription() != null) {
                existing.setDescription(patch.getDescription());
            }

            if (patch.getParentFolderId() != null) {
                existing.setParentFolderId(requireParentFolder(patch.getParentFolderId(), companyId));
            }

            DocumentEntity updated = repository.update(existing);

            Document result = mapper.toDomain(updated);
            result.setCurrentVersionNumber(resolveCurrentNumber(updated));

            log.info("doc_action=UPDATE doc={} company={} by={}", id, companyId, CompanyContext.getCurrentUserId());

            audit.record(AuditAction.DOCUMENT_UPDATED, "DOCUMENT", id,
                    "document:" + id + ":update", null, null);
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error updating document {}", id, e);
            throw new BaseException("Error updating document", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void delete(UUID id, boolean force) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentEntity existing = loadActive(id, companyId);
            requireDocument(companyId, existing.getId(), PermissionLevel.DELETE);
            if (!force && !DocumentStatus.DRAFT.equals(existing.getStatus())) {
                throw new DocumentNotDraftException("DOCUMENT_NOT_DRAFT: only DRAFT can be deleted without force");
            }

            existing.setDeletedAt(LocalDateTime.now());
            repository.update(existing);

            for (String hash : versionRepository.findDistinctContentHashes(existing.getId())) {
                contentRepository.decrementRefCount(companyId, hash);
            }

            log.warn("doc_action=DELETE doc={} company={} force={} by={}", id, companyId, force,
                    CompanyContext.getCurrentUserId());
            audit.record(AuditAction.DOCUMENT_DELETED, "DOCUMENT", id,
                    "document:" + id + ":delete:" + force, null, "{\"force\":" + force + "}");
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error deleting document {}", id, e);
            throw new BaseException("Error deleting document", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Document changeStatus(UUID id, DocumentStatus to) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            if (to == null) {
                throw new DomainException("Target status is required");
            }
            DocumentEntity existing = loadActive(id, companyId);
            requireDocument(companyId, existing.getId(), PermissionLevel.WRITE);
            DocumentStatus from = existing.getStatus();

            try {
                DocumentStatus.checkTransition(from, to);
            } catch (IllegalStateException e) {
                throw new IllegalDocumentStatusException("ILLEGAL_STATUS: " + from + " -> " + to);
            }

            existing.setStatus(to);
            DocumentEntity updated = repository.update(existing);

            Document result = mapper.toDomain(updated);
            result.setCurrentVersionNumber(resolveCurrentNumber(updated));

            log.info("doc_action=STATUS doc={} from={} to={} company={} by={}", id, from, to, companyId,
                    CompanyContext.getCurrentUserId());

            publisher.publish(new StatusChanged(id, from, to, result.getCurrentVersionNumber() == null ? 0
                    : result.getCurrentVersionNumber(), CompanyContext.getCurrentUserId(), Instant.now()));

            audit.record(AuditAction.DOCUMENT_STATUS_CHANGED, "DOCUMENT", id,
                    "document:" + id + ":status:" + from + "->" + to, null,
                    "{\"fromStatus\":\"" + from + "\",\"toStatus\":\"" + to + "\"}");
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error changing document status {}", id, e);
            throw new BaseException("Error changing document status", e);
        }
    }

    private UUID requireReadableRoot(UUID companyId) {
        return requireReadableRootEntity(companyId).getId();
    }

    /**
     * RF-01 / M-02: the same readiness check, returning the root so the projection can drop a row
     * anchored only on it. Hiding a row never switches the readiness off (INV-08).
     */
    private FolderEntity requireReadableRootEntity(UUID companyId) {
        FolderEntity root = folderRepository.findRootByCompany(companyId)
                .orElseThrow(() -> rootRepairRequired("root is missing", RootRepairRequiredException.Reason.ROOT_MISSING));
        if (root.isInheritPermissions()) {
            throw rootRepairRequired("root inheritance must be closed", RootRepairRequiredException.Reason.ROOT_INHERITANCE_OPEN);
        }
        requireAclAvailable();
        return requireRootReady(companyId, root);
    }

    /**
     * The same readiness read as {@code FolderServiceImpl}, and the same mapping of its failure into
     * the root family: a reader that could not answer answers a plain {@code 503} with no root
     * vocabulary, which without this {@code catch} reaches the client anonymous — indistinguishable
     * from "the database is down", and therefore from a failure whose recovery would be a RETRY on a
     * deterministic GET. {@code message} and {@code status} stay the literals this endpoint has
     * always answered for {@code ROOT_STATE_UNAVAILABLE}; the cause travels in the log and in the
     * stack trace, never in the body a client parses.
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
     * The tenant-root lockout, in the same stable shape the folder service publishes: the literals
     * {@code message} and {@code status} are unchanged, and the machine {@code reason} travels
     * beside them. Duplicated as a one-line private helper rather than shared, because the two
     * services are two aggregates and the shared part of this contract - the code, the reason enum
     * and the message assembly - already lives in {@link RootRepairRequiredException}. Sharing THAT
     * is the anti-duplication; sharing a private thrower across services would only couple them.
     */
    private BaseException rootRepairRequired(String humanReason, RootRepairRequiredException.Reason reason) {
        return new RootRepairRequiredException(humanReason, reason);
    }

    DocumentEntity loadActive(UUID id, UUID companyId) {
        if (id == null) {
            throw new DomainException("Document id is required");
        }

        return repository.findActiveByIdAndCompany(id, companyId)
                .orElseThrow(() -> new DocumentNotFoundException("Resource not found"));
    }

    private Integer resolveCurrentNumber(DocumentEntity entity) {
        if (entity.getCurrentVersionId() == null) {
            return null;
        }
        return versionRepository.findById(entity.getCurrentVersionId())
                .map(DocumentVersionEntity::getVersionNumber)
                .orElse(null);
    }

    private StoredRef storeDeduped(byte[] head, InputStream rest, UUID companyId, String filename, String mimeType) {
        InputStream full = new java.io.SequenceInputStream(new ByteArrayInputStream(head), rest);
        ContentStorage.StoredContent stored = storage.store(full, companyId, filename, mimeType);
        if (stored.sizeBytes() > MAX_BYTES) {
            storage.delete(companyId, stored.storageKey());
            throw new br.com.fusionlf.ecm.document.api.exception.FileTooLargeException(
                    "FILE_TOO_LARGE: max 25MB");
        }
        boolean existed = contentRepository.storeReference(companyId, stored.contentHash(),
                stored.sizeBytes(), stored.mimeType(), stored.storageKey());
        return new StoredRef(stored.contentHash(), stored.storageKey(), stored.sizeBytes(), stored.mimeType(), existed);
    }

    DocumentVersionEntity insertVersion(UUID documentId, int number, StoredRef ref, String metadataJson) {
        DocumentVersionEntity version = new DocumentVersionEntity();
        version.setDocumentId(documentId);
        version.setVersionNumber(number);
        version.setContentHash(ref.hash);
        version.setSizeBytes(ref.size);
        version.setMimeType(ref.mime);
        version.setStorageKey(ref.key);
        version.setMetadataJson(metadataJson == null || metadataJson.isBlank() ? "{}" : metadataJson);
        version.setCreatedBy(CompanyContext.getCurrentUserId());
        return versionRepository.save(version);
    }

    private byte[] peekHead(InputStream content, int max) throws java.io.IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int total = 0;
        int read;
        while (total < max && (read = content.read(chunk, 0, Math.min(chunk.length, max - total))) != -1) {
            buffer.write(chunk, 0, read);
            total += read;
        }
        return buffer.toByteArray();
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.clamp(pageable.getPageSize(), 1, 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }

    private void requireDocument(UUID companyId, UUID documentId, PermissionLevel minimum) {
        requireAclAvailable();
        permissionService.require(acl.currentSubject(), ResourceType.DOCUMENT, documentId,
                documentChain(documentId, companyId), minimum);
    }

    private void requireFolderNode(UUID companyId, UUID folderId, PermissionLevel minimum) {
        requireAclAvailable();
        permissionService.require(acl.currentSubject(), ResourceType.FOLDER, folderId,
                folderChain(folderId, companyId), minimum);
    }

    private void autoGrantCreator(UUID companyId, UUID documentId) {
        requireAclAvailable();
        if (grantService == null) {
            throw aclUnavailable("ACL grant service is unavailable");
        }
        UUID creator = CompanyContext.getCurrentCompanyUserId();
        if (companyId == null || creator == null) {
            return;
        }
        grantService.ensureCreatorManage(companyId, ResourceType.DOCUMENT, documentId, creator,
                CompanyContext.getCurrentUserId());
    }

    private void enforceDraftVisibility(DocumentEntity entity, UUID companyId) {
        requireAclAvailable();
        if (entity.getStatus() != DocumentStatus.DRAFT) {
            return;
        }
        EffectivePermission effective = permissionService.load(acl.currentSubject(),
                ResourceType.DOCUMENT, entity.getId(), documentChain(entity.getId(), companyId));
        if (effective == null) {
            throw aclUnavailable("ACL permission snapshot is unavailable");
        }
        if (effective.inherited()) {
            throw new DocumentNotFoundException("Resource not found");
        }
    }

    private void applyEffective(Document doc, UUID companyId) {
        requireAclAvailable();
        if (doc == null || doc.getId() == null) {
            return;
        }
        EffectivePermission effective = permissionService.load(acl.currentSubject(),
                ResourceType.DOCUMENT, doc.getId(), documentChain(doc.getId(), companyId));
        if (effective == null) {
            throw aclUnavailable("ACL permission snapshot is unavailable");
        }
        doc.setEffectivePermission(effective.level() == null ? null : effective.level().name());
    }

    private String levelName(EffectivePermission effective) {
        if (effective == null || effective.level() == null) {
            return null;
        }
        return effective.level().name();
    }

    /**
     * B7.1: one ACL batch per window. A DRAFT document only survives when the winning grant is its
     * own (direct or creator {@code MANAGE}); folder inheritance never makes a DRAFT visible.
     *
     * <p>RF-01 / M-02: a row anchored only on the physical root is dropped here, as a step of the
     * same projection - never in the repository - so the total is the visible one.</p>
     */
    private WindowOutcome<DocumentEntity> projectDocumentWindow(UUID companyId, List<DocumentEntity> window,
                                                                UUID rootId) {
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
        Map<UUID, EffectivePermission> levels = resolveInChunks(acl.currentSubject(), refs, chains);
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
        return new WindowOutcome<>(HiddenStructuralRow.withoutHiddenStructuralRows(visible, rootId), levels);
    }

    /**
     * B7.1 exact projection. Candidates come from the repository in windows of at most
     * {@link #ACL_WINDOW_SIZE} ordered by {@code createdAt DESC, id ASC}; every window is resolved
     * by exactly one ACL batch and only READ-or-above rows survive. The returned size is therefore
     * the exact size of the visible set - never {@code count - hidden} and never a guess derived
     * from the requested page.
     *
     * <p>Fail-closed budget: more than {@link #ACL_MAX_WINDOWS} windows / {@link
     * #ACL_MAX_CANDIDATES} candidates, a blown deadline, an inconsistent window or any query
     * failure answers a generic 503 with no partial content and no partial total.</p>
     */
    private Projection<DocumentEntity> scanProjected(String operation, UUID companyId,
                                                     CandidateWindow<DocumentEntity> source,
                                                     ProjectionStep<DocumentEntity> step) {
        long startedAtNanos = System.nanoTime();
        requireWithinDeadline(operation, companyId, startedAtNanos, 0, 0);
        List<DocumentEntity> visible = new ArrayList<>();
        Map<UUID, EffectivePermission> levels = new LinkedHashMap<>();
        Set<UUID> consumed = new HashSet<>();
        int offset = 0;
        int windows = 0;
        try {
            while (true) {
                List<DocumentEntity> window = source.load(offset, ACL_WINDOW_SIZE);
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
                for (DocumentEntity candidate : window) {
                    if (candidate == null || !consumed.add(candidate.getId())) {
                        log.error("acl_projection_inconsistent operation={} company={} windows={}",
                                operation, companyId, windows);
                        throw projectionUnavailable(operation);
                    }
                }
                WindowOutcome<DocumentEntity> outcome = step.apply(companyId, window);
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

    private Page<Document> toPage(Projection<DocumentEntity> projection, Pageable capped,
                                  Function<DocumentEntity, Document> mapperFunction) {
        List<DocumentEntity> items = projection.items();
        int from = (int) Math.min(capped.getOffset(), items.size());
        int to = Math.min(from + capped.getPageSize(), items.size());
        List<Document> content = new ArrayList<>(Math.max(to - from, 0));
        for (DocumentEntity item : items.subList(from, to)) {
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

    private Map<UUID, EffectivePermission> resolveInChunks(NodeSubject subject, List<NodeRef> refs,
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
                    subject, ResourceType.DOCUMENT, slice, sliceChains);
            if (batch == null) {
                throw aclUnavailable("ACL permission snapshot is unavailable");
            }
            resolved.putAll(batch);
        }
        return resolved;
    }

    private List<PathNode> documentChain(UUID documentId, UUID companyId) {
        List<PathNode> chain = acl.documentChain(documentId, companyId);
        if (chain == null || chain.stream().anyMatch(Objects::isNull)) {
            throw aclUnavailable("ACL inheritance snapshot is unavailable");
        }
        return List.copyOf(chain);
    }

    private List<PathNode> folderChain(UUID folderId, UUID companyId) {
        List<PathNode> chain = acl.folderChain(folderId, companyId);
        if (chain == null || chain.stream().anyMatch(Objects::isNull)) {
            throw aclUnavailable("ACL inheritance snapshot is unavailable");
        }
        return List.copyOf(chain);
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

    UUID requireParentFolder(UUID parentFolderId, UUID companyId) {
        if (parentFolderId == null) {
            throw new ParentFolderRequiredException("PARENT_FOLDER_REQUIRED: document requires a parent folder");
        }
        FolderEntity folder = folderRepository.findByIdAndCompany(parentFolderId, companyId)
                .orElseThrow(() -> new FolderNotFoundException("Resource not found"));
        if (folder.getCode() == FolderCode.ROOT) {
            throw new RootCannotContainDocumentsException("ROOT_CANNOT_CONTAIN_DOCUMENTS: root cannot contain documents");
        }
        return folder.getId();
    }

    record StoredRef(String hash, String key, long size, String mime, boolean deduped) {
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

    /** Visible rows of one window plus the effective permission resolved for every candidate. */
    private record WindowOutcome<T>(List<T> items, Map<UUID, EffectivePermission> levels) {
    }

    /** Result of a full projection: every visible row in total order and their resolved levels. */
    private record Projection<T>(List<T> items, Map<UUID, EffectivePermission> levels) {
    }

    private record CompanyDocumentWindow(DocumentRepository repository, UUID companyId, String q,
                                         DocumentStatus status, UUID documentTypeId)
            implements CandidateWindow<DocumentEntity> {

        @Override
        public List<DocumentEntity> load(int offset, int limit) {
            return repository.findActiveByCompanyWindow(companyId, q, status, documentTypeId, offset, limit);
        }

        @Override
        public boolean hasBeyond(int offset) {
            return repository.hasActiveByCompanyCandidateBeyond(companyId, q, status, documentTypeId, offset);
        }
    }

    /** ADR-003 §3.5.4: native containment sibling, chosen only when a metadata pair is present. */
    private record CompanyDocumentMetadataWindow(DocumentRepository repository, UUID companyId, String q,
                                                 DocumentStatus status, UUID documentTypeId,
                                                 String metadataPredicateJson)
            implements CandidateWindow<DocumentEntity> {

        @Override
        public List<DocumentEntity> load(int offset, int limit) {
            return repository.findActiveByCompanyWindowWithMetadata(companyId, q, status, documentTypeId,
                    metadataPredicateJson, offset, limit);
        }

        @Override
        public boolean hasBeyond(int offset) {
            return repository.hasActiveByCompanyCandidateBeyondWithMetadata(companyId, q, status,
                    documentTypeId, metadataPredicateJson, offset);
        }
    }
}
