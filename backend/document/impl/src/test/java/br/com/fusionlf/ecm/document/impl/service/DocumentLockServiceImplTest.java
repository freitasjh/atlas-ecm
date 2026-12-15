package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.domain.DocumentLock;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.exception.CheckinCommentRequiredException;
import br.com.fusionlf.ecm.document.api.exception.DocumentLockConflictException;
import br.com.fusionlf.ecm.document.api.exception.DocumentLockedException;
import br.com.fusionlf.ecm.document.api.exception.LockHolderRequiredException;
import br.com.fusionlf.ecm.document.api.exception.LockManageRequiredException;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionCheckInWriter;
import br.com.fusionlf.ecm.document.fake.DocumentFake;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentLockEntity;
import br.com.fusionlf.ecm.document.impl.events.DocumentLockEventPublisher;
import br.com.fusionlf.ecm.document.impl.repository.DocumentLockRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class DocumentLockServiceImplTest {

    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private DocumentLockRepository lockRepository;
    @Mock
    private AclGate aclGate;
    @Mock
    private AclContextAssembler acl;
    @Mock
    private DocumentLockEventPublisher events;
    @Mock
    private DocumentVersionCheckInWriter versionService;
    @Mock
    private ObjectProvider<DocumentVersionCheckInWriter> versionWriterProvider;
    @Mock
    private AuditRecorder auditRecorder;

    private SimpleMeterRegistry meterRegistry;
    private DocumentLockServiceImpl service;

    private final UUID companyId = DocumentFake.companyId();
    private final UUID userId = UUID.randomUUID();
    private final UUID companyUserId = UUID.randomUUID();
    private final UUID otherHolderId = UUID.randomUUID();
    private final UUID documentId = UUID.randomUUID();
    private final UUID baseVersionId = UUID.randomUUID();
    private final NodeSubject subject = new NodeSubject(companyId, companyUserId, List.of());

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, userId, companyUserId, List.of("COMPANY_MEMBER"));
        meterRegistry = new SimpleMeterRegistry();
        service = new DocumentLockServiceImpl(documentRepository, lockRepository, aclGate, acl, events,
                versionWriterProvider, meterRegistry, auditRecorder, 480L);
        org.mockito.Mockito.lenient().doReturn(subject).when(acl).currentSubject();
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("free document: atomic insert wins, TTL is 480 minutes and checked-out event is emitted")
    void whenCheckoutOnFreeDocument_thenInsertAndPublish() {
        stubDocument();
        doReturn(1).when(lockRepository).insertIfAbsent(any(DocumentLockEntity.class));

        DocumentLock lock = service.checkOut(documentId, "editing contract");

        ArgumentCaptor<DocumentLockEntity> inserted = ArgumentCaptor.forClass(DocumentLockEntity.class);
        verify(lockRepository).insertIfAbsent(inserted.capture());
        assertThat(inserted.getValue().getCompanyId()).isEqualTo(companyId);
        assertThat(inserted.getValue().getHolderCompanyUserId()).isEqualTo(companyUserId);
        assertThat(inserted.getValue().getBaseVersionId()).isEqualTo(baseVersionId);
        assertThat(inserted.getValue().getLockToken()).isEqualTo(lock.lockToken());
        assertThat(ChronoUnit.MINUTES.between(inserted.getValue().getAcquiredAt(),
                inserted.getValue().getExpiresAt())).isEqualTo(480);
        assertThat(lock.isExpired()).isFalse();
        verify(aclGate).require(eq(subject), eq(ResourceType.DOCUMENT), eq(documentId), any(),
                eq(PermissionLevel.WRITE));
        verify(events).checkedOut(eq(companyId), any(DocumentLock.class), any(Instant.class));
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.DOCUMENT_CHECKED_OUT);
        assertThat(audit.getValue().outcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(audit.getValue().resourceId()).isEqualTo(documentId);
        assertThat(meterRegistry.get(DocumentLockServiceImpl.CHECKOUT_SUCCESS_METRIC).counter().count())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("check-out comment longer than the VARCHAR(1000) column is rejected before any write")
    void whenCheckoutCommentTooLong_thenRejected() {
        String comment = "x".repeat(1001);

        assertThatThrownBy(() -> service.checkOut(documentId, comment))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("1000");
        verify(documentRepository, never()).findActiveByIdAndCompany(any(), any());
        verify(lockRepository, never()).insertIfAbsent(any(DocumentLockEntity.class));
    }

    @Test
    @DisplayName("check-out comment at exactly 1000 characters is accepted")
    void whenCheckoutCommentAtLimit_thenAccepted() {
        stubDocument();
        doReturn(1).when(lockRepository).insertIfAbsent(any(DocumentLockEntity.class));

        DocumentLock lock = service.checkOut(documentId, "x".repeat(1000));

        ArgumentCaptor<DocumentLockEntity> inserted = ArgumentCaptor.forClass(DocumentLockEntity.class);
        verify(lockRepository).insertIfAbsent(inserted.capture());
        assertThat(inserted.getValue().getComment()).hasSize(1000).isEqualTo(lock.comment());
    }

    @Test
    @DisplayName("same holder renewal keeps the token and records CHECKED_OUT (it persists)")
    void whenCheckoutBySameHolder_thenRenewWithoutEvent() {
        UUID token = UUID.randomUUID();
        stubDocument();
        doReturn(0).when(lockRepository).insertIfAbsent(any(DocumentLockEntity.class));
        DocumentLockEntity existing = lock(companyUserId, token, Instant.now().plusSeconds(60));
        existing.setComment("stored comment");
        doReturn(Optional.of(existing))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);
        doReturn(true).when(lockRepository).renew(eq(documentId), eq(token), eq(companyUserId), any(Instant.class));

        DocumentLock lock = service.checkOut(documentId, "ignored new comment");

        assertThat(lock.lockToken()).isEqualTo(token);
        assertThat(lock.comment()).isEqualTo("stored comment");
        verify(lockRepository).renew(eq(documentId), eq(token), eq(companyUserId), any(Instant.class));
        verify(events, never()).checkedOut(any(), any(), any());
        // Batch 5.1: renewal PERSISTS (new expiresAt) so it records DOCUMENT_CHECKED_OUT
        // under the same lock token; the outbox event stays unwired on renewal (unchanged).
        ArgumentCaptor<AuditEventDraft> auditCaptor = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(auditCaptor.capture());
        assertThat(auditCaptor.getValue().action())
                .isEqualTo(br.com.fusionlf.ecm.audit.api.domain.AuditAction.DOCUMENT_CHECKED_OUT);
    }

    @Test
    @DisplayName("active lock from another member: 409 body exposes only holderCompanyUserId")
    void whenCheckoutByOtherHolder_thenConflictWithOnlyHolderId() {
        UUID token = UUID.randomUUID();
        stubDocument();
        doReturn(0).when(lockRepository).insertIfAbsent(any(DocumentLockEntity.class));
        doReturn(Optional.of(lock(otherHolderId, token, Instant.now().plusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);

        assertThatThrownBy(() -> service.checkOut(documentId, "stealing"))
                .isInstanceOfSatisfying(DocumentLockedException.class, error -> {
                    assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(((CodedException) error).code()).isEqualTo("DOCUMENT_LOCKED");
                    assertThat(((CodedException) error).extraBody())
                            .containsExactly(Map.entry("holderCompanyUserId", otherHolderId));
                });
        verify(events, never()).checkedOut(any(), any(), any());
        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
        assertThat(meterRegistry.get(DocumentLockServiceImpl.CHECKOUT_CONFLICT_METRIC).counter().count())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("expired lock: takeover rotates the token and publishes a new checked-out event")
    void whenCheckoutExpired_thenTakeoverRotatesToken() {
        UUID oldToken = UUID.randomUUID();
        stubDocument();
        doReturn(0).when(lockRepository).insertIfAbsent(any(DocumentLockEntity.class));
        doReturn(Optional.of(lock(otherHolderId, oldToken, Instant.now().minusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);
        doReturn(true).when(lockRepository).takeOver(eq(documentId), eq(oldToken), eq(companyUserId),
                any(), eq(baseVersionId), any(), any(Instant.class), any(Instant.class), any(Instant.class));

        DocumentLock lock = service.checkOut(documentId, "taking over");

        ArgumentCaptor<UUID> newToken = ArgumentCaptor.forClass(UUID.class);
        verify(lockRepository).takeOver(eq(documentId), eq(oldToken), eq(companyUserId),
                newToken.capture(), eq(baseVersionId), any(), any(Instant.class), any(Instant.class),
                any(Instant.class));
        assertThat(newToken.getValue()).isNotEqualTo(oldToken).isEqualTo(lock.lockToken());
        verify(events).checkedOut(eq(companyId), any(DocumentLock.class), any(Instant.class));
    }

    @Test
    @DisplayName("BE-05: check-in creates one version, CAS-deletes the lock and publishes DocumentCheckedIn")
    void whenCheckinWithValidTokenAndComment_thenVersionAndLockAreAtomic() {
        UUID token = UUID.randomUUID();
        String comment = "  replaced clause seven  ";
        stubDocument();
        stubVersionWriter();
        doReturn(Optional.of(lock(companyUserId, token, Instant.now().plusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);
        DocumentVersion created = DocumentFake.fakeVersion(documentId, 2, DocumentFake.hash(2));
        created.setVersionKind(VersionKind.MAJOR);
        doReturn(created).when(versionService).createVersionForCheckIn(eq(documentId), any(InputStream.class),
                eq("v2.pdf"), eq("application/pdf"), eq("{\"k\":\"v\"}"), eq(VersionKind.MAJOR));
        doReturn(true).when(lockRepository).deleteByDocumentAndToken(documentId, token);

        DocumentVersion result = service.checkIn(documentId, token, comment,
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v2.pdf", "application/pdf",
                "{\"k\":\"v\"}", VersionKind.MAJOR);

        assertThat(result).isSameAs(created);
        verify(versionService).createVersionForCheckIn(eq(documentId), any(InputStream.class),
                eq("v2.pdf"), eq("application/pdf"), eq("{\"k\":\"v\"}"), eq(VersionKind.MAJOR));
        verify(lockRepository).deleteByDocumentAndToken(documentId, token);
        verify(events).checkedIn(eq(companyId), eq(documentId), eq(companyUserId), eq(token),
                eq(baseVersionId), eq(2), eq(VersionKind.MAJOR), eq(comment), any(Instant.class));
        // COV-006 scenario 1: check-in records exactly one DOCUMENT_CHECKED_IN row.
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder, org.mockito.Mockito.times(1)).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.DOCUMENT_CHECKED_IN);
        assertThat(audit.getValue().resourceId()).isEqualTo(documentId);
        assertThat(meterRegistry.get(DocumentLockServiceImpl.CHECKIN_SUCCESS_METRIC).counter().count())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("BE-05: comment shorter than 10 chars after trim is 422 and nothing is written")
    void whenCheckinCommentTooShort_thenRejected() {
        UUID token = UUID.randomUUID();
        assertThatThrownBy(() -> service.checkIn(documentId, token, "   short   ", null,
                null, null, null, null))
                .isInstanceOfSatisfying(CheckinCommentRequiredException.class, error -> {
                    assertThat(error.code()).isEqualTo("DOCUMENT_CHECKIN_COMMENT_REQUIRED");
                    assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                });
        assertThatThrownBy(() -> service.checkIn(documentId, token, null, null,
                null, null, null, null)).isInstanceOf(CheckinCommentRequiredException.class);
        verify(versionService, never()).createVersionForCheckIn(any(), any(), any(), any(), any(), any());
        verify(lockRepository, never()).deleteByDocumentAndToken(any(), any());
        verify(events, never()).checkedIn(any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                any(), any(), any());
    }

    @Test
    @DisplayName("check-in comment at exactly 1000 characters is accepted")
    void whenCheckinCommentAtLimit_thenAccepted() {
        UUID token = UUID.randomUUID();
        String comment = "x".repeat(1000);
        stubDocument();
        stubVersionWriter();
        doReturn(Optional.of(lock(companyUserId, token, Instant.now().plusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);
        doReturn(true).when(lockRepository).deleteByDocumentAndToken(documentId, token);
        doReturn(DocumentFake.fakeVersion(documentId, 2, DocumentFake.hash(2)))
                .when(versionService).createVersionForCheckIn(eq(documentId), any(InputStream.class),
                        any(), any(), any(), any());

        service.checkIn(documentId, token, comment, new ByteArrayInputStream(DocumentFake.pdfBytes()),
                "v2.pdf", "application/pdf", "{}", null);

        verify(lockRepository).deleteByDocumentAndToken(documentId, token);
        verify(events).checkedIn(eq(companyId), eq(documentId), eq(companyUserId), eq(token),
                eq(baseVersionId), eq(2), eq(VersionKind.MINOR), eq(comment), any(Instant.class));
    }

    @Test
    @DisplayName("check-in comment longer than 1000 characters is 422 and nothing is written")
    void whenCheckinCommentTooLong_thenRejected() {
        UUID token = UUID.randomUUID();

        assertThatThrownBy(() -> service.checkIn(documentId, token, "x".repeat(1001), null,
                null, null, null, null))
                .isInstanceOfSatisfying(CheckinCommentRequiredException.class, error -> {
                    assertThat(error.code()).isEqualTo("DOCUMENT_CHECKIN_COMMENT_REQUIRED");
                    assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                });
        verify(versionService, never()).createVersionForCheckIn(any(), any(), any(), any(), any(), any());
        verify(lockRepository, never()).deleteByDocumentAndToken(any(), any());
        verify(events, never()).checkedIn(any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                any(), any(), any());
    }

    @Test
    @DisplayName("BE-05: stale token cannot remove a newer lock")
    void whenCheckinWithStaleToken_thenConflictWithoutWrites() {
        UUID currentToken = UUID.randomUUID();
        UUID staleToken = UUID.randomUUID();
        stubDocument();
        doReturn(Optional.of(lock(companyUserId, currentToken, Instant.now().plusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);

        assertThatThrownBy(() -> service.checkIn(documentId, staleToken, "completed clause seven", null,
                null, null, null, null))
                .isInstanceOfSatisfying(DocumentLockConflictException.class, error -> {
                    assertThat(((CodedException) error).code()).isEqualTo("DOCUMENT_LOCK_CONFLICT");
                    assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
                });
        verify(versionService, never()).createVersionForCheckIn(any(), any(), any(), any(), any(), any());
        verify(lockRepository, never()).deleteByDocumentAndToken(any(), any());
        verify(events, never()).checkedIn(any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                any(), any(), any());
    }

    @Test
    @DisplayName("BE-05: expired lock is rotated in the check-in transaction before the version is created")
    void whenCheckinExpiredLock_thenTokenRotatesAndCheckinProceeds() {
        UUID oldToken = UUID.randomUUID();
        stubDocument();
        stubVersionWriter();
        doReturn(Optional.of(lock(otherHolderId, oldToken, Instant.now().minusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);
        doReturn(true).when(lockRepository).takeOver(eq(documentId), eq(oldToken), eq(companyUserId),
                any(), eq(baseVersionId), any(), any(Instant.class), any(Instant.class), any(Instant.class));
        doReturn(true).when(lockRepository).deleteByDocumentAndToken(eq(documentId), any(UUID.class));
        doReturn(DocumentFake.fakeVersion(documentId, 2, DocumentFake.hash(2)))
                .when(versionService).createVersionForCheckIn(eq(documentId), any(InputStream.class),
                        any(), any(), any(), any());

        service.checkIn(documentId, oldToken, "completed clause seven",
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v2.pdf", "application/pdf", "{}", null);

        ArgumentCaptor<UUID> rotated = ArgumentCaptor.forClass(UUID.class);
        verify(lockRepository).takeOver(eq(documentId), eq(oldToken), eq(companyUserId),
                rotated.capture(), eq(baseVersionId), any(), any(Instant.class), any(Instant.class),
                any(Instant.class));
        assertThat(rotated.getValue()).isNotEqualTo(oldToken);
        verify(lockRepository).deleteByDocumentAndToken(documentId, rotated.getValue());
        verify(events).checkedOut(eq(companyId), any(DocumentLock.class), any(Instant.class));
        verify(events).checkedIn(eq(companyId), eq(documentId), eq(companyUserId), eq(rotated.getValue()),
                eq(baseVersionId), eq(2), eq(VersionKind.MINOR), eq("completed clause seven"),
                any(Instant.class));
    }

    @Test
    @DisplayName("BE-05: failure after version creation leaves no delete, no event and no success metric")
    void whenCheckinVersionCreationFails_thenNoWriteOrEvent() {
        UUID token = UUID.randomUUID();
        stubDocument();
        stubVersionWriter();
        doReturn(Optional.of(lock(companyUserId, token, Instant.now().plusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);
        doThrow(new IllegalStateException("storage failed")).when(versionService)
                .createVersionForCheckIn(eq(documentId), any(InputStream.class), any(), any(), any(), any());

        assertThatThrownBy(() -> service.checkIn(documentId, token, "completed clause seven",
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v2.pdf", "application/pdf", "{}", null))
                .isInstanceOf(IllegalStateException.class);
        verify(lockRepository, never()).deleteByDocumentAndToken(any(), any());
        verify(events, never()).checkedOut(any(), any(), any());
        verify(events, never()).checkedIn(any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                any(), any(), any());
        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
        assertThat(meterRegistry.get(DocumentLockServiceImpl.CHECKIN_SUCCESS_METRIC).counter().count())
                .isZero();
    }

    @Test
    @DisplayName("check-in without a DocumentVersionCheckInWriter fails clearly without NPE or writes")
    void whenCheckinWriterAbsent_thenIllegalState() {
        UUID token = UUID.randomUUID();
        stubDocument();
        doReturn(Optional.of(lock(companyUserId, token, Instant.now().plusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);

        assertThatThrownBy(() -> service.checkIn(documentId, token, "completed clause seven", null,
                null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DocumentVersionCheckInWriter");
        verify(lockRepository, never()).deleteByDocumentAndToken(any(), any());
        verify(events, never()).checkedIn(any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                any(), any(), any());
    }

    @Test
    @DisplayName("holder discard removes the row and emits DocumentLockDiscarded")
    void whenDiscardByHolder_thenDeleteAndPublish() {
        UUID token = UUID.randomUUID();
        stubDocument();
        doReturn(Optional.of(lock(companyUserId, token, Instant.now().plusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);
        doReturn(true).when(lockRepository).deleteByDocumentAndToken(documentId, token);

        service.discard(documentId);

        verify(lockRepository).deleteByDocumentAndToken(documentId, token);
        verify(events).discarded(eq(companyId), eq(documentId), eq(companyUserId), eq(token), any(Instant.class));
        ArgumentCaptor<AuditEventDraft> auditDiscard = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(auditDiscard.capture());
        assertThat(auditDiscard.getValue().action()).isEqualTo(AuditAction.DOCUMENT_LOCK_RELEASED);
    }

    @Test
    @DisplayName("non-holder cannot discard somebody else's lock")
    void whenDiscardByNonHolder_thenForbidden() {
        UUID token = UUID.randomUUID();
        stubDocument();
        doReturn(Optional.of(lock(otherHolderId, token, Instant.now().plusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);

        assertThatThrownBy(() -> service.discard(documentId))
                .isInstanceOf(LockHolderRequiredException.class);
        verify(lockRepository, never()).deleteByDocumentAndToken(any(), any());
        verify(events, never()).discarded(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("force-unlock without MANAGE is 403 and changes nothing")
    void whenForceUnlockWithoutManage_thenForbidden() {
        stubDocument();
        doThrow(new NodeAccessDeniedException()).when(aclGate)
                .require(any(), eq(ResourceType.DOCUMENT), eq(documentId), any(), eq(PermissionLevel.MANAGE));

        assertThatThrownBy(() -> service.forceUnlock(documentId, "stale editor"))
                .isInstanceOfSatisfying(LockManageRequiredException.class, error -> {
                    assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(((CodedException) error).code()).isEqualTo("LOCK_MANAGE_REQUIRED");
                });
        verify(lockRepository, never()).deleteByDocumentAndToken(any(), any());
        verify(events, never()).forceReleased(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("force-unlock with MANAGE removes the row and emits the auditable event")
    void whenForceUnlockWithManage_thenDeleteAndPublish() {
        UUID token = UUID.randomUUID();
        stubDocument();
        doReturn(Optional.of(lock(otherHolderId, token, Instant.now().plusSeconds(60))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);
        doReturn(true).when(lockRepository).deleteByDocumentAndToken(documentId, token);

        service.forceUnlock(documentId, "stale editor");

        verify(aclGate).require(eq(subject), eq(ResourceType.DOCUMENT), eq(documentId), any(),
                eq(PermissionLevel.MANAGE));
        verify(events).forceReleased(eq(companyId), eq(documentId), eq(companyUserId), eq(otherHolderId),
                eq(token), eq("stale editor"), any(Instant.class));
        ArgumentCaptor<AuditEventDraft> auditForce = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(auditForce.capture());
        assertThat(auditForce.getValue().action()).isEqualTo(AuditAction.DOCUMENT_FORCE_UNLOCKED);
        assertThat(meterRegistry.get(DocumentLockServiceImpl.FORCE_UNLOCK_SUCCESS_METRIC).counter().count())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("RNF-C09-05: all four lock metrics are registered with their stable names")
    void metricsAreNamed() {
        assertThat(meterRegistry.get(DocumentLockServiceImpl.CHECKOUT_SUCCESS_METRIC).counter()).isNotNull();
        assertThat(meterRegistry.get(DocumentLockServiceImpl.CHECKOUT_CONFLICT_METRIC).counter()).isNotNull();
        assertThat(meterRegistry.get(DocumentLockServiceImpl.CHECKIN_SUCCESS_METRIC).counter()).isNotNull();
        assertThat(meterRegistry.get(DocumentLockServiceImpl.FORCE_UNLOCK_SUCCESS_METRIC).counter()).isNotNull();
    }

    @Test
    @DisplayName("find exposes the nine fields, derived expiry and empty when there is no lock")
    void whenFind_thenNineFieldsOrEmpty() {
        stubDocument();
        Instant acquiredAt = Instant.now().minusSeconds(60);
        doReturn(Optional.of(newLock(companyUserId, UUID.randomUUID(), acquiredAt, acquiredAt.plusSeconds(30))))
                .when(lockRepository).findByDocumentAndCompany(documentId, companyId);

        DocumentLock lock = service.find(documentId).orElseThrow();

        assertThat(lock.documentId()).isEqualTo(documentId);
        assertThat(lock.companyId()).isEqualTo(companyId);
        assertThat(lock.holderCompanyUserId()).isEqualTo(companyUserId);
        assertThat(lock.baseVersionId()).isEqualTo(baseVersionId);
        assertThat(lock.acquiredAt()).isEqualTo(acquiredAt);
        assertThat(lock.isExpired()).isTrue();

        doReturn(Optional.empty()).when(lockRepository).findByDocumentAndCompany(documentId, companyId);
        assertThat(service.find(documentId)).isEmpty();
    }

    private void stubDocument() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doc.setId(documentId);
        doc.setCurrentVersionId(baseVersionId);
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(documentId, companyId);
    }

    private void stubVersionWriter() {
        doReturn(versionService).when(versionWriterProvider).getIfAvailable();
    }

    private DocumentLockEntity lock(UUID holder, UUID token, Instant expiresAt) {
        return newLock(holder, token, expiresAt.minusSeconds(60), expiresAt);
    }

    private DocumentLockEntity newLock(UUID holder, UUID token, Instant acquiredAt, Instant expiresAt) {
        DocumentLockEntity entity = new DocumentLockEntity();
        entity.setDocumentId(documentId);
        entity.setCompanyId(companyId);
        entity.setHolderCompanyUserId(holder);
        entity.setLockToken(token);
        entity.setBaseVersionId(baseVersionId);
        entity.setComment("editing contract");
        entity.setAcquiredAt(acquiredAt);
        entity.setExpiresAt(expiresAt);
        return entity;
    }
}
