package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.domain.DocumentLock;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.exception.CheckinCommentRequiredException;
import br.com.fusionlf.ecm.document.api.exception.DocumentLockConflictException;
import br.com.fusionlf.ecm.document.api.exception.DocumentLockedException;
import br.com.fusionlf.ecm.document.api.exception.LockHolderRequiredException;
import br.com.fusionlf.ecm.document.api.exception.LockManageRequiredException;
import br.com.fusionlf.ecm.document.api.service.DocumentLockService;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionCheckInWriter;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentLockEntity;
import br.com.fusionlf.ecm.document.impl.events.DocumentLockEventPublisher;
import br.com.fusionlf.ecm.document.impl.repository.DocumentLockRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class DocumentLockServiceImpl implements DocumentLockService {

    static final String CHECKOUT_SUCCESS_METRIC = "document_checkout_success";
    static final String CHECKOUT_CONFLICT_METRIC = "document_checkout_conflict";
    static final String CHECKIN_SUCCESS_METRIC = "document_checkin_success";
    static final String FORCE_UNLOCK_SUCCESS_METRIC = "document_force_unlock_success";

    private final DocumentRepository documentRepository;
    private final DocumentLockRepository lockRepository;
    private final AclGate aclGate;
    private final AclContextAssembler acl;
    private final DocumentLockEventPublisher events;
    private final ObjectProvider<DocumentVersionCheckInWriter> versionWriterProvider;
    private final MeterRegistry meterRegistry;
    private final DocumentAuditRecorder audit;
    private final long ttlMinutes;

    public DocumentLockServiceImpl(DocumentRepository documentRepository,
                                   DocumentLockRepository lockRepository,
                                   AclGate aclGate,
                                   AclContextAssembler acl,
                                   DocumentLockEventPublisher events,
                                   ObjectProvider<DocumentVersionCheckInWriter> versionWriterProvider,
                                   MeterRegistry meterRegistry,
                                   AuditRecorder auditRecorder,
                                   @Value("${atlas.document.lock-ttl-minutes:480}") long ttlMinutes) {
        this.documentRepository = Objects.requireNonNull(documentRepository, "documentRepository");
        this.lockRepository = Objects.requireNonNull(lockRepository, "lockRepository");
        this.aclGate = Objects.requireNonNull(aclGate, "aclGate");
        this.acl = Objects.requireNonNull(acl, "acl");
        this.events = Objects.requireNonNull(events, "events");
        this.versionWriterProvider = Objects.requireNonNull(versionWriterProvider, "versionWriterProvider");
        this.meterRegistry = Objects.requireNonNull(meterRegistry, "meterRegistry");
        this.audit = new DocumentAuditRecorder(auditRecorder);
        if (ttlMinutes <= 0) {
            throw new IllegalArgumentException("atlas.document.lock-ttl-minutes must be positive");
        }
        this.ttlMinutes = ttlMinutes;
        for (String name : new String[]{CHECKOUT_SUCCESS_METRIC, CHECKOUT_CONFLICT_METRIC,
                CHECKIN_SUCCESS_METRIC, FORCE_UNLOCK_SUCCESS_METRIC}) {
            meterRegistry.counter(name);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentLock checkOut(UUID documentId, String comment) {
        if (comment != null && comment.length() > 1000) {
            throw new DomainException("comment must be at most 1000 characters");
        }
        UUID companyId = requireCompanyId();
        DocumentEntity doc = requireDocument(companyId, documentId, PermissionLevel.WRITE);
        UUID holder = requireCompanyUserId();
        UUID baseVersionId = doc.getCurrentVersionId();
        if (baseVersionId == null) {
            throw new DomainException("Document has no current version to check out");
        }

        Instant now = Instant.now();
        Instant expiresAt = now.plus(ttlMinutes, ChronoUnit.MINUTES);
        DocumentLockEntity candidate = newLock(documentId, companyId, holder, UUID.randomUUID(),
                baseVersionId, comment, now, expiresAt);

        if (lockRepository.insertIfAbsent(candidate) > 0) {
            meterRegistry.counter(CHECKOUT_SUCCESS_METRIC).increment();
            DocumentLock lock = toDomain(candidate, now);
            audit.record(AuditAction.DOCUMENT_CHECKED_OUT, "DOCUMENT", documentId,
                    "document:" + documentId + ":check-out:" + lock.lockToken(), null, null);
            events.checkedOut(companyId, lock, now);
            return lock;
        }

        DocumentLockEntity existing = lockRepository.findByDocumentAndCompany(documentId, companyId)
                .orElseThrow(this::conflict);
        if (holder.equals(existing.getHolderCompanyUserId())) {
            if (!lockRepository.renew(documentId, existing.getLockToken(), holder, expiresAt)) {
                throw conflict();
            }
            meterRegistry.counter(CHECKOUT_SUCCESS_METRIC).increment();
            // Batch 5.1: same-holder renewal PERSISTS (extends expiresAt) and records
            // DOCUMENT_CHECKED_OUT -- the sweep denominator counts every persisted
            // check-out, renewal included; no new literal is invented for renewals.
            audit.record(AuditAction.DOCUMENT_CHECKED_OUT, "DOCUMENT", documentId,
                    "document:" + documentId + ":check-out:" + existing.getLockToken(), null, null);
            return toDomain(newLock(documentId, companyId, holder, existing.getLockToken(),
                    existing.getBaseVersionId(), existing.getComment(), existing.getAcquiredAt(), expiresAt), now);
        }
        if (!existing.getExpiresAt().isAfter(now)) {
            UUID newToken = UUID.randomUUID();
            if (!lockRepository.takeOver(documentId, existing.getLockToken(), holder, newToken,
                    baseVersionId, comment, now, expiresAt, now)) {
                throw conflict();
            }
            meterRegistry.counter(CHECKOUT_SUCCESS_METRIC).increment();
            DocumentLock lock = toDomain(newLock(documentId, companyId, holder, newToken,
                    baseVersionId, comment, now, expiresAt), now);
            audit.record(AuditAction.DOCUMENT_CHECKED_OUT, "DOCUMENT", documentId,
                    "document:" + documentId + ":check-out:" + newToken, null, null);
            events.checkedOut(companyId, lock, now);
            return lock;
        }
        UUID holderId = existing.getHolderCompanyUserId();
        meterRegistry.counter(CHECKOUT_CONFLICT_METRIC).increment();
        throw new DocumentLockedException(holderId);
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<DocumentLock> find(UUID documentId) {
        UUID companyId = requireCompanyId();
        requireDocument(companyId, documentId, PermissionLevel.READ);
        return lockRepository.findByDocumentAndCompany(documentId, companyId)
                .map(lock -> toDomain(lock, Instant.now()));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentVersion checkIn(UUID documentId, UUID lockToken, String comment, InputStream content,
                                   String filename, String mimeType, String metadataJson,
                                   VersionKind versionKind) {
        String trimmedComment = comment == null ? "" : comment.trim();
        if (trimmedComment.length() < 10 || trimmedComment.length() > 1000) {
            throw new CheckinCommentRequiredException();
        }
        UUID companyId = requireCompanyId();
        requireDocument(companyId, documentId, PermissionLevel.WRITE);
        UUID actor = requireCompanyUserId();
        DocumentLockEntity lock = lockRepository.findByDocumentAndCompany(documentId, companyId)
                .orElseThrow(DocumentLockConflictException::new);
        if (lockToken == null || !lockToken.equals(lock.getLockToken())) {
            throw new DocumentLockConflictException();
        }

        Instant now = Instant.now();
        UUID effectiveToken = lock.getLockToken();
        if (!lock.getExpiresAt().isAfter(now)) {
            effectiveToken = UUID.randomUUID();
            if (!lockRepository.takeOver(documentId, lock.getLockToken(), actor, effectiveToken,
                    lock.getBaseVersionId(), lock.getComment(), now,
                    now.plus(ttlMinutes, ChronoUnit.MINUTES), now)) {
                throw new DocumentLockConflictException();
            }
            events.checkedOut(companyId, toDomain(newLock(documentId, companyId, actor, effectiveToken,
                    lock.getBaseVersionId(), lock.getComment(), now,
                    now.plus(ttlMinutes, ChronoUnit.MINUTES)), now), now);
        }

        VersionKind effectiveKind = versionKind == null ? VersionKind.MINOR : versionKind;
        DocumentVersionCheckInWriter writer = versionWriterProvider.getIfAvailable();
        if (writer == null) {
            throw new IllegalStateException("DocumentVersionCheckInWriter is not available");
        }
        DocumentVersion created = writer.createVersionForCheckIn(documentId, content, filename,
                mimeType, metadataJson, effectiveKind);
        if (!lockRepository.deleteByDocumentAndToken(documentId, effectiveToken)) {
            throw new DocumentLockConflictException();
        }
        events.checkedIn(companyId, documentId, actor, effectiveToken, lock.getBaseVersionId(),
                created.getVersionNumber(), effectiveKind, comment, now);
        audit.record(AuditAction.DOCUMENT_CHECKED_IN, "DOCUMENT", documentId,
                "document:" + documentId + ":check-in:" + effectiveToken, null,
                "{\"versionNumber\":" + created.getVersionNumber() + "}");
        incrementCheckinSuccess();
        return created;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void discard(UUID documentId) {
        UUID companyId = requireCompanyId();
        requireDocument(companyId, documentId, PermissionLevel.WRITE);
        UUID holder = requireCompanyUserId();
        DocumentLockEntity lock = lockRepository.findByDocumentAndCompany(documentId, companyId)
                .orElseThrow(DocumentLockConflictException::new);
        if (!holder.equals(lock.getHolderCompanyUserId())) {
            throw new LockHolderRequiredException();
        }
        if (!lockRepository.deleteByDocumentAndToken(documentId, lock.getLockToken())) {
            throw new DocumentLockConflictException();
        }
        audit.record(AuditAction.DOCUMENT_LOCK_RELEASED, "DOCUMENT", documentId,
                "document:" + documentId + ":discard:" + lock.getLockToken(), null, null);
        events.discarded(companyId, documentId, holder, lock.getLockToken(), Instant.now());
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void forceUnlock(UUID documentId, String reason) {
        UUID companyId = requireCompanyId();
        try {
            requireDocument(companyId, documentId, PermissionLevel.MANAGE);
        } catch (NodeAccessDeniedException denied) {
            throw new LockManageRequiredException();
        }
        if (reason != null && reason.length() > 255) {
            throw new DomainException("reason must be at most 255 characters");
        }
        DocumentLockEntity lock = lockRepository.findByDocumentAndCompany(documentId, companyId)
                .orElseThrow(DocumentLockConflictException::new);
        if (!lockRepository.deleteByDocumentAndToken(documentId, lock.getLockToken())) {
            throw new DocumentLockConflictException();
        }
        events.forceReleased(companyId, documentId, requireCompanyUserId(),
                lock.getHolderCompanyUserId(), lock.getLockToken(), reason, Instant.now());
        audit.record(AuditAction.DOCUMENT_FORCE_UNLOCKED, "DOCUMENT", documentId,
                "document:" + documentId + ":force-unlock:" + lock.getLockToken(), null, null);
        meterRegistry.counter(FORCE_UNLOCK_SUCCESS_METRIC).increment();
    }

    void incrementCheckinSuccess() {
        meterRegistry.counter(CHECKIN_SUCCESS_METRIC).increment();
    }

    private DocumentLockConflictException conflict() {
        meterRegistry.counter(CHECKOUT_CONFLICT_METRIC).increment();
        return new DocumentLockConflictException();
    }

    private DocumentEntity requireDocument(UUID companyId, UUID documentId, PermissionLevel minimum) {
        DocumentEntity doc = documentRepository.findActiveByIdAndCompany(documentId, companyId)
                .orElseThrow(() -> new TenantResourceNotFoundException("Resource not found"));
        aclGate.require(acl.currentSubject(), ResourceType.DOCUMENT, documentId,
                acl.documentChain(documentId, companyId), minimum);
        return doc;
    }

    private UUID requireCompanyId() {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new TenantResourceNotFoundException("Resource not found");
        }
        return companyId;
    }

    private UUID requireCompanyUserId() {
        UUID companyUserId = CompanyContext.getCurrentCompanyUserId();
        if (companyUserId == null) {
            throw new TenantResourceNotFoundException("Resource not found");
        }
        return companyUserId;
    }

    private DocumentLockEntity newLock(UUID documentId, UUID companyId, UUID holder, UUID token,
                                       UUID baseVersionId, String comment, Instant acquiredAt,
                                       Instant expiresAt) {
        DocumentLockEntity lock = new DocumentLockEntity();
        lock.setDocumentId(documentId);
        lock.setCompanyId(companyId);
        lock.setHolderCompanyUserId(holder);
        lock.setLockToken(token);
        lock.setBaseVersionId(baseVersionId);
        lock.setComment(comment);
        lock.setAcquiredAt(acquiredAt);
        lock.setExpiresAt(expiresAt);
        return lock;
    }

    private DocumentLock toDomain(DocumentLockEntity entity, Instant now) {
        return new DocumentLock(entity.getDocumentId(), entity.getCompanyId(), entity.getLockToken(),
                entity.getHolderCompanyUserId(), entity.getBaseVersionId(), entity.getComment(),
                entity.getAcquiredAt(), entity.getExpiresAt(), now);
    }
}
