package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.DocumentDownloadAuditService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.document.api.port.MalwareScanner;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
import br.com.fusionlf.ecm.document.fake.DocumentFake;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.repository.ContentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentVersionRepository;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

@ExtendWith(MockitoExtension.class)
class DocumentVersionServiceAclTest {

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
    private final UUID companyUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, UUID.randomUUID(), companyUserId, List.of("COMPANY_MEMBER"));
        service = new DocumentVersionServiceImpl(documentRepository, versionRepository, contentRepository,
                storage, typeValidator, malwareScanner, publisher, rateLimiter, permissionService, acl,
lockGuard, auditRecorder, downloadAudit, true);
        NodeSubject subject = new NodeSubject(companyId, companyUserId, List.of());
        org.mockito.Mockito.lenient().doReturn(subject).when(acl).currentSubject();
        org.mockito.Mockito.lenient().doReturn(List.of()).when(acl)
                .documentChain(any(UUID.class), eq(companyId));
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("BE-31b: version list without READ -> 404 propagates")
    void whenVersionListWithoutGrant_then404() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(doc.getId(), companyId);
        doThrow(new TenantResourceNotFoundException("Resource not found")).when(permissionService)
                .require(any(NodeSubject.class), eq(ResourceType.DOCUMENT), eq(doc.getId()), any(),
                        eq(PermissionLevel.READ));

        assertThatThrownBy(() -> service.listVersions(doc.getId(),
                        org.springframework.data.domain.PageRequest.of(0, 20)))
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    @Test
    @DisplayName("RF14: DRAFT version list with inherited MANAGE remains hidden")
    void whenDraftVersionHasInheritedManage_thenNotFound() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(doc.getId(), companyId);
        doReturn(new br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission(
                PermissionLevel.MANAGE, true, UUID.randomUUID()))
                .when(permissionService).load(any(NodeSubject.class), eq(ResourceType.DOCUMENT),
                        eq(doc.getId()), any());

        assertThatThrownBy(() -> service.listVersions(doc.getId(),
                        org.springframework.data.domain.PageRequest.of(0, 20)))
                .isInstanceOf(br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException.class);
    }

    @Test
    @DisplayName("BE-31b: openContent without READ -> 404 propagates")
    void whenOpenContentWithoutGrant_then404() {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(doc.getId(), companyId);
        doThrow(new TenantResourceNotFoundException("Resource not found")).when(permissionService)
                .require(any(NodeSubject.class), eq(ResourceType.DOCUMENT), eq(doc.getId()), any(),
                        eq(PermissionLevel.READ));

        assertThatThrownBy(() -> service.openContent(doc.getId(), null))
                .isInstanceOf(TenantResourceNotFoundException.class);
    }
}
