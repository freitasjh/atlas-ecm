package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.DocumentDownloadAuditService;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.events.ContentDownloaded;
import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import br.com.fusionlf.ecm.document.api.exception.ArchivedImmutableException;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.StorageInconsistentException;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.document.api.port.MalwareScanner;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.document.fake.DocumentFake;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentVersionEntity;
import br.com.fusionlf.ecm.document.impl.repository.ContentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentVersionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class DocumentVersionServiceImplTest {

    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private DocumentVersionRepository versionRepository;
    @Mock
    private ContentRepository contentRepository;
    @Mock
    private ContentStorage storage;
    @Mock
    private DocumentTypeValidator typeValidator;
    @Mock
    private MalwareScanner malwareScanner;
    @Mock
    private DocumentEventPublisher publisher;
    @Mock
    private UploadRateLimiter rateLimiter;
    @Mock
    private AclGate permissionService;
    @Mock
    private AclContextAssembler acl;
    @Mock
    private DocumentLockGuard lockGuard;
    @Mock
    private AuditRecorder auditRecorder;
    @Mock
    private DocumentDownloadAuditService downloadAudit;

    private DocumentVersionServiceImpl service;

    private final UUID companyId = DocumentFake.companyId();
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, userId, List.of("TENANT_ADMIN"));
        service = new DocumentVersionServiceImpl(documentRepository, versionRepository, contentRepository,
                storage, typeValidator, malwareScanner, publisher, rateLimiter, permissionService, acl,
lockGuard, auditRecorder, downloadAudit, true);
        org.mockito.Mockito.lenient().doReturn(new EffectivePermission(PermissionLevel.MANAGE, false, null))
                .when(permissionService).load(any(), any(), any(), any());
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("createVersion happy -> next number, deduped=false first time")
    void whenCreateVersion_thenReturnNextNumber() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        String hash = DocumentFake.hash(2);
        DocumentVersionEntity saved = DocumentFake.fakeVersionEntity(doc.getId(), 2, hash);
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doNothing().when(typeValidator).validate(any(), any(), any());
        doReturn(new ContentStorage.StoredContent(companyId + "/ab/" + hash, hash, 137L, "application/pdf"))
                .when(storage).store(any(), any(), any(), any());
        doReturn(false).when(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(), anyString());
        doReturn(1).when(versionRepository).maxVersionNumber(any());
        doReturn(saved).when(versionRepository).save(any(DocumentVersionEntity.class));
        doReturn(doc).when(documentRepository).update(any(DocumentEntity.class));

        DocumentVersion result = service.createVersion(doc.getId(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v2.pdf", "application/pdf", "{}");

        assertThat(result.getVersionNumber()).isEqualTo(2);
        assertThat(result.isDeduped()).isFalse();
        verify(permissionService).require(any(), any(), any(), any(), any());
        verify(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(), anyString());
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.VERSION_CREATED);
        assertThat(audit.getValue().outcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(audit.getValue().resourceId()).isEqualTo(doc.getId());
    }

    @Test
    @DisplayName("foreign company document version -> 404 uniform even for PLATFORM_ADMIN")
    void whenForeignCompany_then404() {
        UUID foreignCompanyId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        CompanyContext.set(foreignCompanyId, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        doReturn(Optional.empty()).when(documentRepository).findActiveByIdAndCompany(docId, foreignCompanyId);

        assertThatThrownBy(() -> service.findVersion(docId, 1))
                .isInstanceOf(DocumentNotFoundException.class);
    }

    @Test
    @DisplayName("createVersion same bytes -> deduped=true, same hash")
    void whenCreateVersionSameBytes_thenDeduped() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        String hash = DocumentFake.hash(3);
        DocumentVersionEntity saved = DocumentFake.fakeVersionEntity(doc.getId(), 3, hash);
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doNothing().when(typeValidator).validate(any(), any(), any());
        doReturn(new ContentStorage.StoredContent(companyId + "/ab/" + hash, hash, 137L, "application/pdf"))
                .when(storage).store(any(), any(), any(), any());
        doReturn(true).when(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(), anyString());
        doReturn(2).when(versionRepository).maxVersionNumber(any());
        doReturn(saved).when(versionRepository).save(any(DocumentVersionEntity.class));
        doReturn(doc).when(documentRepository).update(any(DocumentEntity.class));

        DocumentVersion result = service.createVersion(doc.getId(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v3.pdf", "application/pdf", "{}");

        assertThat(result.isDeduped()).isTrue();
        assertThat(result.getContentHash()).isEqualTo(hash);
    }

    @Test
    @DisplayName("createVersion on ARCHIVED -> 422 ARCHIVED_IMMUTABLE")
    void whenCreateVersionArchived_thenThrowArchivedImmutable() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doc.setStatus(DocumentStatus.ARCHIVED);
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.createVersion(doc.getId(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v.pdf", "application/pdf", "{}"))
                .isInstanceOf(ArchivedImmutableException.class);
    }

    @Test
    @DisplayName("createVersion race on UNIQUE -> retry once with next number")
    void whenCreateVersionRace_thenRetryOnce() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        String hash = DocumentFake.hash(4);
        DocumentVersionEntity saved = DocumentFake.fakeVersionEntity(doc.getId(), 3, hash);
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doNothing().when(typeValidator).validate(any(), any(), any());
        doReturn(new ContentStorage.StoredContent(companyId + "/ab/" + hash, hash, 137L, "application/pdf"))
                .when(storage).store(any(), any(), any(), any());
        doReturn(false).when(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(), anyString());
        doReturn(1).doReturn(2).when(versionRepository).maxVersionNumber(any());
        doThrow(new DataIntegrityViolationException("duplicate"))
                .doReturn(saved)
                .when(versionRepository).save(any(DocumentVersionEntity.class));
        doReturn(doc).when(documentRepository).update(any(DocumentEntity.class));

        DocumentVersion result = service.createVersion(doc.getId(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v.pdf", "application/pdf", "{}");

        assertThat(result.getVersionNumber()).isEqualTo(3);
    }

    @Test
    @DisplayName("restore v1 at N=2 -> v3 with v1 hash")
    void whenRestoreV1_thenCreateNPlusOneWithSameHash() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        String hash = DocumentFake.hash(5);
        DocumentVersionEntity source = DocumentFake.fakeVersionEntity(doc.getId(), 1, hash);
        DocumentVersionEntity created = DocumentFake.fakeVersionEntity(doc.getId(), 3, hash);
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doReturn(Optional.of(source)).when(versionRepository).findByDocumentAndNumber(doc.getId(), 1);
        doReturn(true).when(storage).exists(any(), any());
        doReturn(2).when(versionRepository).maxVersionNumber(any());
        doReturn(created).when(versionRepository).save(any(DocumentVersionEntity.class));
        doReturn(doc).when(documentRepository).update(any(DocumentEntity.class));

        DocumentVersion result = service.restore(doc.getId(), 1);

        assertThat(result.getVersionNumber()).isEqualTo(3);
        assertThat(result.getContentHash()).isEqualTo(hash);
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.VERSION_RESTORED);
        assertThat(audit.getValue().details()).contains("3");
    }

    @Test
    @DisplayName("restore with missing bytes -> 500 STORAGE_INCONSISTENT")
    void whenRestoreMissingBytes_thenThrowStorageInconsistent() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        DocumentVersionEntity source = DocumentFake.fakeVersionEntity(doc.getId(), 1, DocumentFake.hash(6));
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doReturn(Optional.of(source)).when(versionRepository).findByDocumentAndNumber(doc.getId(), 1);
        doReturn(false).when(storage).exists(any(), any());

        assertThatThrownBy(() -> service.restore(doc.getId(), 1))
                .isInstanceOf(StorageInconsistentException.class);
    }

    @Test
    @DisplayName("findVersion out of range -> 404")
    void whenFindVersionOutOfRange_thenThrowNotFound() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doReturn(Optional.empty()).when(versionRepository).findByDocumentAndNumber(doc.getId(), 99);

        assertThatThrownBy(() -> service.findVersion(doc.getId(), 99))
                .isInstanceOf(DocumentNotFoundException.class);
    }

    @Test
    @DisplayName("openContent current -> storage stream")
    void whenOpenContentCurrent_thenReturnStream() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        DocumentVersionEntity current = DocumentFake.fakeVersionEntity(doc.getId(), 2, DocumentFake.hash(7));
        doc.setCurrentVersionId(current.getId());
        InputStream stream = new ByteArrayInputStream(DocumentFake.pdfBytes());
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(versionRepository).findById(current.getId());
        doReturn(stream).when(storage).load(any(), any());

        InputStream result = service.openContent(doc.getId(), null);

        assertThat(result).isSameAs(stream);
    }

    @Test
    @DisplayName("A2 openContent -> publishes ContentDownloaded event")
    void whenOpenContent_thenPublishContentDownloaded() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        DocumentVersionEntity current = DocumentFake.fakeVersionEntity(doc.getId(), 2, DocumentFake.hash(9));
        doc.setCurrentVersionId(current.getId());
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(versionRepository).findById(current.getId());
        doReturn(new ByteArrayInputStream(DocumentFake.pdfBytes())).when(storage).load(any(), any());

        service.openContent(doc.getId(), null);

        org.mockito.ArgumentCaptor<ContentDownloaded> captor =
                org.mockito.ArgumentCaptor.forClass(ContentDownloaded.class);
        verify(publisher).publish(captor.capture());
        assertThat(captor.getValue().documentId()).isEqualTo(doc.getId());
        assertThat(captor.getValue().version()).isEqualTo(2);
        assertThat(captor.getValue().hash()).isEqualTo(DocumentFake.hash(9));
    }

    @Test
    @DisplayName("listVersions -> desc page")
    void whenListVersions_thenReturnPage() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doReturn(new PageImpl<>(List.of(DocumentFake.fakeVersionEntity(doc.getId(), 1, DocumentFake.hash(8)))))
                .when(versionRepository).findByDocument(any(), any());

        assertThat(service.listVersions(doc.getId(),
                org.springframework.data.domain.PageRequest.of(0, 20)).getTotalElements()).isEqualTo(1);
    }

    @Test
    @DisplayName("BUG-005 metadata-only -> 201 clone reusing storageKey")
    void whenCreateMetadataOnly_thenReturnClonedVersion() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        DocumentVersionEntity source = DocumentFake.fakeVersionEntity(doc.getId(), 1, DocumentFake.hash(5));
        doc.setCurrentVersionId(source.getId());
        DocumentVersionEntity saved = DocumentFake.fakeVersionEntity(doc.getId(), 2, source.getContentHash());
        saved.setMetadataJson("{\"k\":\"v2\"}");
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doReturn(Optional.of(source)).when(versionRepository).findById(source.getId());
        doReturn(true).when(storage).exists(any(), any());
        doReturn(saved).when(versionRepository).save(any(DocumentVersionEntity.class));
        doReturn(doc).when(documentRepository).update(any(DocumentEntity.class));

        DocumentVersion result = service.createMetadataOnlyVersion(doc.getId(), "{\"k\":\"v2\"}");

        assertThat(result.getVersionNumber()).isEqualTo(2);
        assertThat(result.getContentHash()).isEqualTo(source.getContentHash());
        assertThat(result.getMetadataJson()).isEqualTo("{\"k\":\"v2\"}");
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.VERSION_CREATED);
    }

    @Test
    @DisplayName("BUG-006 openContent storage missing -> 404 not 500")
    void whenOpenContentStorageMissing_thenThrowNotFound() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        DocumentVersionEntity current = DocumentFake.fakeVersionEntity(doc.getId(), 2, DocumentFake.hash(7));
        doc.setCurrentVersionId(current.getId());
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(versionRepository).findById(current.getId());
        doThrow(new StorageInconsistentException("STORAGE_INCONSISTENT")).when(storage).load(any(), any());

        assertThatThrownBy(() -> service.openContent(doc.getId(), null))
                .isInstanceOf(DocumentNotFoundException.class)
                .hasMessageContaining("CONTENT_MISSING");
    }

    @Test
    @DisplayName("when ACL enforcement disabled -> version list fails closed")
    void whenAclEnforcementDisabled_thenListVersionsFailsClosed() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(doc.getId(), companyId);
        DocumentVersionServiceImpl disabled = new DocumentVersionServiceImpl(documentRepository,
                versionRepository, contentRepository, storage, typeValidator, malwareScanner, publisher,
rateLimiter, permissionService, acl, lockGuard, auditRecorder, downloadAudit, false);

        assertThatThrownBy(() -> disabled.listVersions(doc.getId(),
                org.springframework.data.domain.PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("BUG-007 openContent deleted doc -> 404")
    void whenOpenContentDeletedDoc_thenThrowNotFound() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doReturn(Optional.empty()).when(documentRepository).findActiveByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.openContent(doc.getId(), null))
                .isInstanceOf(DocumentNotFoundException.class);
    }
}
