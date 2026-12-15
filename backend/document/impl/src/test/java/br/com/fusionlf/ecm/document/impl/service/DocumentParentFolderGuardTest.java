package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootAccessStateReader;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import br.com.fusionlf.ecm.document.api.exception.FolderNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.ParentFolderRequiredException;
import br.com.fusionlf.ecm.document.api.exception.RootCannotContainDocumentsException;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.document.api.port.MalwareScanner;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
import br.com.fusionlf.ecm.document.fake.DocumentFake;
import br.com.fusionlf.ecm.document.fake.FolderFake;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class DocumentParentFolderGuardTest {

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
    private RootAccessStateReader rootAccessStateReader;
    @Mock
    private AclContextAssembler acl;
    @Mock
    private MetadataPredicateResolver metadataPredicateResolver;
    @Mock
    private AuditRecorder auditRecorder;

    private DocumentServiceImpl service;
    private final UUID companyId = DocumentFake.companyId();

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("TENANT_ADMIN"));
        service = new DocumentServiceImpl(repository, versionRepository, contentRepository, storage,
                typeValidator, malwareScanner, publisher, rateLimiter, folderRepository,
                rootAccessStateReader, permissionService, null, acl, metadataPredicateResolver, auditRecorder, true, 2000);
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("create without parentFolder -> 422 PARENT_FOLDER_REQUIRED")
    void whenCreateWithoutParent_thenThrow422() {
        Document doc = DocumentFake.fake();
        doc.setParentFolderId(null);

        assertThatThrownBy(() -> service.create(doc,
                new java.io.ByteArrayInputStream(DocumentFake.pdfBytes()), "a.pdf", "application/pdf", "{}"))
                .isInstanceOf(ParentFolderRequiredException.class);
    }

    @Test
    @DisplayName("create in root -> 422 ROOT_CANNOT_CONTAIN_DOCUMENTS")
    void whenCreateInRoot_thenThrow422() {
        FolderEntity root = FolderFake.fakeRootEntity();
        root.setCompanyId(companyId);
        doReturn(Optional.of(root)).when(folderRepository).findByIdAndCompany(root.getId(), companyId);

        Document doc = DocumentFake.fake();
        doc.setParentFolderId(root.getId());

        assertThatThrownBy(() -> service.create(doc,
                new java.io.ByteArrayInputStream(DocumentFake.pdfBytes()), "a.pdf", "application/pdf", "{}"))
                .isInstanceOf(RootCannotContainDocumentsException.class);
    }

    @Test
    @DisplayName("create in other-tenant folder -> 404")
    void whenCreateCrossTenantFolder_thenThrow404() {
        UUID folderId = UUID.randomUUID();
        doReturn(Optional.empty()).when(folderRepository).findByIdAndCompany(folderId, companyId);

        Document doc = DocumentFake.fake();
        doc.setParentFolderId(folderId);

        assertThatThrownBy(() -> service.create(doc,
                new java.io.ByteArrayInputStream(DocumentFake.pdfBytes()), "a.pdf", "application/pdf", "{}"))
                .isInstanceOf(FolderNotFoundException.class);
    }

    @Test
    @DisplayName("update moving doc to root -> 422")
    void whenUpdateMoveToRoot_thenThrow422() {
        DocumentEntity existing = DocumentFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findActiveByIdAndCompany(existing.getId(), companyId);
        FolderEntity root = FolderFake.fakeRootEntity();
        root.setCompanyId(companyId);
        root.setCode(FolderCode.ROOT);
        doReturn(Optional.of(root)).when(folderRepository).findByIdAndCompany(root.getId(), companyId);

        Document patch = new Document();
        patch.setParentFolderId(root.getId());

        assertThatThrownBy(() -> service.update(existing.getId(), patch))
                .isInstanceOf(RootCannotContainDocumentsException.class);
    }

    @Test
    @DisplayName("update moving doc to valid folder -> ok")
    void whenUpdateMoveValid_thenUpdate() {
        DocumentEntity existing = DocumentFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findActiveByIdAndCompany(existing.getId(), companyId);
        FolderEntity dest = FolderFake.fakeEntity(UUID.randomUUID(), "/x/", 1);
        dest.setCompanyId(companyId);
        dest.setCode(FolderCode.CUSTOM);
        doReturn(Optional.of(dest)).when(folderRepository).findByIdAndCompany(dest.getId(), companyId);
        doReturn(existing).when(repository).update(any(DocumentEntity.class));

        Document patch = new Document();
        patch.setParentFolderId(dest.getId());

        service.update(existing.getId(), patch);

        verify(repository).update(any(DocumentEntity.class));
    }
}
