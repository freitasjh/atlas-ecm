package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootAccessStateReader;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.document.api.port.MalwareScanner;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class DocumentServiceAclTest {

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
    private final UUID companyUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, userId, companyUserId, List.of("COMPANY_MEMBER"));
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
        org.mockito.Mockito.lenient().doReturn(new EffectivePermission(PermissionLevel.MANAGE, false,
                readableRoot.getId())).when(permissionService)
                .load(any(), eq(ResourceType.FOLDER), any(), any());
        NodeSubject subject = new NodeSubject(companyId, companyUserId, List.of());
        org.mockito.Mockito.lenient().doReturn(subject).when(acl).currentSubject();
        org.mockito.Mockito.lenient().doReturn(List.of()).when(acl)
                .documentChain(any(UUID.class), eq(companyId));
        org.mockito.Mockito.lenient().doReturn(List.of()).when(acl)
                .folderChain(any(UUID.class), eq(companyId));
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            java.util.Map<UUID, java.util.UUID> parentByDoc = invocation.getArgument(1);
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
    @DisplayName("RN-08: cross-tenant document -> 404 before any gate call")
    void whenCrossTenant_then404() {
        UUID id = UUID.randomUUID();
        doReturn(Optional.empty()).when(repository).findActiveByIdAndCompany(id, companyId);

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(DocumentNotFoundException.class);
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("RF14: DRAFT + READ-only -> 404 uniform (never 403/200)")
    void whenDraftAndOnlyRead_thenThrowNotFound() {
        DocumentEntity entity = DocumentFake.fakeEntity();
        entity.setStatus(DocumentStatus.DRAFT);
        doReturn(Optional.of(entity)).when(repository).findActiveByIdAndCompany(entity.getId(), companyId);
        doNothing().when(permissionService).require(any(NodeSubject.class), eq(ResourceType.DOCUMENT),
                eq(entity.getId()), any(), eq(PermissionLevel.READ));
        doReturn(new EffectivePermission(PermissionLevel.READ, true, UUID.randomUUID()))
                .when(permissionService).load(any(NodeSubject.class), eq(ResourceType.DOCUMENT),
                        eq(entity.getId()), any());

        assertThatThrownBy(() -> service.findById(entity.getId()))
                .isInstanceOf(DocumentNotFoundException.class);
    }

    @Test
    @DisplayName("RF14: DRAFT with inherited MANAGE remains hidden")
    void whenDraftHasInheritedManage_thenThrowNotFound() {
        DocumentEntity entity = DocumentFake.fakeEntity();
        entity.setStatus(DocumentStatus.DRAFT);
        doReturn(Optional.of(entity)).when(repository).findActiveByIdAndCompany(entity.getId(), companyId);
        doReturn(new EffectivePermission(PermissionLevel.MANAGE, true, UUID.randomUUID()))
                .when(permissionService).load(any(NodeSubject.class), eq(ResourceType.DOCUMENT),
                        eq(entity.getId()), any());

        assertThatThrownBy(() -> service.findById(entity.getId()))
                .isInstanceOf(DocumentNotFoundException.class);
    }

    @Test
    @DisplayName("RF14: direct READ makes DRAFT visible")
    void whenDraftHasDirectRead_thenVisible() {
        DocumentEntity entity = DocumentFake.fakeEntity();
        entity.setStatus(DocumentStatus.DRAFT);
        doReturn(Optional.of(entity)).when(repository).findActiveByIdAndCompany(entity.getId(), companyId);
        doReturn(new EffectivePermission(PermissionLevel.READ, false, entity.getId()))
                .when(permissionService).load(any(NodeSubject.class), eq(ResourceType.DOCUMENT),
                        eq(entity.getId()), any());

        assertThat(service.findById(entity.getId())).isNotNull();
    }

    @Test
    @DisplayName("RF14: author with MANAGE sees own draft -> 200")
    void whenAuthorWithManage_thenDraftVisible() throws Exception {
        DocumentEntity entity = DocumentFake.fakeEntity();
        entity.setStatus(DocumentStatus.DRAFT);
        doReturn(Optional.of(entity)).when(repository).findActiveByIdAndCompany(entity.getId(), companyId);
        doNothing().when(permissionService).require(any(NodeSubject.class), eq(ResourceType.DOCUMENT),
                eq(entity.getId()), any(), eq(PermissionLevel.READ));
        doReturn(new EffectivePermission(PermissionLevel.MANAGE, false, entity.getId()))
                .when(permissionService).load(any(NodeSubject.class), eq(ResourceType.DOCUMENT),
                        eq(entity.getId()), any());

        var result = service.findById(entity.getId());

        assertThat(result).isNotNull();
        assertThat(result.getStatus()).isEqualTo(DocumentStatus.DRAFT);
    }

    @Test
    @DisplayName("RN-08: update without READ -> 404 propagates")
    void whenNoGrant_thenUpdate404() {
        DocumentEntity existing = DocumentFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findActiveByIdAndCompany(existing.getId(), companyId);
        doThrow(new TenantResourceNotFoundException("Resource not found")).when(permissionService)
                .require(any(NodeSubject.class), eq(ResourceType.DOCUMENT), eq(existing.getId()), any(),
                        eq(PermissionLevel.WRITE));

        var patch = new br.com.fusionlf.ecm.document.api.domain.Document();
        patch.setTitle("Novo titulo");
        assertThatThrownBy(() -> service.update(existing.getId(), patch))
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    @Test
    @DisplayName("BE-31b: creator receives MANAGE in the creation transaction")
    void whenCreator_thenAutoGrantManage() throws Exception {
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
        doReturn(false).when(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(),
                anyString());
        doReturn(version).when(versionRepository).save(any(DocumentVersionEntity.class));
        doReturn(saved).when(repository).update(any(DocumentEntity.class));

        var result = service.create(DocumentFake.fake(),
                new ByteArrayInputStream(DocumentFake.pdfBytes()), "contrato.pdf", "application/pdf", "{}");

        assertThat(result).isNotNull();
        verify(grantService).ensureCreatorManage(eq(companyId), eq(ResourceType.DOCUMENT), eq(saved.getId()),
                eq(companyUserId), any(UUID.class));
    }

    @Test
    @DisplayName("B7.1 B2-1/B2-3: filter drops unreadable -> exact total over the visible set")
    void whenFilterPage_thenUnreadableHiddenAndTotalIsExact() {
        DocumentEntity visible = DocumentFake.fakeEntity();
        visible.setStatus(DocumentStatus.PUBLISHED);
        DocumentEntity hidden = DocumentFake.fakeEntity();
        hidden.setStatus(DocumentStatus.PUBLISHED);
        doReturn(List.of(visible, hidden), List.of())
                .when(repository).findActiveByCompanyWindow(eq(companyId), any(), any(), any(), eq(0), eq(100));
        doReturn(java.util.Map.of(visible.getId(),
                        new EffectivePermission(PermissionLevel.READ, false, visible.getId()),
                        hidden.getId(), new EffectivePermission(null, false, null)))
                .when(permissionService).resolvePage(any(NodeSubject.class), eq(ResourceType.DOCUMENT),
                        any(), any());

        var result = service.filter(null, org.springframework.data.domain.PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getEffectivePermission()).isEqualTo("READ");
        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(permissionService, org.mockito.Mockito.times(1)).resolvePage(any(NodeSubject.class),
                eq(ResourceType.DOCUMENT), any(), any());
    }
}
