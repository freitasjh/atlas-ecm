package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentFilter;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import br.com.fusionlf.ecm.document.api.exception.ArchivedImmutableException;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotDraftException;
import br.com.fusionlf.ecm.document.api.exception.IllegalDocumentStatusException;
import br.com.fusionlf.ecm.document.api.exception.MetadataInvalidException;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.document.api.port.MalwareScanner;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootAccessStateReader;
import br.com.fusionlf.ecm.document.fake.DocumentFake;
import br.com.fusionlf.ecm.document.fake.FolderFake;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentVersionEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.filter.MetadataPredicateResolver;
import br.com.fusionlf.ecm.document.impl.repository.ContentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentVersionRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import br.com.fusionlf.ecm.metadata.api.validation.FieldViolation;
import br.com.fusionlf.ecm.metadata.api.validation.MetadataViolationReason;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class DocumentServiceImplTest {

    @Mock
    private DocumentRepository repository;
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
    private FolderRepository folderRepository;
    @Mock
    private AclGate permissionService;
    @Mock
    private NodeGrantService grantService;
    @Mock
    private RootAccessStateReader rootAccessStateReader;
    @Mock
    private AclContextAssembler acl;
    @Mock
    private MetadataPredicateResolver metadataPredicateResolver;
    @Mock
    private AuditRecorder auditRecorder;

    private DocumentServiceImpl service;
    private final UUID companyId = DocumentFake.companyId();
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, userId, List.of("TENANT_ADMIN"));
        service = new DocumentServiceImpl(repository, versionRepository, contentRepository, storage,
                typeValidator, malwareScanner, publisher, rateLimiter, folderRepository,
                rootAccessStateReader, permissionService, grantService, acl, metadataPredicateResolver,
                auditRecorder, true, 2000);
        FolderEntity readableRoot = FolderFake.fakeRootEntity();
        readableRoot.setInheritPermissions(false);
        org.mockito.Mockito.lenient().doReturn(Optional.of(readableRoot))
                .when(folderRepository).findRootByCompany(companyId);
        org.mockito.Mockito.lenient().doReturn(br.com.fusionlf.ecm.accesscontrol.api.domain.RootAccessState.ready())
                .when(rootAccessStateReader).read(companyId, readableRoot.getId());
        org.mockito.Mockito.lenient().doReturn(new br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject(
                companyId, userId, List.of())).when(acl).currentSubject();
        org.mockito.Mockito.lenient().doReturn(List.of()).when(acl)
                .folderChain(any(UUID.class), eq(companyId));
        org.mockito.Mockito.lenient().doReturn(new EffectivePermission(PermissionLevel.MANAGE, false,
                readableRoot.getId())).when(permissionService)
                .load(any(), eq(ResourceType.FOLDER), any(), any());
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            java.util.Map<UUID, UUID> parentByDoc = invocation.getArgument(1);
            java.util.Map<UUID, List<PathNode>> chains = new java.util.LinkedHashMap<>();
            parentByDoc.forEach((id, parentId) -> chains.put(id, List.of()));
            return chains;
        }).when(acl).documentAncestorsFor(eq(companyId), any());
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("foreign company document -> 404 uniform even for PLATFORM_ADMIN")
    void whenForeignCompany_then404() {
        UUID foreignCompanyId = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        CompanyContext.set(foreignCompanyId, userId, List.of("PLATFORM_ADMIN"));
        doReturn(Optional.empty()).when(repository).findActiveByIdAndCompany(id, foreignCompanyId);

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException.class);
    }

    @Test
    @DisplayName("create happy path -> DRAFT v1 with hash")
    void whenCreateValid_thenReturnDraftV1() throws Exception {
        DocumentEntity saved = DocumentFake.fakeEntity();
        DocumentVersionEntity version = DocumentFake.fakeVersionEntity(saved.getId(), 1, DocumentFake.hash(1));
        doNothing().when(typeValidator).validate(any(), any(), any());
        FolderEntity dest = FolderFake.fakeEntity(UUID.randomUUID(), "/x/", 1);
        dest.setCompanyId(companyId);
        dest.setCode(FolderCode.CUSTOM);
        doReturn(Optional.of(dest)).when(folderRepository).findByIdAndCompany(any(), any());
        doReturn(saved).when(repository).save(any(DocumentEntity.class));
        doReturn(new ContentStorage.StoredContent(companyId + "/ab/" + DocumentFake.hash(1),
                DocumentFake.hash(1), 137L, "application/pdf"))
                .when(storage).store(any(), any(), any(), any());
        doReturn(false).when(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(), anyString());
        doReturn(version).when(versionRepository).save(any(DocumentVersionEntity.class));
        doReturn(saved).when(repository).update(any(DocumentEntity.class));

        Document result = service.create(DocumentFake.fake(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "contrato.pdf", "application/pdf", "{}");

        assertThat(result).isNotNull();
        assertThat(result.getStatus()).isEqualTo(DocumentStatus.DRAFT);
        assertThat(result.getCurrentVersionNumber()).isEqualTo(1);
        verify(permissionService).require(any(), any(), any(), any(), any());
        verify(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(), anyString());
        verify(publisher, org.mockito.Mockito.times(2)).publish(any());
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.DOCUMENT_CREATED);
        assertThat(audit.getValue().outcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(audit.getValue().resourceId()).isEqualTo(result.getId());
    }

    @Test
    @DisplayName("create blank title -> 400 DomainException")
    void whenCreateBlankTitle_thenThrowDomain() {
        Document doc = DocumentFake.fake();
        doc.setTitle(" ");

        assertThatThrownBy(() -> service.create(doc,
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "a.pdf", "application/pdf", "{}"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("create invalid metadata -> validator throws METADATA_INVALID")
    void whenCreateInvalidMetadata_thenThrowMetadataInvalid() {
        doThrow(new MetadataInvalidException(List.of(
                new FieldViolation("CPF", MetadataViolationReason.REQUIRED_MISSING))))
                .when(typeValidator).validate(any(), any(), any());

        assertThatThrownBy(() -> service.create(DocumentFake.fake(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "a.pdf", "application/pdf", "{}"))
                .isInstanceOf(MetadataInvalidException.class);
    }

    @Test
    @DisplayName("PUBLISHED -> DRAFT transition -> 422 ILLEGAL_STATUS")
    void whenPublishToDraft_thenThrowIllegalStatus() {
        DocumentEntity existing = DocumentFake.fakeEntity();
        existing.setStatus(DocumentStatus.PUBLISHED);
        doReturn(Optional.of(existing)).when(repository).findActiveByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.changeStatus(existing.getId(), DocumentStatus.DRAFT))
                .isInstanceOf(IllegalDocumentStatusException.class);
    }

    @Test
    @DisplayName("DRAFT -> PUBLISHED transition -> 200")
    void whenDraftToPublished_thenReturnPublished() {
        DocumentEntity existing = DocumentFake.fakeEntity();
        existing.setStatus(DocumentStatus.DRAFT);
        doReturn(Optional.of(existing)).when(repository).findActiveByIdAndCompany(any(), any());
        doReturn(existing).when(repository).update(any(DocumentEntity.class));

        Document result = service.changeStatus(existing.getId(), DocumentStatus.PUBLISHED);

        assertThat(result.getStatus()).isEqualTo(DocumentStatus.PUBLISHED);
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.DOCUMENT_STATUS_CHANGED);
        assertThat(audit.getValue().details()).contains("PUBLISHED");
    }

    @Test
    @DisplayName("update ARCHIVED -> 422 ARCHIVED_IMMUTABLE")
    void whenUpdateArchived_thenThrowArchivedImmutable() {
        DocumentEntity existing = DocumentFake.fakeEntity();
        existing.setStatus(DocumentStatus.ARCHIVED);
        doReturn(Optional.of(existing)).when(repository).findActiveByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.update(existing.getId(), DocumentFake.fake()))
                .isInstanceOf(ArchivedImmutableException.class);
    }

    @Test
    @DisplayName("delete PUBLISHED without force -> 409 DOCUMENT_NOT_DRAFT")
    void whenDeletePublishedWithoutForce_thenThrowNotDraft() {
        DocumentEntity existing = DocumentFake.fakeEntity();
        existing.setStatus(DocumentStatus.PUBLISHED);
        doReturn(Optional.of(existing)).when(repository).findActiveByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.delete(existing.getId(), false))
                .isInstanceOf(DocumentNotDraftException.class);
    }

    @Test
    @DisplayName("delete PUBLISHED with force -> soft-delete sets deleted_at")
    void whenDeletePublishedWithForce_thenSoftDelete() {
        DocumentEntity existing = DocumentFake.fakeEntity();
        existing.setStatus(DocumentStatus.PUBLISHED);
        doReturn(Optional.of(existing)).when(repository).findActiveByIdAndCompany(any(), any());
        doReturn(List.of()).when(versionRepository).findDistinctContentHashes(any());
        doReturn(existing).when(repository).update(any(DocumentEntity.class));

        service.delete(existing.getId(), true);

        assertThat(existing.getDeletedAt()).isNotNull();
        verify(repository).update(any(DocumentEntity.class));
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.DOCUMENT_DELETED);
    }

    @Test
    @DisplayName("C1 delete multi-version -> decrement each DISTINCT hash once")
    void whenDeleteMultiVersion_thenDecrementEachDistinctHash() {
        DocumentEntity existing = DocumentFake.fakeEntity();
        existing.setStatus(DocumentStatus.DRAFT);
        String hashA = DocumentFake.hash(11);
        String hashB = DocumentFake.hash(12);
        doReturn(Optional.of(existing)).when(repository).findActiveByIdAndCompany(any(), any());
        doReturn(List.of(hashA, hashB)).when(versionRepository).findDistinctContentHashes(existing.getId());
        doReturn(existing).when(repository).update(any(DocumentEntity.class));

        service.delete(existing.getId(), false);

        verify(contentRepository).decrementRefCount(companyId, hashA);
        verify(contentRepository).decrementRefCount(companyId, hashB);
        verify(contentRepository, org.mockito.Mockito.times(2))
                .decrementRefCount(any(), anyString());
    }

    @Test
    @DisplayName("C2 create uses atomic storeReference (ref_count=1, no zero-state)")
    void whenCreateValid_thenUseAtomicStoreReference() throws Exception {
        DocumentEntity saved = DocumentFake.fakeEntity();
        DocumentVersionEntity version = DocumentFake.fakeVersionEntity(saved.getId(), 1, DocumentFake.hash(21));
        doNothing().when(typeValidator).validate(any(), any(), any());
        FolderEntity dest = FolderFake.fakeEntity(UUID.randomUUID(), "/x/", 1);
        dest.setCompanyId(companyId);
        dest.setCode(FolderCode.CUSTOM);
        doReturn(Optional.of(dest)).when(folderRepository).findByIdAndCompany(any(), any());
        doReturn(saved).when(repository).save(any(DocumentEntity.class));
        doReturn(new ContentStorage.StoredContent(companyId + "/ab/" + DocumentFake.hash(21),
                DocumentFake.hash(21), 137L, "application/pdf"))
                .when(storage).store(any(), any(), any(), any());
        doReturn(false).when(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(), anyString());
        doReturn(version).when(versionRepository).save(any(DocumentVersionEntity.class));
        doReturn(saved).when(repository).update(any(DocumentEntity.class));

        service.create(DocumentFake.fake(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "a.pdf", "application/pdf", "{}");

        verify(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(), anyString());
        verify(contentRepository, org.mockito.Mockito.never()).save(any());
        verify(contentRepository, org.mockito.Mockito.never()).incrementRefCount(any(), anyString());
    }

    @Test
    @DisplayName("filter clamps oversize page -> max 100")
    void whenFilterOversize_thenClamp100() {
        doReturn(List.of()).when(repository)
                .findActiveByCompanyWindow(any(), any(), any(), any(), anyInt(), anyInt());

        Page<Document> page = service.filter(new DocumentFilter(), PageRequest.of(0, 500));

        assertThat(page).isNotNull();
        assertThat(page.getPageable().getPageSize()).isLessThanOrEqualTo(100);
    }
    @Test
    @DisplayName("when ACL ancestor snapshot is missing -> list fails closed")
    void whenAclAncestorSnapshotMissing_thenFilterFailsClosed() {
        DocumentEntity entity = DocumentFake.fakeEntity();
        doReturn(List.of(entity), List.of()).when(repository)
                .findActiveByCompanyWindow(any(), any(), any(), any(), anyInt(), anyInt());
        doReturn(java.util.Map.of()).when(acl).documentAncestorsFor(eq(companyId), any());

        assertThatThrownBy(() -> service.filter(new DocumentFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
    }

    @Test
    @DisplayName("when ACL enforcement disabled -> list fails closed")
    void whenAclEnforcementDisabled_thenFilterFailsClosed() {
        DocumentServiceImpl disabled = new DocumentServiceImpl(repository, versionRepository, contentRepository,
                storage, typeValidator, malwareScanner, publisher, rateLimiter, folderRepository,
                rootAccessStateReader, permissionService, grantService, acl, metadataPredicateResolver,
                auditRecorder, false, 2000);

        assertThatThrownBy(() -> disabled.filter(new DocumentFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("filter with missing root -> repair required without document read")
    void whenFilterRootMissing_thenFailClosedWithoutReadingDocuments() {
        doReturn(Optional.empty()).when(folderRepository).findRootByCompany(companyId);

        assertThatThrownBy(() -> service.filter(new DocumentFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
    }

    @Test
    @DisplayName("detail with missing root -> repair required without document read")
    void whenFindRootMissing_thenFailClosedWithoutReadingDocument() {
        UUID id = UUID.randomUUID();
        doReturn(Optional.empty()).when(folderRepository).findRootByCompany(companyId);
        doReturn(Optional.of(DocumentFake.fakeEntity())).when(repository)
                .findActiveByIdAndCompany(any(), eq(companyId));

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
    }


    // ------------------------------------------------------------------
    // B7.1 exact projection over windowed candidates
    // ------------------------------------------------------------------

    private static final int WINDOW = DocumentServiceImpl.ACL_WINDOW_SIZE;

    @Test
    @DisplayName("B7.1 exactly 1000 candidates -> exact total across ten windows")
    void whenExactly1000Candidates_thenExactTotalInTenWindows() {
        List<DocumentEntity> all = documents(1000);
        stubWindows(all);
        readExcept(Set.of());

        Page<Document> page = service.filter(new DocumentFilter(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(1000);
        assertThat(page.getContent()).hasSize(20);
        verify(permissionService, times(10)).resolvePage(any(), eq(ResourceType.DOCUMENT), any(), any());
        verify(repository).hasActiveByCompanyCandidateBeyond(eq(companyId), any(), any(), any(), eq(1000));
    }

    @Test
    @DisplayName("B7.1 1001 candidates -> 503 budget exceeded, no partial page or total")
    void when1001Candidates_thenBudgetExceeded() {
        stubWindows(documents(1001));
        readExcept(Set.of());

        assertThatThrownBy(() -> service.filter(new DocumentFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection budget exceeded");
                });
    }

    @Test
    @DisplayName("B7.1 hidden candidates in later windows never inflate the total")
    void whenHiddenAcrossWindows_thenTotalIsExactVisibleCount() {
        List<DocumentEntity> all = documents(240);
        Set<UUID> hidden = Set.of(all.get(105).getId(), all.get(106).getId(), all.get(230).getId());
        stubWindows(all);
        readExcept(hidden);

        Page<Document> page = service.filter(new DocumentFilter(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(237);
        assertThat(page.getContent()).extracting(Document::getId).doesNotContainAnyElementsOf(hidden);
    }

    @Test
    @DisplayName("B7.1 one ACL batch per window, never one per row")
    void whenWindowed_thenOneAclBatchPerWindow() {
        stubWindows(documents(250));
        readExcept(Set.of());

        service.filter(new DocumentFilter(), PageRequest.of(0, 20));

        verify(permissionService, times(3)).resolvePage(any(), eq(ResourceType.DOCUMENT), any(), any());
        org.mockito.ArgumentCaptor<List<NodeRef>> captor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(permissionService, times(3)).resolvePage(any(), eq(ResourceType.DOCUMENT), captor.capture(),
                any());
        assertThat(captor.getAllValues()).allSatisfy(refs -> assertThat(refs).hasSizeLessThanOrEqualTo(100));
    }

    @Test
    @DisplayName("B7.1 pages of the same snapshot neither duplicate nor omit a candidate")
    void whenPagingAcrossWindows_thenNoDuplicateAndNoOmission() {
        List<DocumentEntity> all = documents(240);
        stubWindows(all);
        readExcept(Set.of());

        List<UUID> paged = new java.util.ArrayList<>();
        for (int pageNumber = 0; pageNumber < 3; pageNumber++) {
            Page<Document> page = service.filter(new DocumentFilter(), PageRequest.of(pageNumber, 100));
            assertThat(page.getTotalElements()).isEqualTo(240);
            paged.addAll(page.getContent().stream().map(Document::getId).toList());
        }

        assertThat(paged).hasSize(240).doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(all.stream().map(DocumentEntity::getId).toList());
    }

    @Test
    @DisplayName("B7.1 DRAFT needs its own grant: inherited is hidden, direct MANAGE is visible")
    void whenDraftThenFolderInheritanceDoesNotRevealIt() {
        List<DocumentEntity> all = List.of(
                document(DocumentStatus.DRAFT, "Rascunho herdado"),
                document(DocumentStatus.DRAFT, "Rascunho proprio"),
                document(DocumentStatus.PUBLISHED, "Publicado"));
        stubWindows(all);
        Set<UUID> ownGrant = Set.of(all.get(1).getId());
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            List<NodeRef> refs = invocation.getArgument(2);
            java.util.Map<UUID, EffectivePermission> resolved = new java.util.LinkedHashMap<>();
            for (NodeRef ref : refs) {
                boolean own = ownGrant.contains(ref.id());
                resolved.put(ref.id(), new EffectivePermission(PermissionLevel.MANAGE, !own, ref.id()));
            }
            return resolved;
        }).when(permissionService).resolvePage(any(), eq(ResourceType.DOCUMENT), any(), any());

        Page<Document> page = service.filter(new DocumentFilter(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(Document::getId)
                .containsExactly(all.get(1).getId(), all.get(2).getId());
    }

    @Test
    @DisplayName("B7.1 candidate without READ item leaves -> exact total zero")
    void whenNoItemHasRead_thenExactTotalZero() {
        stubWindows(documents(5));
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            List<NodeRef> refs = invocation.getArgument(2);
            java.util.Map<UUID, EffectivePermission> resolved = new java.util.LinkedHashMap<>();
            for (NodeRef ref : refs) {
                resolved.put(ref.id(), new EffectivePermission(null, false, null));
            }
            return resolved;
        }).when(permissionService).resolvePage(any(), eq(ResourceType.DOCUMENT), any(), any());

        Page<Document> page = service.filter(new DocumentFilter(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isZero();
        assertThat(page.getContent()).isEmpty();
    }

    @Test
    @DisplayName("B7.1 projection deadline blown -> 503 timeout, no partial page or total")
    void whenDeadlineIsBlown_thenTimeout() {
        DocumentServiceImpl expiring = new DocumentServiceImpl(repository, versionRepository,
                contentRepository, storage, typeValidator, malwareScanner, publisher, rateLimiter,
                folderRepository, rootAccessStateReader, permissionService, grantService, acl,
                metadataPredicateResolver, auditRecorder, true, 0);

        // The deadline is checked before the first window is read, so no candidate is ever loaded.
        assertThatThrownBy(() -> expiring.filter(new DocumentFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection timed out");
                });
    }

    @Test
    @DisplayName("B7.1 candidate query failure -> 503, never a partial page or total")
    void whenCandidateQueryFails_thenUnavailable() {
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("connection reset"))
                .when(repository).findActiveByCompanyWindow(eq(companyId), any(), any(), any(), anyInt(),
                        anyInt());

        assertThatThrownBy(() -> service.filter(new DocumentFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection is unavailable");
                });
    }

    @Test
    @DisplayName("B7.1 an id repeated across windows -> 503, snapshot treated as inconsistent")
    void whenCandidateIdRepeatsAcrossWindows_thenUnavailable() {
        List<DocumentEntity> all = new java.util.ArrayList<>(documents(100));
        all.addAll(documents(100));
        all.set(100, all.get(0));
        stubWindows(all);
        readExcept(Set.of());

        assertThatThrownBy(() -> service.filter(new DocumentFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection is unavailable");
                });
    }

    private List<DocumentEntity> documents(int count) {
        List<DocumentEntity> all = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            all.add(document(DocumentStatus.PUBLISHED, String.format("Doc %04d", i)));
        }
        return all;
    }

    private DocumentEntity document(DocumentStatus status, String title) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setParentFolderId(UUID.randomUUID());
        entity.setTitle(title);
        entity.setStatus(status);
        entity.setCreatedBy(UUID.randomUUID());
        return entity;
    }

    private void stubWindows(List<DocumentEntity> all) {
        java.util.Map<Integer, List<DocumentEntity>> byOffset = new java.util.LinkedHashMap<>();
        for (int i = 0; i < all.size(); i += WINDOW) {
            byOffset.put(i, List.copyOf(all.subList(i, Math.min(i + WINDOW, all.size()))));
        }
        doAnswer(invocation -> byOffset.getOrDefault(invocation.getArgument(4), List.of()))
                .when(repository).findActiveByCompanyWindow(eq(companyId), any(), any(), any(), anyInt(),
                        eq(WINDOW));
        org.mockito.Mockito.lenient().doAnswer(invocation -> byOffset.containsKey(invocation.getArgument(4)))
                .when(repository).hasActiveByCompanyCandidateBeyond(eq(companyId), any(), any(), any(), anyInt());
    }

    private void readExcept(Set<UUID> hidden) {
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            List<NodeRef> refs = invocation.getArgument(2);
            java.util.Map<UUID, EffectivePermission> resolved = new java.util.LinkedHashMap<>();
            for (NodeRef ref : refs) {
                resolved.put(ref.id(), hidden.contains(ref.id())
                        ? new EffectivePermission(null, false, null)
                        : new EffectivePermission(PermissionLevel.READ, false, ref.id()));
            }
            return resolved;
        }).when(permissionService).resolvePage(any(), eq(ResourceType.DOCUMENT), any(), any());
    }
}
