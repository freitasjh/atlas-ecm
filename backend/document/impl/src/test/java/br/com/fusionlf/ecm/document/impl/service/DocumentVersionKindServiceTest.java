package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.DocumentDownloadAuditService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import br.com.fusionlf.ecm.document.api.events.VersionCreated;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.document.api.port.MalwareScanner;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;
import org.springframework.dao.DataIntegrityViolationException;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * C-06 / BE-03 and BE-04: the application half of the version-kind contract. The database half lives in
 * {@code VersionKindIT}; here every save is captured so a lost {@code MAJOR} on either creation
 * path (including the UNIQUE race retry) cannot hide behind a successful HTTP status.
 */
@ExtendWith(MockitoExtension.class)
class DocumentVersionKindServiceTest {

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
    private final UUID companyUserId = UUID.randomUUID();
    private final String hash = DocumentFake.hash(42);
    private final String restoreMetadata = "{\"k\":\"v\",\"deep\":true}";

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, userId, companyUserId, List.of("TENANT_ADMIN"));
        service = new DocumentVersionServiceImpl(documentRepository, versionRepository, contentRepository,
                storage, typeValidator, malwareScanner, publisher, rateLimiter, permissionService, acl,
lockGuard, auditRecorder, downloadAudit, true);
        lenient().doReturn(new NodeSubject(companyId, companyUserId, List.of()))
                .when(acl).currentSubject();
        lenient().doReturn(List.of()).when(acl).documentChain(any(UUID.class), eq(companyId));
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("legacy createVersion delegates with MINOR")
    void whenLegacyUpload_thenPersistsMinor() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubDocument(doc);
        stubUpload(1);

        DocumentVersion result = service.createVersion(doc.getId(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v2.pdf", "application/pdf", "{}");

        assertThat(savedEntity().getVersionNumber()).isEqualTo(2);
        assertThat(savedEntity().getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MINOR);
    }

    @Test
    @DisplayName("explicit null createVersion is normalized to MINOR")
    void whenNullKindUpload_thenPersistsMinor() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubDocument(doc);
        stubUpload(1);

        DocumentVersion result = service.createVersion(doc.getId(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v2.pdf", "application/pdf", "{}", null);

        assertThat(savedEntity().getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MINOR);
    }

    @Test
    @DisplayName("createVersion(MAJOR) keeps the dense number, publishes the unchanged event and label input")
    void whenMajorUpload_thenPersistsMajorAndPublishesUnchangedEvent() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubDocument(doc);
        stubUpload(1);
        Instant before = Instant.now();

        DocumentVersion result = service.createVersion(doc.getId(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v2.pdf", "application/pdf", "{}",
                VersionKind.MAJOR);

        Instant after = Instant.now();
        assertThat(savedEntity().getVersionNumber()).isEqualTo(2);
        assertThat(savedEntity().getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MAJOR);

        ArgumentCaptor<VersionCreated> eventCaptor = ArgumentCaptor.forClass(VersionCreated.class);
        verify(publisher).publish(eventCaptor.capture());
        VersionCreated event = eventCaptor.getValue();
        assertThat(VersionCreated.class.getRecordComponents()).hasSize(7);
        assertThat(event.documentId()).isEqualTo(doc.getId());
        assertThat(event.version()).isEqualTo(2);
        assertThat(event.hash()).isEqualTo(hash);
        assertThat(event.mime()).isEqualTo("application/pdf");
        assertThat(event.size()).isEqualTo(137L);
        assertThat(event.by()).isEqualTo(userId);
        assertThat(event.at()).isBetween(before, after);
        assertThat(event.idempotencyKey()).isEqualTo("doc:" + doc.getId() + ":v2");
    }

    @Test
    @DisplayName("upload UNIQUE race retries with the same MAJOR kind and max + 1")
    void whenMajorUploadRace_thenRetryKeepsMajor() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubDocument(doc);
        stubUploadStorage();
        doReturn(1).doReturn(2).when(versionRepository).maxVersionNumber(any());
        AtomicReference<VersionKind> firstKind = new AtomicReference<>();
        AtomicInteger firstNumber = new AtomicInteger();
        doAnswer(raceSnapshot(firstKind, firstNumber))
                .doAnswer(saveAndAssignId())
                .when(versionRepository).save(any(DocumentVersionEntity.class));

        DocumentVersion result = service.createVersion(doc.getId(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v2.pdf", "application/pdf", "{}",
                VersionKind.MAJOR);

        ArgumentCaptor<DocumentVersionEntity> captor = ArgumentCaptor.forClass(DocumentVersionEntity.class);
        verify(versionRepository, atLeastOnce()).save(captor.capture());
        assertThat(captor.getAllValues()).hasSize(2);
        assertThat(firstKind.get()).isEqualTo(VersionKind.MAJOR);
        assertThat(firstNumber.get()).isEqualTo(2);
        assertThat(captor.getAllValues().get(1).getVersionNumber()).isEqualTo(3);
        assertThat(captor.getAllValues().get(1).getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(result.getVersionNumber()).isEqualTo(3);
        verify(versionRepository, org.mockito.Mockito.times(2)).maxVersionNumber(any());
    }

    @Test
    @DisplayName("legacy metadata-only creation delegates with MINOR")
    void whenLegacyMetadataOnly_thenPersistsMinor() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubMetadataOnly(doc, 2);

        DocumentVersion result = service.createMetadataOnlyVersion(doc.getId(), "{\"k\":\"v\"}");

        assertThat(savedEntity().getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(savedEntity().getVersionNumber()).isEqualTo(3);
    }

    @Test
    @DisplayName("explicit null metadata-only creation is normalized to MINOR")
    void whenNullKindMetadataOnly_thenPersistsMinor() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubMetadataOnly(doc, 2);

        DocumentVersion result = service.createMetadataOnlyVersion(doc.getId(), "{}", null);

        assertThat(savedEntity().getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MINOR);
    }

    @Test
    @DisplayName("createMetadataOnlyVersion(MAJOR) persists MAJOR on a new dense number")
    void whenMajorMetadataOnly_thenPersistsMajor() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubMetadataOnly(doc, 3);

        DocumentVersion result = service.createMetadataOnlyVersion(doc.getId(), "{}", VersionKind.MAJOR);

        assertThat(savedEntity().getVersionNumber()).isEqualTo(4);
        assertThat(savedEntity().getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MAJOR);
        verify(contentRepository).incrementRefCount(eq(companyId), eq(hash));
    }

    @Test
    @DisplayName("metadata-only UNIQUE race retries with the same MAJOR kind and max + 1")
    void whenMajorMetadataOnlyRace_thenRetryKeepsMajor() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubDocument(doc);
        stubMetadataOnlyStorage(doc, 3);
        doReturn(3).doReturn(4).when(versionRepository).maxVersionNumber(any());
        AtomicReference<VersionKind> firstKind = new AtomicReference<>();
        AtomicInteger firstNumber = new AtomicInteger();
        doAnswer(raceSnapshot(firstKind, firstNumber))
                .doAnswer(saveAndAssignId())
                .when(versionRepository).save(any(DocumentVersionEntity.class));

        DocumentVersion result = service.createMetadataOnlyVersion(doc.getId(), "{}", VersionKind.MAJOR);

        ArgumentCaptor<DocumentVersionEntity> captor = ArgumentCaptor.forClass(DocumentVersionEntity.class);
        verify(versionRepository, atLeastOnce()).save(captor.capture());
        assertThat(captor.getAllValues()).hasSize(2);
        assertThat(firstKind.get()).isEqualTo(VersionKind.MAJOR);
        assertThat(firstNumber.get()).isEqualTo(4);
        assertThat(captor.getAllValues().get(1).getVersionNumber()).isEqualTo(5);
        assertThat(captor.getAllValues().get(1).getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(result.getVersionNumber()).isEqualTo(5);
        verify(versionRepository, org.mockito.Mockito.times(2)).maxVersionNumber(any());
    }

    @Test
    @DisplayName("guard order: tenant, document, ACL, validator, then storage and save")
    void whenCreatingVersion_thenGuardsRunBeforeValidatorAndStorage() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubDocument(doc);
        stubUpload(1);

        service.createVersion(doc.getId(), new ByteArrayInputStream(DocumentFake.pdfBytes()),
                "v2.pdf", "application/pdf", "{}", VersionKind.MAJOR);

        InOrder order = inOrder(documentRepository, permissionService, typeValidator, storage, versionRepository);
        order.verify(documentRepository).findActiveByIdAndCompany(doc.getId(), companyId);
        order.verify(permissionService).require(any(), eq(ResourceType.DOCUMENT), eq(doc.getId()), any(),
                eq(PermissionLevel.WRITE));
        order.verify(typeValidator).validate(any(), any(), eq(companyId));
        order.verify(storage).store(any(), eq(companyId), anyString(), anyString());
        order.verify(versionRepository).save(any(DocumentVersionEntity.class));
    }

    @Test
    @DisplayName("missing tenant fails before any repository, ACL or storage interaction")
    void whenTenantMissing_thenNoDownstreamInteraction() {
        CompanyContext.clear();

        assertThatThrownBy(() -> service.createVersion(UUID.randomUUID(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "v.pdf", "application/pdf", "{}",
                VersionKind.MAJOR))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("companyId");
        verifyNoInteractions(documentRepository, versionRepository, contentRepository, storage,
                typeValidator, malwareScanner, rateLimiter, publisher, permissionService, acl);
    }

    @Test
    @DisplayName("foreign document fails before ACL, validator or storage")
    void whenDocumentMissing_thenAclAndValidatorAreNotInvoked() {
        UUID documentId = UUID.randomUUID();
        doReturn(Optional.empty()).when(documentRepository).findActiveByIdAndCompany(documentId, companyId);

        assertThatThrownBy(() -> service.createMetadataOnlyVersion(documentId, "{}", VersionKind.MAJOR))
                .isInstanceOf(DocumentNotFoundException.class);
        verifyNoInteractions(permissionService, typeValidator, rateLimiter, storage, contentRepository,
                versionRepository, publisher);
    }

    @Test
    @DisplayName("legacy restore delegates with MINOR and never rewrites the source")
    void whenLegacyRestore_thenPersistsMinorAndKeepsSource() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        DocumentVersionEntity source = stubRestore(doc, 1, 4);

        DocumentVersion result = service.restore(doc.getId(), 1);

        DocumentVersionEntity saved = savedEntity();
        assertThat(saved).isNotSameAs(source);
        assertThat(saved.getVersionNumber()).isEqualTo(5);
        assertThat(saved.getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(result.getVersionNumber()).isEqualTo(5);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertRestoreCopiedSourcePayload(saved, source);
        assertSourceUnchanged(source);
    }

    @Test
    @DisplayName("explicit null restore is normalized to MINOR")
    void whenNullKindRestore_thenPersistsMinor() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubRestore(doc, 1, 4);

        DocumentVersion result = service.restore(doc.getId(), 1, null);

        assertThat(savedEntity().getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MINOR);
    }

    @Test
    @DisplayName("restore(MAJOR) persists MAJOR on max + 1 with an unchanged 7-component event")
    void whenMajorRestore_thenPersistsMajorPublishesEventAndKeepsSource() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        DocumentVersionEntity source = stubRestore(doc, 1, 4);
        Instant before = Instant.now();

        DocumentVersion result = service.restore(doc.getId(), 1, VersionKind.MAJOR);

        Instant after = Instant.now();
        DocumentVersionEntity saved = savedEntity();
        assertThat(saved.getVersionNumber()).isEqualTo(5);
        assertThat(saved.getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(result.getVersionNumber()).isEqualTo(5);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertRestoreCopiedSourcePayload(saved, source);
        assertSourceUnchanged(source);
        verify(storage).exists(eq(companyId), eq(source.getStorageKey()));
        verify(contentRepository).incrementRefCount(companyId, hash);

        ArgumentCaptor<VersionCreated> eventCaptor = ArgumentCaptor.forClass(VersionCreated.class);
        verify(publisher).publish(eventCaptor.capture());
        VersionCreated event = eventCaptor.getValue();
        assertThat(VersionCreated.class.getRecordComponents()).hasSize(7);
        assertThat(event.documentId()).isEqualTo(doc.getId());
        assertThat(event.version()).isEqualTo(5);
        assertThat(event.hash()).isEqualTo(hash);
        assertThat(event.mime()).isEqualTo("application/pdf");
        assertThat(event.size()).isEqualTo(137L);
        assertThat(event.by()).isEqualTo(userId);
        assertThat(event.at()).isBetween(before, after);
        assertThat(event.idempotencyKey()).isEqualTo("doc:" + doc.getId() + ":v5");
    }

    @Test
    @DisplayName("restore UNIQUE race retries with the same MAJOR kind and max + 1")
    void whenMajorRestoreRace_thenRetryKeepsMajor() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubDocument(doc);
        DocumentVersionEntity source = stubRestoreStorage(doc, 1);
        doReturn(4).doReturn(5).when(versionRepository).maxVersionNumber(any());
        AtomicReference<VersionKind> firstKind = new AtomicReference<>();
        AtomicInteger firstNumber = new AtomicInteger();
        doAnswer(raceSnapshot(firstKind, firstNumber))
                .doAnswer(saveAndAssignId())
                .when(versionRepository).save(any(DocumentVersionEntity.class));

        DocumentVersion result = service.restore(doc.getId(), 1, VersionKind.MAJOR);

        ArgumentCaptor<DocumentVersionEntity> captor = ArgumentCaptor.forClass(DocumentVersionEntity.class);
        verify(versionRepository, atLeastOnce()).save(captor.capture());
        assertThat(captor.getAllValues()).hasSize(2);
        assertThat(firstKind.get()).isEqualTo(VersionKind.MAJOR);
        assertThat(firstNumber.get()).isEqualTo(5);
        assertThat(captor.getAllValues().get(1).getVersionNumber()).isEqualTo(6);
        assertThat(captor.getAllValues().get(1).getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(result.getVersionNumber()).isEqualTo(6);
        assertThat(result.getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertSourceUnchanged(source);
        verify(versionRepository, org.mockito.Mockito.times(2)).maxVersionNumber(any());
    }

    @Test
    @DisplayName("restore guard order: tenant, document, ACL, source, storage, refcount, save")
    void whenRestoring_thenGuardsRunBeforeStorageAndSave() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubRestore(doc, 1, 4);

        service.restore(doc.getId(), 1, VersionKind.MAJOR);

        InOrder order = inOrder(documentRepository, permissionService, versionRepository, storage,
                contentRepository);
        order.verify(documentRepository).findActiveByIdAndCompany(doc.getId(), companyId);
        order.verify(permissionService).require(any(), eq(ResourceType.DOCUMENT), eq(doc.getId()), any(),
                eq(PermissionLevel.WRITE));
        order.verify(versionRepository).findByDocumentAndNumber(doc.getId(), 1);
        order.verify(storage).exists(eq(companyId), anyString());
        order.verify(contentRepository).incrementRefCount(eq(companyId), eq(hash));
        order.verify(versionRepository).save(any(DocumentVersionEntity.class));
    }

    @Test
    @DisplayName("restore with missing tenant fails before any repository, storage or publisher interaction")
    void whenRestoreTenantMissing_thenNoDownstreamInteraction() {
        CompanyContext.clear();

        assertThatThrownBy(() -> service.restore(UUID.randomUUID(), 1, VersionKind.MAJOR))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("companyId");
        verifyNoInteractions(documentRepository, versionRepository, contentRepository, storage,
                typeValidator, malwareScanner, rateLimiter, publisher, permissionService, acl);
    }

    @Test
    @DisplayName("ACL denial fails before validator, rate limiter or storage")
    void whenAclDenied_thenValidatorAndStorageAreNotInvoked() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        stubDocument(doc);
        doThrow(new TenantResourceNotFoundException("Resource not found")).when(permissionService)
                .require(any(), eq(ResourceType.DOCUMENT), eq(doc.getId()), any(), eq(PermissionLevel.WRITE));

        assertThatThrownBy(() -> service.createMetadataOnlyVersion(doc.getId(), "{}", VersionKind.MAJOR))
                .isInstanceOf(TenantResourceNotFoundException.class);
        verifyNoInteractions(typeValidator, rateLimiter, storage, contentRepository, versionRepository, publisher);
    }

    private void stubDocument(DocumentEntity doc) {
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(doc.getId(), companyId);
    }

    private void stubUploadStorage() {
        doReturn(new ContentStorage.StoredContent(companyId + "/ab/" + hash, hash, 137L, "application/pdf"))
                .when(storage).store(any(), eq(companyId), anyString(), anyString());
        doReturn(false).when(contentRepository)
                .storeReference(any(), anyString(), anyLong(), anyString(), anyString());
    }

    private void stubUpload(int maxVersion) {
        stubUploadStorage();
        doReturn(maxVersion).when(versionRepository).maxVersionNumber(any());
        doAnswer(saveAndAssignId()).when(versionRepository).save(any(DocumentVersionEntity.class));
    }

    private void stubMetadataOnlyStorage(DocumentEntity doc, int sourceVersion) {
        DocumentVersionEntity source = DocumentFake.fakeVersionEntity(doc.getId(), sourceVersion, hash);
        doc.setCurrentVersionId(source.getId());
        doReturn(Optional.of(source)).when(versionRepository).findById(source.getId());
        doReturn(true).when(storage).exists(eq(companyId), anyString());
    }

    private DocumentVersionEntity stubRestore(DocumentEntity doc, int sourceVersion, int maxVersion) {
        stubDocument(doc);
        DocumentVersionEntity source = stubRestoreStorage(doc, sourceVersion);
        doReturn(maxVersion).when(versionRepository).maxVersionNumber(any());
        doAnswer(saveAndAssignId()).when(versionRepository).save(any(DocumentVersionEntity.class));
        return source;
    }

    private DocumentVersionEntity stubRestoreStorage(DocumentEntity doc, int sourceVersion) {
        DocumentVersionEntity source = DocumentFake.fakeVersionEntity(doc.getId(), sourceVersion, hash);
        source.setVersionKind(VersionKind.MAJOR);
        source.setMetadataJson(restoreMetadata);
        doc.setCurrentVersionId(source.getId());
        doReturn(Optional.of(source)).when(versionRepository).findByDocumentAndNumber(doc.getId(), sourceVersion);
        doReturn(true).when(storage).exists(eq(companyId), eq(source.getStorageKey()));
        return source;
    }

    private void assertRestoreCopiedSourcePayload(DocumentVersionEntity saved, DocumentVersionEntity source) {
        assertThat(saved.getContentHash()).isEqualTo(source.getContentHash());
        assertThat(saved.getSizeBytes()).isEqualTo(source.getSizeBytes());
        assertThat(saved.getMimeType()).isEqualTo(source.getMimeType());
        assertThat(saved.getStorageKey()).isEqualTo(source.getStorageKey());
        assertThat(saved.getMetadataJson()).isEqualTo(source.getMetadataJson());
        assertThat(saved.getCreatedBy()).isEqualTo(userId);
    }

    private void assertSourceUnchanged(DocumentVersionEntity source) {
        assertThat(source.getVersionNumber()).isEqualTo(1);
        assertThat(source.getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(source.getContentHash()).isEqualTo(hash);
        assertThat(source.getSizeBytes()).isEqualTo(137L);
        assertThat(source.getMimeType()).isEqualTo("application/pdf");
        assertThat(source.getStorageKey()).isEqualTo(companyId + "/ab/" + hash);
        assertThat(source.getMetadataJson()).isEqualTo(restoreMetadata);
        verify(versionRepository, org.mockito.Mockito.never()).save(source);
    }

    private void stubMetadataOnly(DocumentEntity doc, int maxVersion) {
        stubDocument(doc);
        stubMetadataOnlyStorage(doc, maxVersion);
        doReturn(maxVersion).when(versionRepository).maxVersionNumber(any());
        doAnswer(saveAndAssignId()).when(versionRepository).save(any(DocumentVersionEntity.class));
    }

    private Answer<DocumentVersionEntity> saveAndAssignId() {
        return invocation -> {
            DocumentVersionEntity entity = invocation.getArgument(0);
            entity.setId(UUID.randomUUID());
            return entity;
        };
    }

    private Answer<DocumentVersionEntity> raceSnapshot(AtomicReference<VersionKind> firstKind,
                                                       AtomicInteger firstNumber) {
        return invocation -> {
            DocumentVersionEntity entity = invocation.getArgument(0);
            firstKind.set(entity.getVersionKind());
            firstNumber.set(entity.getVersionNumber());
            throw new DataIntegrityViolationException("race on UNIQUE(document_id, version_number)");
        };
    }

    private DocumentVersionEntity savedEntity() {
        ArgumentCaptor<DocumentVersionEntity> captor = ArgumentCaptor.forClass(DocumentVersionEntity.class);
        verify(versionRepository, atLeastOnce()).save(captor.capture());
        return captor.getValue();
    }
}
