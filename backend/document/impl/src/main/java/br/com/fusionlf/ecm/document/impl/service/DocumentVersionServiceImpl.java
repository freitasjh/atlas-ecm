package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.DocumentDownloadAuditService;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.events.ContentDownloaded;
import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import br.com.fusionlf.ecm.document.api.events.VersionCreated;
import br.com.fusionlf.ecm.document.api.exception.ArchivedImmutableException;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.StorageInconsistentException;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.document.api.port.MalwareScanner;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionCheckInWriter;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentVersionEntity;
import br.com.fusionlf.ecm.document.impl.infra.validation.MagicBytesValidator;
import br.com.fusionlf.ecm.document.impl.mapper.DocumentDomainMapper;
import br.com.fusionlf.ecm.document.impl.repository.ContentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentVersionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class DocumentVersionServiceImpl implements DocumentVersionService, DocumentVersionCheckInWriter {

    private static final Logger log = LoggerFactory.getLogger(DocumentVersionServiceImpl.class);

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final ContentRepository contentRepository;
    private final ContentStorage storage;
    private final DocumentTypeValidator typeValidator;
    private final br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService typeService; // optional, for stamping
    private final MalwareScanner malwareScanner;
    private final DocumentEventPublisher publisher;
    private final UploadRateLimiter rateLimiter;
    private final DocumentDomainMapper mapper;
    private final AclGate permissionService;
    private final AclContextAssembler acl;
    private final DocumentLockGuard lockGuard;
    private final DocumentAuditRecorder audit;
    private final DocumentDownloadAuditService downloadAudit;
    private final boolean enforcementEnabled;

    public DocumentVersionServiceImpl(DocumentRepository documentRepository,
                                      DocumentVersionRepository versionRepository,
                                      ContentRepository contentRepository,
                                      ContentStorage storage,
                                      DocumentTypeValidator typeValidator,
                                      MalwareScanner malwareScanner,
                                      DocumentEventPublisher publisher,
                                      UploadRateLimiter rateLimiter,
                                      AclGate permissionService,
                                      AclContextAssembler acl,
                                     DocumentLockGuard lockGuard,
                                     AuditRecorder auditRecorder,
                                     DocumentDownloadAuditService downloadAudit,
                                     @Value("${atlas.acl.enforcement.enabled:true}") boolean enforcementEnabled) {
        this.documentRepository = Objects.requireNonNull(documentRepository, "documentRepository must not be null");
        this.versionRepository = Objects.requireNonNull(versionRepository, "versionRepository must not be null");
        this.contentRepository = Objects.requireNonNull(contentRepository, "contentRepository must not be null");
        this.storage = Objects.requireNonNull(storage, "storage must not be null");
        this.typeValidator = Objects.requireNonNull(typeValidator, "typeValidator must not be null");
        this.typeService = null;
        this.malwareScanner = Objects.requireNonNull(malwareScanner, "malwareScanner must not be null");
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
        this.permissionService = permissionService;
        this.acl = acl;
        this.lockGuard = Objects.requireNonNull(lockGuard, "lockGuard");
        this.audit = new DocumentAuditRecorder(auditRecorder);
        this.downloadAudit = Objects.requireNonNull(downloadAudit, "downloadAudit must not be null");
        this.enforcementEnabled = enforcementEnabled;
        this.mapper = DocumentDomainMapper.of();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentVersion createVersion(UUID documentId, InputStream content, String filename, String mimeType,
                                         String metadataJson) throws BaseException {
        lockGuard.assertNotLocked(documentId, CompanyContext.getCurrentCompanyId());
        return createVersion(documentId, content, filename, mimeType, metadataJson, VersionKind.MINOR);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentVersion createVersion(UUID documentId, InputStream content, String filename, String mimeType,
                                         String metadataJson, VersionKind versionKind) throws BaseException {
        lockGuard.assertNotLocked(documentId, CompanyContext.getCurrentCompanyId());
        return createVersionForCheckIn(documentId, content, filename, mimeType, metadataJson, versionKind);
    }

    // C-09/BE-05: check-in creates the version inside the lock transaction without reapplying the guard.
    @Override
    public DocumentVersion createVersionForCheckIn(UUID documentId, InputStream content, String filename,
                                                   String mimeType, String metadataJson,
                                                   VersionKind versionKind) throws BaseException {
        try {
            VersionKind effectiveKind = versionKind == null ? VersionKind.MINOR : versionKind;
            UUID companyId = requireCompanyId();
            DocumentEntity doc = loadActive(documentId, companyId);
            requireDocument(companyId, doc.getId(), PermissionLevel.WRITE);

            if (doc.getStatus() == DocumentStatus.ARCHIVED) {
                throw new ArchivedImmutableException("ARCHIVED_IMMUTABLE: archived document cannot gain versions");
            }

            if (content == null) {
                throw new DomainException("File content is required");
            }

            rateLimiter.check(CompanyContext.getCurrentUserId(), companyId);
            typeValidator.validate(doc.getDocumentTypeId(), metadataJson, companyId);

            Integer sv = null;
            if (typeService != null && doc.getDocumentTypeId() != null) {
                try { sv = typeService.schemaVersionForWrite(doc.getDocumentTypeId()); } catch (Exception e) { log.warn("schemaVersionForWrite failed for type {}", doc.getDocumentTypeId(), e); sv = null; }
            }
            byte[] head = peekHead(content, 64);

            MagicBytesValidator.validate(filename, mimeType, head);
            malwareScanner.scan(new ByteArrayInputStream(head), filename);

            InputStream full = new SequenceInputStream(new ByteArrayInputStream(head), content);
            ContentStorage.StoredContent stored = storage.store(full, companyId, filename, mimeType);

            boolean deduped = contentRepository.storeReference(companyId, stored.contentHash(),
                    stored.sizeBytes(), stored.mimeType(), stored.storageKey());

            int next = versionRepository.maxVersionNumber(documentId) + 1;
            DocumentVersionEntity version = buildVersion(documentId, next, stored, metadataJson, effectiveKind);
            version.setSchemaVersion(sv);
            DocumentVersionEntity saved;

            try {
                saved = versionRepository.save(version);
            } catch (DataIntegrityViolationException race) {
                next = versionRepository.maxVersionNumber(documentId) + 1;
                DocumentVersionEntity v2 = buildVersion(documentId, next, stored, metadataJson, effectiveKind);
                v2.setSchemaVersion(sv);
                saved = versionRepository.save(v2);
            }
            doc.setCurrentVersionId(saved.getId());
            documentRepository.update(doc);

            DocumentVersion result = mapper.toDomain(saved);
            result.setDeduped(deduped);

            log.info("doc_action=VERSION doc={} v={} company={} deduped={} by={}", documentId, next, companyId,
                    deduped, CompanyContext.getCurrentUserId());

            publisher.publish(new VersionCreated(documentId, next, stored.contentHash(), stored.mimeType(),
                    stored.sizeBytes(), CompanyContext.getCurrentUserId(), Instant.now()));

            audit.record(AuditAction.VERSION_CREATED, "DOCUMENT", documentId,
                    "doc:" + documentId + ":v" + next, null, "{\"versionNumber\":" + next + "}");
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error creating version for document {}", documentId, e);
            throw new BaseException("Error creating version", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentVersion createMetadataOnlyVersion(UUID documentId, String metadataJson) throws BaseException {
        lockGuard.assertNotLocked(documentId, CompanyContext.getCurrentCompanyId());
        return createMetadataOnlyVersion(documentId, metadataJson, VersionKind.MINOR);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentVersion createMetadataOnlyVersion(UUID documentId, String metadataJson,
                                                     VersionKind versionKind) throws BaseException {
        lockGuard.assertNotLocked(documentId, CompanyContext.getCurrentCompanyId());
        try {
            VersionKind effectiveKind = versionKind == null ? VersionKind.MINOR : versionKind;
            UUID companyId = requireCompanyId();
            DocumentEntity doc = loadActive(documentId, companyId);
            requireDocument(companyId, doc.getId(), PermissionLevel.WRITE);
            if (doc.getStatus() == DocumentStatus.ARCHIVED) {
                throw new ArchivedImmutableException("ARCHIVED_IMMUTABLE: archived document cannot gain versions");
            }
            rateLimiter.check(CompanyContext.getCurrentUserId(), companyId);
            typeValidator.validate(doc.getDocumentTypeId(), metadataJson, companyId);
            Integer sv2 = null;
            if (typeService != null && doc.getDocumentTypeId() != null) {
                try { sv2 = typeService.schemaVersionForWrite(doc.getDocumentTypeId()); } catch (Exception e) { log.warn("schemaVersionForWrite failed for type {}", doc.getDocumentTypeId(), e); sv2 = null; }
            }
            if (doc.getCurrentVersionId() == null) {
                throw new DomainException("File content is required for first version");
            }
            DocumentVersionEntity source = versionRepository.findById(doc.getCurrentVersionId())
                    .orElseThrow(() -> new DocumentNotFoundException("Version not found"));
            if (!storage.exists(companyId, source.getStorageKey())) {
                throw new DocumentNotFoundException("CONTENT_MISSING: source content not found");
            }
            contentRepository.incrementRefCount(companyId, source.getContentHash());
            int next = versionRepository.maxVersionNumber(documentId) + 1;
            DocumentVersionEntity created = new DocumentVersionEntity();
            created.setDocumentId(documentId);
            created.setVersionNumber(next);
            created.setContentHash(source.getContentHash());
            created.setSizeBytes(source.getSizeBytes());
            created.setMimeType(source.getMimeType());
            created.setStorageKey(source.getStorageKey());
            created.setMetadataJson(metadataJson == null || metadataJson.isBlank() ? "{}" : metadataJson);
            created.setSchemaVersion(sv2);
            created.setVersionKind(effectiveKind);
            created.setCreatedBy(CompanyContext.getCurrentUserId());
            DocumentVersionEntity saved;
            try {
                saved = versionRepository.save(created);
            } catch (DataIntegrityViolationException race) {
                next = versionRepository.maxVersionNumber(documentId) + 1;
                created.setVersionKind(effectiveKind);
                created.setVersionNumber(next);
                saved = versionRepository.save(created);
            }
            doc.setCurrentVersionId(saved.getId());
            documentRepository.update(doc);
            DocumentVersion result = mapper.toDomain(saved);
            log.info("doc_action=VERSION_METADATA_ONLY doc={} v={} company={} by={}", documentId, next,
                    companyId, CompanyContext.getCurrentUserId());
            publisher.publish(new VersionCreated(documentId, next, saved.getContentHash(), saved.getMimeType(),
                    saved.getSizeBytes(), CompanyContext.getCurrentUserId(), Instant.now()));
            audit.record(AuditAction.VERSION_CREATED, "DOCUMENT", documentId,
                    "doc:" + documentId + ":v" + next, null, "{\"versionNumber\":" + next + "}");
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error creating metadata-only version for document {}", documentId, e);
            throw new BaseException("Error creating version", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<DocumentVersion> listVersions(UUID documentId, Pageable pageable) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            loadActive(documentId, companyId);
            requireDocument(companyId, documentId, PermissionLevel.READ);
            enforceDraftVisibility(documentId, companyId);
            Pageable capped = cap(pageable);
            Page<DocumentVersionEntity> page = versionRepository.findByDocument(documentId, capped);
            List<DocumentVersion> content = page.getContent().stream().map(mapper::toDomain).toList();
            return new PageImpl<>(content, capped, page.getTotalElements());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error listing versions for document {}", documentId, e);
            throw new BaseException("Error listing versions", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public DocumentVersion findVersion(UUID documentId, int version) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            loadActive(documentId, companyId);
            requireDocument(companyId, documentId, PermissionLevel.READ);
            enforceDraftVisibility(documentId, companyId);
            DocumentVersionEntity entity = versionRepository.findByDocumentAndNumber(documentId, version)
                    .orElseThrow(() -> new DocumentNotFoundException("Resource not found"));
            return mapper.toDomain(entity);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error finding version {} of document {}", version, documentId, e);
            throw new BaseException("Error finding version", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentVersion restore(UUID documentId, int version) throws BaseException {
        lockGuard.assertNotLocked(documentId, CompanyContext.getCurrentCompanyId());
        return restore(documentId, version, VersionKind.MINOR);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentVersion restore(UUID documentId, int version, VersionKind versionKind) throws BaseException {
        lockGuard.assertNotLocked(documentId, CompanyContext.getCurrentCompanyId());
        try {
            VersionKind effectiveKind = versionKind == null ? VersionKind.MINOR : versionKind;
            UUID companyId = requireCompanyId();
            DocumentEntity doc = loadActive(documentId, companyId);
            requireDocument(companyId, doc.getId(), PermissionLevel.WRITE);
            if (doc.getStatus() == DocumentStatus.ARCHIVED) {
                throw new ArchivedImmutableException("ARCHIVED_IMMUTABLE: archived document cannot be restored");
            }
            DocumentVersionEntity source = versionRepository.findByDocumentAndNumber(documentId, version)
                    .orElseThrow(() -> new DocumentNotFoundException("Resource not found"));
            if (!storage.exists(companyId, source.getStorageKey())) {
                throw new StorageInconsistentException("STORAGE_INCONSISTENT: source content missing");
            }
            contentRepository.incrementRefCount(companyId, source.getContentHash());
            int next = versionRepository.maxVersionNumber(documentId) + 1;
            DocumentVersionEntity created = new DocumentVersionEntity();
            created.setDocumentId(documentId);
            created.setVersionNumber(next);
            created.setContentHash(source.getContentHash());
            created.setSizeBytes(source.getSizeBytes());
            created.setMimeType(source.getMimeType());
            created.setStorageKey(source.getStorageKey());
            created.setMetadataJson(source.getMetadataJson());
            created.setVersionKind(effectiveKind);
            created.setCreatedBy(CompanyContext.getCurrentUserId());
            DocumentVersionEntity saved;
            try {
                saved = versionRepository.save(created);
            } catch (DataIntegrityViolationException race) {
                next = versionRepository.maxVersionNumber(documentId) + 1;
                created.setVersionKind(effectiveKind);
                created.setVersionNumber(next);
                saved = versionRepository.save(created);
            }
            doc.setCurrentVersionId(saved.getId());
            documentRepository.update(doc);
            DocumentVersion result = mapper.toDomain(saved);
            log.info("doc_action=RESTORE doc={} from_v={} to_v={} company={} by={}", documentId, version, next,
                    companyId, CompanyContext.getCurrentUserId());
            publisher.publish(new VersionCreated(documentId, next, saved.getContentHash(), saved.getMimeType(),
                    saved.getSizeBytes(), CompanyContext.getCurrentUserId(), Instant.now()));
            audit.record(AuditAction.VERSION_RESTORED, "DOCUMENT", documentId,
                    "doc:" + documentId + ":restore:v" + version + ":to:v" + next, null,
                    "{\"restoredFromVersion\":" + version + ",\"versionNumber\":" + next + "}");
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error restoring version {} of document {}", version, documentId, e);
            throw new BaseException("Error restoring version", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public InputStream openContent(UUID documentId, Integer version) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentEntity doc = loadActive(documentId, companyId);
            requireDocument(companyId, doc.getId(), PermissionLevel.READ);
            enforceDraftVisibility(documentId, companyId);
            DocumentVersionEntity target;
            if (version == null) {
                if (doc.getCurrentVersionId() == null) {
                    throw new DocumentNotFoundException("Document has no content yet");
                }
                target = versionRepository.findById(doc.getCurrentVersionId())
                        .orElseThrow(() -> new DocumentNotFoundException("Version not found"));
            } else {
                target = versionRepository.findByDocumentAndNumber(documentId, version)
                        .orElseThrow(() -> new DocumentNotFoundException("Resource not found"));
            }
            log.info("doc_action=DOWNLOAD doc={} v={} by={} tenant={}", documentId, target.getVersionNumber(),
                    CompanyContext.getCurrentUserId(), companyId);
            publisher.publish(new ContentDownloaded(documentId, target.getVersionNumber(),
                    target.getContentHash(), CompanyContext.getCurrentUserId(), Instant.now()));
            try {
                return storage.load(companyId, target.getStorageKey());
            } catch (StorageInconsistentException e) {
                throw new DocumentNotFoundException("CONTENT_MISSING: content not found for version "
                        + target.getVersionNumber());
            }
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error opening content of document {}", documentId, e);
            throw new BaseException("Error opening content", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void recordDownload(UUID documentId, int versionNumber) throws BaseException {
        // COV-008 (ADR-002 section 3.4) via the DocumentVersionService port
        // (C-10 batch 7.1): the proof runs in its own short REQUIRED write tx
        // AFTER openContent (SUPPORTS/readOnly) committed nothing and BEFORE
        // the controller hands the stream to the response. The company is the
        // persisted document company resolved here from the result (never
        // client input) so the audit row satisfies fk_audit_event_company
        // even when the ambient context is absent or belongs to another
        // scope; actor/IP enrichment still comes from the ambient context.
        // Recorder failure propagates as AuditUnavailableException (503) and
        // the controller closes the stream with zero content bytes.
        if (documentId == null) {
            throw new DomainException("Document id is required");
        }
        UUID companyId = documentRepository.findCompanyIdById(documentId)
                .orElseThrow(() -> new DocumentNotFoundException("Resource not found"));
        // Delegates to the typed boundary (REQUIRED, own short tx) so the
        // proof -- and any recorder failure -- goes through the single
        // download port impl instead of an ad-hoc draft here.
        downloadAudit.recordDownload(companyId, documentId, versionNumber);
    }

    private DocumentEntity loadActive(UUID id, UUID companyId) {
        if (id == null) {
            throw new DomainException("Document id is required");
        }
        return documentRepository.findActiveByIdAndCompany(id, companyId)
                .orElseThrow(() -> new DocumentNotFoundException("Resource not found"));
    }

    private void requireDocument(UUID companyId, UUID documentId, PermissionLevel minimum) {
        requireAclAvailable();
        permissionService.require(acl.currentSubject(), ResourceType.DOCUMENT, documentId,
                documentChain(documentId, companyId), minimum);
    }

    private void enforceDraftVisibility(UUID documentId, UUID companyId) {
        requireAclAvailable();
        DocumentEntity entity = documentRepository.findActiveByIdAndCompany(documentId, companyId)
                .orElse(null);
        if (entity == null || entity.getStatus() != DocumentStatus.DRAFT) {
            return;
        }
        EffectivePermission effective = permissionService.load(acl.currentSubject(),
                ResourceType.DOCUMENT, documentId, documentChain(documentId, companyId));
        if (effective == null) {
            throw aclUnavailable("ACL permission snapshot is unavailable");
        }
        if (effective.inherited()) {
            throw new DocumentNotFoundException("Resource not found");
        }
    }

    private DocumentVersionEntity buildVersion(UUID documentId, int number, ContentStorage.StoredContent stored,
                                               String metadataJson, VersionKind versionKind) {
        DocumentVersionEntity version = new DocumentVersionEntity();
        version.setDocumentId(documentId);
        version.setVersionNumber(number);
        version.setVersionKind(versionKind == null ? VersionKind.MINOR : versionKind);
        version.setContentHash(stored.contentHash());
        version.setSizeBytes(stored.sizeBytes());
        version.setMimeType(stored.mimeType());
        version.setStorageKey(stored.storageKey());
        version.setMetadataJson(metadataJson == null || metadataJson.isBlank() ? "{}" : metadataJson);
        version.setCreatedBy(CompanyContext.getCurrentUserId());
        return version;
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

    private List<PathNode> documentChain(UUID documentId, UUID companyId) {
        List<PathNode> chain = acl.documentChain(documentId, companyId);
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
}
