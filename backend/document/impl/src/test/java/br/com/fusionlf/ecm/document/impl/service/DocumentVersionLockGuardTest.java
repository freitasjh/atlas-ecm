package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.DocumentDownloadAuditService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import br.com.fusionlf.ecm.document.api.exception.DocumentLockedException;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.document.api.port.MalwareScanner;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class DocumentVersionLockGuardTest {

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
    private AclGate aclGate;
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
    private final UUID documentId = UUID.randomUUID();
    private final UUID holderId = UUID.randomUUID();
    private final NodeSubject subject = new NodeSubject(companyId, companyUserId, List.of());

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, UUID.randomUUID(), companyUserId, List.of("COMPANY_MEMBER"));
        service = new DocumentVersionServiceImpl(documentRepository, versionRepository, contentRepository,
                storage, typeValidator, malwareScanner, publisher, rateLimiter, aclGate, acl, lockGuard, auditRecorder, downloadAudit, true);
        lenient().doReturn(subject).when(acl).currentSubject();
        lenient().doReturn(List.of()).when(acl).documentChain(any(UUID.class), eq(companyId));
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("any active lock blocks all six public version paths before storage or persistence")
    void whenActiveLock_thenAllSixPublicMethodsBlocked() {
        doThrow(new DocumentLockedException(holderId)).when(lockGuard).assertNotLocked(any(), eq(companyId));

        assertThatThrownBy(() -> service.createVersion(documentId, content(), "v.pdf", "application/pdf", "{}"))
                .isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> service.createVersion(documentId, content(), "v.pdf", "application/pdf",
                "{}", VersionKind.MINOR)).isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> service.createMetadataOnlyVersion(documentId, "{}"))
                .isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> service.createMetadataOnlyVersion(documentId, "{}", VersionKind.MINOR))
                .isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> service.restore(documentId, 1)).isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> service.restore(documentId, 1, VersionKind.MINOR))
                .isInstanceOf(DocumentLockedException.class);

        verify(lockGuard, atLeast(6)).assertNotLocked(eq(documentId), eq(companyId));
        verifyNoInteractions(storage, contentRepository, versionRepository);
        // COV-006 scenario 3: lock-blocked write persists nothing and records zero SUCCESS rows.
        verify(auditRecorder, org.mockito.Mockito.never())
                .record(any(br.com.fusionlf.ecm.audit.api.service.AuditEventDraft.class));
    }

    @Test
    @DisplayName("the holder is blocked too: 409 DOCUMENT_LOCKED carries only its own id")
    void whenHolderCreatesVersion_thenBlockedWithItsOwnId() {
        doThrow(new DocumentLockedException(companyUserId)).when(lockGuard).assertNotLocked(any(), eq(companyId));

        assertThatThrownBy(() -> service.createVersion(documentId, content(), "v.pdf", "application/pdf", "{}"))
                .isInstanceOfSatisfying(DocumentLockedException.class, error -> {
                    assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(((CodedException) error).code()).isEqualTo("DOCUMENT_LOCKED");
                    assertThat(((CodedException) error).extraBody())
                            .containsOnlyKeys("holderCompanyUserId")
                            .containsEntry("holderCompanyUserId", companyUserId);
                });
    }

    @Test
    @DisplayName("without a lock the C-06 behavior is unchanged")
    void whenNoLock_thenVersionCreatedAsBefore() throws Exception {
        DocumentEntity doc = DocumentFake.fakeEntity();
        doc.setId(documentId);
        String hash = DocumentFake.hash(7);
        DocumentVersionEntity saved = DocumentFake.fakeVersionEntity(documentId, 1, hash);
        doReturn(Optional.of(doc)).when(documentRepository).findActiveByIdAndCompany(documentId, companyId);
        doNothing().when(typeValidator).validate(any(), any(), any());
        doReturn(new ContentStorage.StoredContent(companyId + "/ab/" + hash, hash, 137L, "application/pdf"))
                .when(storage).store(any(), any(), any(), any());
        doReturn(false).when(contentRepository).storeReference(any(), anyString(), anyLong(), anyString(), anyString());
        doReturn(0).when(versionRepository).maxVersionNumber(documentId);
        doReturn(saved).when(versionRepository).save(any(DocumentVersionEntity.class));
        doReturn(doc).when(documentRepository).update(any(DocumentEntity.class));
        lenient().doReturn(new EffectivePermission(PermissionLevel.WRITE, false, null)).when(aclGate)
                .load(any(), any(), any(), any());

        DocumentVersion result = service.createVersion(documentId, content(), "v.pdf", "application/pdf", "{}");

        assertThat(result.getVersionNumber()).isEqualTo(1);
        verify(lockGuard, atLeast(1)).assertNotLocked(documentId, companyId);
        verify(storage).store(any(), any(), any(), any());
    }

    @Test
    @DisplayName("public version signatures are preserved and the check-in path stays internal")
    void whenSignaturesInspected_thenNoPublicSignatureRemoved() throws Exception {
        Set<String> signatures = Arrays.stream(DocumentVersionService.class.getDeclaredMethods())
                .map(DocumentVersionLockGuardTest::signature)
                .collect(Collectors.toSet());

        assertThat(signatures).containsExactlyInAnyOrder(
                signature(DocumentVersionService.class.getDeclaredMethod("createVersion", UUID.class,
                        InputStream.class, String.class, String.class, String.class)),
                signature(DocumentVersionService.class.getDeclaredMethod("createVersion", UUID.class,
                        InputStream.class, String.class, String.class, String.class, VersionKind.class)),
                signature(DocumentVersionService.class.getDeclaredMethod("createMetadataOnlyVersion",
                        UUID.class, String.class)),
                signature(DocumentVersionService.class.getDeclaredMethod("createMetadataOnlyVersion",
                        UUID.class, String.class, VersionKind.class)),
                signature(DocumentVersionService.class.getDeclaredMethod("listVersions", UUID.class,
                        org.springframework.data.domain.Pageable.class)),
                signature(DocumentVersionService.class.getDeclaredMethod("findVersion", UUID.class, int.class)),
                signature(DocumentVersionService.class.getDeclaredMethod("restore", UUID.class, int.class)),
                signature(DocumentVersionService.class.getDeclaredMethod("restore", UUID.class, int.class,
                        VersionKind.class)),
                signature(DocumentVersionService.class.getDeclaredMethod("openContent", UUID.class, Integer.class)),
                // Batch 7.1 (COV-008): audited-download proof on the port.
                signature(DocumentVersionService.class.getDeclaredMethod("recordDownload", UUID.class, int.class)));

        assertThat(signatures).noneMatch(value -> value.startsWith("createVersionForCheckIn"));
        assertThat(DocumentVersionServiceImpl.class.getDeclaredMethod("createVersionForCheckIn", UUID.class,
                InputStream.class, String.class, String.class, String.class, VersionKind.class))
                .isNotNull();
    }

    private static String signature(Method method) {
        return method.getName() + Arrays.toString(method.getParameterTypes());
    }

    private static InputStream content() {
        return new ByteArrayInputStream(DocumentFake.pdfBytes());
    }
}
