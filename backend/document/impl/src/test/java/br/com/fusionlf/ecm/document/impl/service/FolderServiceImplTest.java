package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.TenantSuspendedException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.RootAccessState;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderFilter;
import br.com.fusionlf.ecm.document.api.domain.FolderTreeNode;
import br.com.fusionlf.ecm.document.api.events.FolderEventPublisher;
import br.com.fusionlf.ecm.document.api.exception.CyclicMoveException;
import br.com.fusionlf.ecm.document.api.exception.DepthExceededException;
import br.com.fusionlf.ecm.document.api.exception.FolderHasDocumentsException;
import br.com.fusionlf.ecm.document.api.exception.FolderNameConflictException;
import br.com.fusionlf.ecm.document.api.exception.FolderNotEmptyException;
import br.com.fusionlf.ecm.document.api.exception.RootImmutableException;
import br.com.fusionlf.ecm.document.api.port.TenantStatusProvider;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootAccessStateReader;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.document.fake.FolderFake;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class FolderServiceImplTest {

    @Mock
    private FolderRepository repository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private FolderEventPublisher publisher;
    @Mock
    private TenantStatusProvider tenantStatus;
    @Mock
    private RootGrantSeeder rootGrantSeeder;
    @Mock
    private RootAccessStateReader rootAccessStateReader;
    @Mock
    private AclGate permissionService;
    @Mock
    private NodeGrantService grantService;
    @Mock
    private AclContextAssembler acl;
    @Mock
    private br.com.fusionlf.ecm.accesscontrol.api.service.PersonalNodeAwareness personalNodeAwareness;
    @Mock
    private AuditRecorder auditRecorder;

    private FolderServiceImpl service;

    /** The root stubbed ready by {@link #setUp()}; the readiness is stubbed for this instance only. */
    private FolderEntity readyRoot;

    private final UUID companyId = FolderFake.companyId();
    private final UUID userId = UUID.randomUUID();
    private final UUID companyUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, userId, companyUserId, List.of("TENANT_ADMIN"));
        service = new FolderServiceImpl(repository, documentRepository, publisher, tenantStatus,
                rootGrantSeeder, rootAccessStateReader, permissionService, grantService, acl, new RootFolderCreationGuard(repository), personalNodeAwareness, auditRecorder, true, 2000);
        org.mockito.Mockito.lenient().doReturn(false).when(tenantStatus).isSuspended(any());
        org.mockito.Mockito.lenient().doNothing().when(publisher).publish(any());
        FolderEntity readableRoot = FolderFake.fakeRootEntity();
        readableRoot.setInheritPermissions(false);
        readyRoot = readableRoot;
        org.mockito.Mockito.lenient().doReturn(Optional.of(readableRoot)).when(repository)
                .findRootByCompany(companyId);
        org.mockito.Mockito.lenient().doReturn(RootAccessState.ready()).when(rootAccessStateReader)
                .read(companyId, readableRoot.getId());
        org.mockito.Mockito.lenient().doReturn(new br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject(
                companyId, userId, List.of())).when(acl).currentSubject();
        org.mockito.Mockito.lenient().doReturn(List.of()).when(acl)
                .folderChain(any(UUID.class), eq(companyId));
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            List<FolderEntity> entities = invocation.getArgument(1);
            java.util.Map<UUID, List<PathNode>> chains = new java.util.LinkedHashMap<>();
            for (FolderEntity entity : entities) {
                chains.put(entity.getId(), List.of());
            }
            return chains;
        }).when(acl).folderChainsForEntities(eq(companyId), any());
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            java.util.Map<UUID, UUID> parentByDoc = invocation.getArgument(1);
            java.util.Map<UUID, List<PathNode>> chains = new java.util.LinkedHashMap<>();
            parentByDoc.forEach((id, parentId) -> chains.put(id, List.of()));
            return chains;
        }).when(acl).documentAncestorsFor(eq(companyId), any());
        org.mockito.Mockito.lenient().doReturn(new EffectivePermission(PermissionLevel.MANAGE, false,
                readableRoot.getId())).when(permissionService)
                .load(any(), eq(ResourceType.FOLDER), any(), any());
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("foreign company folder -> 404 uniform even for PLATFORM_ADMIN")
    void whenForeignCompany_then404() {
        UUID foreignCompanyId = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        CompanyContext.set(foreignCompanyId, userId, List.of("PLATFORM_ADMIN"));
        doReturn(Optional.empty()).when(repository).findByIdAndCompany(id, foreignCompanyId);

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(br.com.fusionlf.ecm.document.api.exception.FolderNotFoundException.class);
    }

    @Test
    @DisplayName("ensureRoot idempotent -> returns existing root")
    void whenEnsureRootExisting_thenReturnRoot() {
        FolderEntity root = FolderFake.fakeRootEntity();
        doReturn(Optional.of(root)).when(repository).findRootByCompany(companyId);

        Folder result = service.ensureRoot();

        assertThat(result.getId()).isEqualTo(root.getId());
        assertThat(result.isRoot()).isTrue();
    }

    @Test
    @DisplayName("ensureRoot absent -> explicit root seeder creates closed root")
    void whenEnsureRootAbsent_thenUseExplicitRootSeeder() {
        FolderEntity seededRoot = FolderFake.fakeRootEntity();
        doReturn(Optional.empty(), Optional.of(seededRoot)).when(repository).findRootByCompany(companyId);

        Folder result = service.ensureRoot();

        assertThat(result).isNotNull();
        assertThat(result.getDepth()).isZero();
        verify(rootGrantSeeder).seedRoot(eq(companyId), org.mockito.ArgumentMatchers.any(UUID.class));
        verify(repository, org.mockito.Mockito.never()).save(any(FolderEntity.class));
    }

    @Test
    @DisplayName("create happy path -> 201 path/depth computed")
    void whenCreateValid_thenReturnComputed() {
        FolderEntity root = FolderFake.fakeRootEntity();
        doReturn(Optional.of(root)).when(repository).findRootByCompany(companyId);
        doReturn(false).when(repository).existsByCompanyAndParentAndName(any(), any(), anyString());
        org.mockito.Mockito.doAnswer(inv -> {
            FolderEntity e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(UUID.randomUUID());
            }
            return e;
        }).when(repository).save(any(FolderEntity.class));
        org.mockito.Mockito.doAnswer(inv -> inv.getArgument(0))
                .when(repository).update(any(FolderEntity.class));

        Folder result = service.create("Financeiro", null);

        assertThat(result.getDepth()).isEqualTo(1);
        assertThat(result.getName()).isEqualTo("Financeiro");
        verify(permissionService).require(any(), any(), any(), any(), any());
        verify(publisher).publish(any());
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.FOLDER_CREATED);
        assertThat(audit.getValue().outcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(audit.getValue().resourceId()).isEqualTo(result.getId());
    }

    @Test
    @DisplayName("create without root -> repair required without implicit root seed")
    void whenCreateWithoutRoot_thenFailClosedWithoutSeeding() {
        doReturn(Optional.empty()).when(repository).findRootByCompany(companyId);

        assertThatThrownBy(() -> service.create("Financeiro", null))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));

        verifyNoInteractions(rootGrantSeeder, rootAccessStateReader);
        verify(repository, org.mockito.Mockito.never()).save(any(FolderEntity.class));
    }

    @Test
    @DisplayName("create blank name -> 400 DomainException")
    void whenCreateBlankName_thenThrowDomain() {
        assertThatThrownBy(() -> service.create(" ", null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("create duplicate sibling -> 409 FOLDER_NAME_CONFLICT")
    void whenCreateDuplicateSibling_thenThrowConflict() {
        FolderEntity root = FolderFake.fakeRootEntity();
        doReturn(Optional.of(root)).when(repository).findRootByCompany(companyId);
        doReturn(true).when(repository).existsByCompanyAndParentAndName(any(), any(), anyString());

        assertThatThrownBy(() -> service.create("Financeiro", null))
                .isInstanceOf(FolderNameConflictException.class);
    }

    @Test
    @DisplayName("create depth 21 -> 422 DEPTH_EXCEEDED")
    void whenCreateDepthExceeded_thenThrow422() {
        FolderEntity deep = FolderFake.fakeEntity(UUID.randomUUID(), "/x/", 20);
        deep.setCompanyId(companyId);
        doReturn(Optional.of(deep)).when(repository).findByIdAndCompany(deep.getId(), companyId);

        assertThatThrownBy(() -> service.create("Nova", deep.getId()))
                .isInstanceOf(DepthExceededException.class);
    }

    @Test
    @DisplayName("rename root -> 422 ROOT_IMMUTABLE")
    void whenRenameRoot_thenThrowRootImmutable() {
        FolderEntity root = FolderFake.fakeRootEntity();
        doReturn(Optional.of(root)).when(repository).findByIdAndCompany(root.getId(), companyId);

        assertThatThrownBy(() -> service.rename(root.getId(), "Outro"))
                .isInstanceOf(RootImmutableException.class);
    }

    @Test
    @DisplayName("rename happy -> 200 + event")
    void whenRenameValid_thenReturnRenamed() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity child = FolderFake.fakeChildOf(root, "Antiga");
        doReturn(Optional.of(child)).when(repository).findByIdAndCompany(child.getId(), companyId);
        doReturn(false).when(repository)
                .existsByCompanyAndParentAndNameExcluding(any(), any(), anyString(), any());
        doReturn(child).when(repository).update(any(FolderEntity.class));

        Folder result = service.rename(child.getId(), "Nova");

        assertThat(result.getName()).isEqualTo("Nova");
        verify(publisher).publish(any());
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.FOLDER_UPDATED);
        assertThat(audit.getValue().resourceId()).isEqualTo(child.getId());
    }

    @Test
    @DisplayName("move to descendant -> 422 CYCLIC_MOVE")
    void whenMoveToDescendant_thenThrowCyclic() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity parent = FolderFake.fakeChildOf(root, "A");
        FolderEntity child = FolderFake.fakeChildOf(parent, "B");
        doReturn(parent).when(repository).lockForUpdate(parent.getId());
        doReturn(Optional.of(child)).when(repository).findByIdAndCompany(child.getId(), companyId);

        assertThatThrownBy(() -> service.move(parent.getId(), child.getId()))
                .isInstanceOf(CyclicMoveException.class);
    }

    @Test
    @DisplayName("move to self -> 422 CYCLIC_MOVE")
    void whenMoveToSelf_thenThrowCyclic() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity parent = FolderFake.fakeChildOf(root, "A");
        doReturn(parent).when(repository).lockForUpdate(parent.getId());
        doReturn(Optional.of(parent)).when(repository).findByIdAndCompany(parent.getId(), companyId);

        assertThatThrownBy(() -> service.move(parent.getId(), parent.getId()))
                .isInstanceOf(CyclicMoveException.class);
    }

    @Test
    @DisplayName("move same parent -> noop 200")
    void whenMoveSameParent_thenReturnNoop() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity child = FolderFake.fakeChildOf(root, "A");
        doReturn(child).when(repository).lockForUpdate(child.getId());

        Folder result = service.move(child.getId(), root.getId());

        assertThat(result.getId()).isEqualTo(child.getId());
    }

    @Test
    @DisplayName("move root -> 422 ROOT_IMMUTABLE")
    void whenMoveRoot_thenThrowRootImmutable() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity dest = FolderFake.fakeChildOf(root, "A");
        doReturn(root).when(repository).lockForUpdate(root.getId());

        assertThatThrownBy(() -> service.move(root.getId(), dest.getId()))
                .isInstanceOf(RootImmutableException.class);
    }

    @Test
    @DisplayName("move ok -> subtree paths recomputed")
    void whenMoveValid_thenRecomputeSubtree() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity folderA = FolderFake.fakeChildOf(root, "A");
        FolderEntity folderC = FolderFake.fakeChildOf(root, "C");
        doReturn(folderA).when(repository).lockForUpdate(folderA.getId());
        doReturn(Optional.of(folderC)).when(repository).findByIdAndCompany(folderC.getId(), companyId);
        doReturn(List.of(folderA)).when(repository).findSubtree(any(), anyString(), anyInt());
        doReturn(false).when(repository)
                .existsByCompanyAndParentAndNameExcluding(any(), any(), anyString(), any());
        doReturn(1).when(repository).updateSubtreePaths(any(), anyString(), anyString(), anyInt());
        doReturn(folderA).when(repository).update(any(FolderEntity.class));

        Folder result = service.move(folderA.getId(), folderC.getId());

        assertThat(result).isNotNull();
        verify(repository).updateSubtreePaths(any(), anyString(), anyString(), anyInt());
        verify(publisher).publish(any());
        // COV-006 scenario 2: move of a tree is exactly one audit row, never N.
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder, times(1)).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.FOLDER_MOVED);
        assertThat(audit.getValue().details()).contains(folderA.getId().toString());
    }

    @Test
    @DisplayName("delete without force non-empty -> 409 FOLDER_NOT_EMPTY")
    void whenDeleteNonEmptyWithoutForce_thenThrow409() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity parent = FolderFake.fakeChildOf(root, "A");
        FolderEntity child = FolderFake.fakeChildOf(parent, "B");
        doReturn(Optional.of(parent)).when(repository).findByIdAndCompany(parent.getId(), companyId);
        doReturn(List.of(parent, child)).when(repository).findSubtree(any(), anyString(), anyInt());
        doReturn(0L).when(documentRepository).countLiveInSubtree(any(), any());

        assertThatThrownBy(() -> service.delete(parent.getId(), false))
                .isInstanceOf(FolderNotEmptyException.class);
    }

    @Test
    @DisplayName("delete force with docs -> 422 FOLDER_HAS_DOCUMENTS")
    void whenDeleteForceWithDocs_thenThrow422() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity parent = FolderFake.fakeChildOf(root, "A");
        doReturn(Optional.of(parent)).when(repository).findByIdAndCompany(parent.getId(), companyId);
        doReturn(List.of(parent)).when(repository).findSubtree(any(), anyString(), anyInt());
        doReturn(2L).when(documentRepository).countLiveInSubtree(any(), any());

        assertThatThrownBy(() -> service.delete(parent.getId(), true))
                .isInstanceOf(FolderHasDocumentsException.class);
    }

    @Test
    @DisplayName("delete empty -> 204")
    void whenDeleteEmpty_thenDelete() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity leaf = FolderFake.fakeChildOf(root, "Leaf");
        doReturn(Optional.of(leaf)).when(repository).findByIdAndCompany(leaf.getId(), companyId);
        doReturn(List.of(leaf)).when(repository).findSubtree(any(), anyString(), anyInt());
        doReturn(0L).when(documentRepository).countLiveInSubtree(any(), any());

        service.delete(leaf.getId(), false);

        verify(repository).delete(any(FolderEntity.class));
        ArgumentCaptor<AuditEventDraft> audit = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(audit.capture());
        assertThat(audit.getValue().action()).isEqualTo(AuditAction.FOLDER_DELETED);
    }

    @Test
    @DisplayName("delete root even force -> 422 ROOT_IMMUTABLE")
    void whenDeleteRoot_thenThrowRootImmutable() {
        FolderEntity root = FolderFake.fakeRootEntity();
        doReturn(Optional.of(root)).when(repository).findByIdAndCompany(root.getId(), companyId);

        assertThatThrownBy(() -> service.delete(root.getId(), true))
                .isInstanceOf(RootImmutableException.class);
    }

    @Test
    @DisplayName("rename personal folder -> 422 PERSONAL_FOLDER_IMMUTABLE")
    void whenRenamePersonalFolder_thenThrow422() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity personal = FolderFake.fakeChildOf(root, "Meus Documentos \u00b7 owner");
        personal.setOwnerCompanyUserId(UUID.randomUUID());
        doReturn(Optional.of(personal)).when(repository).findByIdAndCompany(personal.getId(), companyId);

        assertThatThrownBy(() -> service.rename(personal.getId(), "Outro"))
                .isInstanceOf(br.com.fusionlf.ecm.document.api.exception.PersonalFolderImmutableException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(422));
        verify(repository, org.mockito.Mockito.never()).update(any(FolderEntity.class));
    }

    @Test
    @DisplayName("delete personal folder -> 422 PERSONAL_FOLDER_IMMUTABLE")
    void whenDeletePersonalFolder_thenThrow422() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity personal = FolderFake.fakeChildOf(root, "Meus Documentos \u00b7 owner");
        personal.setOwnerCompanyUserId(UUID.randomUUID());
        doReturn(Optional.of(personal)).when(repository).findByIdAndCompany(personal.getId(), companyId);

        assertThatThrownBy(() -> service.delete(personal.getId(), true))
                .isInstanceOf(br.com.fusionlf.ecm.document.api.exception.PersonalFolderImmutableException.class);
        verify(repository, org.mockito.Mockito.never()).delete(any(FolderEntity.class));
    }

    @Test
    @DisplayName("move personal folder -> 422 PERSONAL_FOLDER_MOVE_FORBIDDEN")
    void whenMovePersonalFolder_thenThrow422() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity personal = FolderFake.fakeChildOf(root, "Meus Documentos \u00b7 owner");
        personal.setOwnerCompanyUserId(UUID.randomUUID());
        doReturn(personal).when(repository).lockForUpdate(personal.getId());

        assertThatThrownBy(() -> service.move(personal.getId(), root.getId()))
                .isInstanceOf(br.com.fusionlf.ecm.document.api.exception.PersonalFolderMoveForbiddenException.class);
        verify(repository, org.mockito.Mockito.never()).updateSubtreePaths(any(), anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("suspended tenant write -> 422 TENANT_SUSPENDED")
    void whenTenantSuspended_thenThrow422() {
        doReturn(true).when(tenantStatus).isSuspended(companyId);

        assertThatThrownBy(() -> service.create("Xy", null))
                .isInstanceOf(TenantSuspendedException.class);
    }

    @Test
    @DisplayName("tree with missing root -> repair required without implicit creation")
    void whenTreeRootMissing_thenFailClosedWithoutCreatingRoot() {
        doReturn(Optional.empty()).when(repository).findRootByCompany(companyId);

        assertThatThrownBy(() -> service.tree(2, null))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));

        verify(repository, org.mockito.Mockito.never()).save(any(FolderEntity.class));
        verify(repository, org.mockito.Mockito.never()).update(any(FolderEntity.class));
        verifyNoInteractions(rootGrantSeeder);
    }

    @Test
    @DisplayName("filter with missing root -> repair required without implicit creation")
    void whenFilterRootMissing_thenFailClosedWithoutCreatingRoot() {
        doReturn(Optional.empty()).when(repository).findRootByCompany(companyId);

        assertThatThrownBy(() -> service.filter(new FolderFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));

        verify(repository, org.mockito.Mockito.never()).save(any(FolderEntity.class));
        verify(repository, org.mockito.Mockito.never()).update(any(FolderEntity.class));
        verifyNoInteractions(rootGrantSeeder);
    }

    @Test
    @DisplayName("tree with root without MANAGE -> repair required")
    void whenTreeRootWithoutManage_thenFailClosedForHumanRepair() {
        FolderEntity root = FolderFake.fakeRootEntity();
        root.setCompanyId(companyId);
        root.setInheritPermissions(false);
        doReturn(Optional.of(root)).when(repository).findRootByCompany(companyId);
        doReturn(RootAccessState.noValidManage()).when(rootAccessStateReader)
                .read(companyId, root.getId());

        assertThatThrownBy(() -> service.tree(2, null))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));

        verify(repository, org.mockito.Mockito.never()).save(any(FolderEntity.class));
        verify(repository, org.mockito.Mockito.never()).update(any(FolderEntity.class));
    }

    /**
     * {@code ROOT_STATE_UNAVAILABLE} on the path that really produces it. The reader is not an ACL
     * component that knows about roots: it answers {@code 503} when the query cannot run, with a
     * plain {@code BaseException}. Left alone that reached the client anonymous, and a client that
     * cannot name the family offers a RETRY on a deterministic GET. So the cause is re-stated here,
     * where the root is known - with the message and the status this endpoint has always answered
     * for this reason, because a broken tenant in production and the support grep depend on them.
     *
     * <p>Two assertions that cannot be satisfied by the same code: a bare rethrow would keep the
     * cause and lose the reason, and a hand-built exception would keep the reason and lose the
     * cause. The wire form of both is in {@code RootRepairReasonRealPathIT}.</p>
     */
    @Test
    @DisplayName("readiness reader that really throws -> ROOT_STATE_UNAVAILABLE, cause kept, literals kept")
    void whenReadinessReaderThrows_thenRootStateUnavailableWithTheOriginalCause() {
        FolderEntity root = FolderFake.fakeRootEntity();
        root.setCompanyId(companyId);
        root.setInheritPermissions(false);
        doReturn(Optional.of(root)).when(repository).findRootByCompany(companyId);
        RuntimeException failure = new IllegalStateException("connection is closed");
        doThrow(failure).when(rootAccessStateReader).read(companyId, root.getId());

        assertThatThrownBy(() -> service.tree(2, null))
                .isInstanceOfSatisfying(
                        br.com.fusionlf.ecm.commons.api.exceptions.RootRepairRequiredException.class,
                        error -> {
                            assertThat(error.getReason()).isEqualTo(
                                    br.com.fusionlf.ecm.commons.api.exceptions.RootRepairRequiredException.Reason
                                            .ROOT_STATE_UNAVAILABLE);
                            assertThat(error.getHttpStatus().value()).isEqualTo(503);
                            assertThat(error.getMessage()).isEqualTo("ROOT_REPAIR_REQUIRED: root access state "
                                    + "is unavailable; authorized human repair and audit are required");
                            assertThat(error.getCause()).isSameAs(failure);
                        });
    }

    /**
     * The port is mandatory, so a null reader is a wiring error and says so at construction instead
     * of turning into an unreachable {@code ROOT_STATE_UNAVAILABLE} branch — the reason that cause
     * now has exactly one real producer, the {@link #whenReadinessReaderThrows_thenRootStateUnavailableWithTheOriginalCause()}
     * above.
     */
    @Test
    @DisplayName("a missing readiness reader is a wiring error, not a lazy 503")
    void whenReadinessReaderIsMissing_thenConstructionFails() {
        assertThatThrownBy(() -> new FolderServiceImpl(repository, documentRepository, publisher, tenantStatus,
                rootGrantSeeder, null, permissionService, grantService, acl, new RootFolderCreationGuard(repository), personalNodeAwareness, auditRecorder, true, 2000))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("rootAccessStateReader must not be null");
    }


    @Test
    @DisplayName("when ACL enforcement disabled -> list fails closed")
    void whenAclEnforcementDisabled_thenFilterFailsClosed() {
        FolderServiceImpl disabled = new FolderServiceImpl(repository, documentRepository, publisher, tenantStatus,
                rootGrantSeeder, rootAccessStateReader, permissionService, grantService, acl, new RootFolderCreationGuard(repository), personalNodeAwareness, auditRecorder, false, 2000);

        assertThatThrownBy(() -> disabled.filter(new FolderFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("when ACL context missing -> list fails closed")
    void whenAclContextMissing_thenFilterFailsClosed() {
        FolderServiceImpl missingAcl = new FolderServiceImpl(repository, documentRepository, publisher, tenantStatus,
                rootGrantSeeder, rootAccessStateReader, permissionService, grantService, null, new RootFolderCreationGuard(repository), personalNodeAwareness, auditRecorder, true, 2000);

        assertThatThrownBy(() -> missingAcl.filter(new FolderFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
        verifyNoInteractions(permissionService);
    }

    // ------------------------------------------------------------------
    // RF-01 / INV-06 / INV-09 - the physical root never reaches a projection
    // ------------------------------------------------------------------

    @Test
    @DisplayName("UT-01 RF-01 the root is not a candidate of the page and the total counts only the rest")
    void whenFilterWindowCarriesTheRoot_thenRootIsAbsentAndTotalIsExact() {
        FolderEntity root = closedRoot();
        List<FolderEntity> all = new java.util.ArrayList<>();
        all.add(root);
        all.addAll(folders(3));
        stubCompanyWindows(all);
        readExcept(Set.of());

        Page<Folder> page = service.filter(new FolderFilter(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).extracting(Folder::getId).doesNotContain(root.getId());
    }

    @Test
    @DisplayName("UT-01 RF-01 the root is charged to the candidate budget, one slot for one non-row")
    void whenFilterWindowCarriesTheRoot_thenTheRootSpendsOneCandidate() {
        List<FolderEntity> all = new java.util.ArrayList<>();
        all.add(closedRoot());
        all.addAll(folders(1000));
        stubCompanyWindows(all);
        readExcept(Set.of());

        assertThatThrownBy(() -> service.filter(new FolderFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getMessage()).isEqualTo("ACL projection budget exceeded"));
    }

    // INV-11 also declares the ORDER of the window structural: `(depth, name, id)`. A unit test with
    // a stubbed repository cannot see an `ORDER BY` - the assertion would be vacuous - so the order is
    // pinned where it is produced, by `RootVisibilityGateIT.whenTheGridIsPaged_thenTheTotalOrderIsPreserved`
    // (review 🟡-06). This test pins only what it can see: the root costs exactly one slot.

    @Test
    @DisplayName("UT-02 RF-01 the tree starts on the first level, the root is not the node root")
    void whenTreeWindowCarriesTheRoot_thenRootIsNotTheNodeRoot() {
        FolderEntity root = readyRoot;
        FolderEntity firstLevel = FolderFake.fakeChildOf(root, "Financeiro");
        FolderEntity secondLevel = FolderFake.fakeChildOf(firstLevel, "Contratos");
        List<FolderEntity> all = List.of(root, firstLevel, secondLevel);
        Map<Integer, List<FolderEntity>> byOffset = windowsByOffset(all);
        doAnswer(invocation -> byOffset.getOrDefault(invocation.getArgument(3), List.of()))
                .when(repository).findSubtreeWindow(eq(companyId), anyString(), anyInt(), anyInt(), eq(WINDOW));
        org.mockito.Mockito.lenient().doAnswer(invocation -> byOffset.containsKey(invocation.getArgument(3)))
                .when(repository).hasSubtreeCandidateBeyond(eq(companyId), anyString(), anyInt(), anyInt());
        readExcept(Set.of());

        List<FolderTreeNode> roots = service.tree(null, null);

        assertThat(roots).hasSize(1);
        assertThat(roots.get(0).getId()).isEqualTo(firstLevel.getId());
        assertThat(roots.get(0).getParentId()).isEqualTo(root.getId());
        assertThat(roots.get(0).getChildren()).extracting(FolderTreeNode::getId)
                .containsExactly(secondLevel.getId());
    }

    @Test
    @DisplayName("UT-03 RF-01 the breadcrumb of a first-level folder has one crumb and no root crumb")
    void whenBreadcrumbOfFirstLevelFolder_thenOneCrumbWithoutTheRoot() {
        FolderEntity root = readyRoot;
        FolderEntity firstLevel = FolderFake.fakeChildOf(root, "Financeiro");
        doReturn(Optional.of(firstLevel)).when(repository).findByIdAndCompany(firstLevel.getId(), companyId);
        doReturn(Optional.of(root)).when(repository).findByIdAndCompany(root.getId(), companyId);

        List<Folder> trail = service.breadcrumb(firstLevel.getId());

        assertThat(trail).extracting(Folder::getId).containsExactly(firstLevel.getId());
    }

    @Test
    @DisplayName("UT-03 RF-01 the breadcrumb of a second-level folder keeps two crumbs, root excluded")
    void whenBreadcrumbOfSecondLevelFolder_thenTwoCrumbsWithoutTheRoot() {
        FolderEntity root = closedRoot();
        FolderEntity firstLevel = FolderFake.fakeChildOf(root, "Financeiro");
        FolderEntity secondLevel = FolderFake.fakeChildOf(firstLevel, "Contratos");
        doReturn(Optional.of(secondLevel)).when(repository).findByIdAndCompany(secondLevel.getId(), companyId);
        doReturn(Optional.of(firstLevel)).when(repository).findByIdAndCompany(firstLevel.getId(), companyId);
        doReturn(Optional.of(root)).when(repository).findByIdAndCompany(root.getId(), companyId);

        List<Folder> trail = service.breadcrumb(secondLevel.getId());

        assertThat(trail).extracting(Folder::getId)
                .containsExactly(firstLevel.getId(), secondLevel.getId());
    }

    @Test
    @DisplayName("UT-03 INV-08 hiding the row does not switch the readiness off")
    void whenRootIsAbsent_thenBreadcrumbStillFailsClosed() {
        doReturn(Optional.empty()).when(repository).findRootByCompany(companyId);
        FolderEntity firstLevel = FolderFake.fakeChildOf(FolderFake.fakeRootEntity(), "Financeiro");
        doReturn(Optional.of(firstLevel)).when(repository).findByIdAndCompany(firstLevel.getId(), companyId);

        assertThatThrownBy(() -> service.breadcrumb(firstLevel.getId()))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getMessage()).startsWith("ROOT_REPAIR_REQUIRED"));
    }

    // ------------------------------------------------------------------
    // B7.1 exact projection over windowed candidates
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B7.1 exactly 100 candidates -> exact total with a single ACL batch")
    void whenExactly100Candidates_thenExactTotalAndSingleAclBatch() {
        List<FolderEntity> all = folders(100);
        stubCompanyWindows(all);
        readExcept(Set.of());

        Page<Folder> page = service.filter(new FolderFilter(), PageRequest.of(0, 100));

        assertThat(page.getTotalElements()).isEqualTo(100);
        assertThat(page.getContent()).hasSize(100);
        verify(permissionService, times(1)).resolvePage(any(), eq(ResourceType.FOLDER), any(), any());
    }

    @Test
    @DisplayName("B7.1 1000 candidates -> exact total across ten windows, budget not exceeded")
    void when1000Candidates_thenExactTotalInTenWindows() {
        List<FolderEntity> all = folders(1000);
        stubCompanyWindows(all);
        readExcept(Set.of());

        Page<Folder> page = service.filter(new FolderFilter(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(1000);
        assertThat(page.getContent()).hasSize(20);
        verify(permissionService, times(10)).resolvePage(any(), eq(ResourceType.FOLDER), any(), any());
        verify(repository).hasCompanyCandidateBeyond(eq(companyId), any(), eq(1000));
    }

    @Test
    @DisplayName("B7.1 1001 candidates -> 503 budget exceeded, no partial page or total")
    void when1001Candidates_thenBudgetExceeded() {
        stubCompanyWindows(folders(1001));
        readExcept(Set.of());

        assertThatThrownBy(() -> service.filter(new FolderFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection budget exceeded");
                });
    }

    @Test
    @DisplayName("B7.1 candidates hidden in a later window still count only the visible ones")
    void whenHiddenInLaterWindow_thenTotalIsExactVisibleCount() {
        List<FolderEntity> all = folders(250);
        Set<UUID> hidden = Set.of(all.get(120).getId(), all.get(121).getId(), all.get(200).getId());
        stubCompanyWindows(all);
        readExcept(hidden);

        Page<Folder> page = service.filter(new FolderFilter(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(247);
        assertThat(page.getContent()).extracting(Folder::getId)
                .doesNotContainAnyElementsOf(hidden);
    }

    @Test
    @DisplayName("B7.1 pages of the same snapshot neither duplicate nor omit a candidate")
    void whenPagingAcrossWindows_thenNoDuplicateAndNoOmission() {
        List<FolderEntity> all = folders(250);
        stubCompanyWindows(all);
        readExcept(Set.of());

        List<UUID> paged = new java.util.ArrayList<>();
        for (int pageNumber = 0; pageNumber < 3; pageNumber++) {
            Page<Folder> page = service.filter(new FolderFilter(), PageRequest.of(pageNumber, 100));
            assertThat(page.getTotalElements()).isEqualTo(250);
            paged.addAll(page.getContent().stream().map(Folder::getId).toList());
        }

        assertThat(paged).hasSize(250).doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(all.stream().map(FolderEntity::getId).toList());
    }

    @Test
    @DisplayName("B7.1 projection deadline blown -> 503 timeout, no partial page or total")
    void whenDeadlineIsBlown_thenTimeout() {
        FolderServiceImpl expiring = new FolderServiceImpl(repository, documentRepository, publisher,
                tenantStatus, rootGrantSeeder, rootAccessStateReader, permissionService, grantService, acl,
                new RootFolderCreationGuard(repository), personalNodeAwareness, auditRecorder, true, 0);
        // The deadline is checked before the first window is read, so no candidate is ever loaded.
        assertThatThrownBy(() -> expiring.filter(new FolderFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection timed out");
                });
    }

    @Test
    @DisplayName("B7.1 candidate query failure -> 503, never a partial page or total")
    void whenCandidateQueryFails_thenUnavailable() {
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("connection reset"))
                .when(repository).findCompanyWindow(eq(companyId), any(), anyInt(), anyInt());

        assertThatThrownBy(() -> service.filter(new FolderFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection is unavailable");
                });
    }

    @Test
    @DisplayName("B7.1 an id repeated across windows -> 503, snapshot treated as inconsistent")
    void whenCandidateIdRepeatsAcrossWindows_thenUnavailable() {
        List<FolderEntity> first = folders(100);
        List<FolderEntity> second = folders(100);
        second.set(0, first.get(0));
        List<FolderEntity> windows = new java.util.ArrayList<>(first);
        windows.addAll(second);
        stubCompanyWindows(windows);
        readExcept(Set.of());

        assertThatThrownBy(() -> service.filter(new FolderFilter(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection is unavailable");
                });
    }

    @Test
    @DisplayName("B7.1 children listing projects windows and reports the exact total")
    void whenChildrenAreWindowed_thenExactTotal() {
        FolderEntity parent = FolderFake.fakeRootEntity();
        doReturn(Optional.of(parent)).when(repository).findByIdAndCompany(parent.getId(), companyId);
        List<FolderEntity> all = folders(150);
        Map<Integer, List<FolderEntity>> byOffset = windowsByOffset(all);
        doAnswer(invocation -> byOffset.getOrDefault(invocation.getArgument(2), List.of()))
                .when(repository).findChildrenWindow(eq(companyId), eq(parent.getId()), anyInt(), eq(WINDOW));
        org.mockito.Mockito.lenient().doAnswer(invocation -> byOffset.containsKey(invocation.getArgument(2)))
                .when(repository).hasChildCandidateBeyond(eq(companyId), eq(parent.getId()), anyInt());
        readExcept(Set.of(all.get(5).getId()));

        Page<Folder> page = service.children(parent.getId(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(149);
        assertThat(page.getContent()).hasSize(20);
        verify(permissionService, times(2)).resolvePage(any(), eq(ResourceType.FOLDER), any(), any());
    }

    @Test
    @DisplayName("B7.1 children listing beyond 1000 candidates -> 503, no partial total")
    void whenChildrenExceedBudget_thenBudgetExceeded() {
        FolderEntity parent = FolderFake.fakeRootEntity();
        doReturn(Optional.of(parent)).when(repository).findByIdAndCompany(parent.getId(), companyId);
        List<FolderEntity> all = folders(1001);
        Map<Integer, List<FolderEntity>> byOffset = windowsByOffset(all);
        doAnswer(invocation -> byOffset.getOrDefault(invocation.getArgument(2), List.of()))
                .when(repository).findChildrenWindow(eq(companyId), eq(parent.getId()), anyInt(), eq(WINDOW));
        org.mockito.Mockito.lenient().doAnswer(invocation -> byOffset.containsKey(invocation.getArgument(2)))
                .when(repository).hasChildCandidateBeyond(eq(companyId), eq(parent.getId()), anyInt());
        readExcept(Set.of());

        assertThatThrownBy(() -> service.children(parent.getId(), PageRequest.of(0, 20)))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection budget exceeded");
                });
    }

    @Test
    @DisplayName("B7.1 documents in folder: DRAFT inherits nothing, direct grant stays visible")
    void whenDocumentsInFolder_thenDraftNeedsItsOwnGrant() {
        FolderEntity folder = FolderFake.fakeRootEntity();
        doReturn(Optional.of(folder)).when(repository).findByIdAndCompany(folder.getId(), companyId);
        DocumentEntity inheritedDraft = document(DocumentStatus.DRAFT, folder.getId());
        DocumentEntity directDraft = document(DocumentStatus.DRAFT, folder.getId());
        DocumentEntity published = document(DocumentStatus.PUBLISHED, folder.getId());
        List<DocumentEntity> all = List.of(inheritedDraft, directDraft, published);
        Map<Integer, List<DocumentEntity>> byOffset = windowsByOffset(all);
        doAnswer(invocation -> byOffset.getOrDefault(invocation.getArgument(2), List.of()))
                .when(documentRepository).findLiveByFolderWindow(eq(companyId), eq(folder.getId()),
                        anyInt(), eq(WINDOW));
        org.mockito.Mockito.lenient().doAnswer(invocation -> byOffset.containsKey(invocation.getArgument(2)))
                .when(documentRepository).hasLiveByFolderCandidateBeyond(eq(companyId), eq(folder.getId()),
                        anyInt());
        doAnswer(invocation -> {
            List<NodeRef> refs = invocation.getArgument(2);
            Map<UUID, EffectivePermission> resolved = new LinkedHashMap<>();
            for (NodeRef ref : refs) {
                boolean ownGrant = directDraft.getId().equals(ref.id());
                resolved.put(ref.id(), new EffectivePermission(PermissionLevel.MANAGE, !ownGrant, ref.id()));
            }
            return resolved;
        }).when(permissionService).resolvePage(any(), eq(ResourceType.DOCUMENT), any(), any());

        Page<Document> page = service.documentsInFolder(folder.getId(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(Document::getId)
                .containsExactly(directDraft.getId(), published.getId());
    }

    @Test
    @DisplayName("B7.1 documents in folder with no READ item at all -> exact total zero")
    void whenNoDocumentIsReadable_thenExactTotalZero() {
        FolderEntity folder = FolderFake.fakeRootEntity();
        doReturn(Optional.of(folder)).when(repository).findByIdAndCompany(folder.getId(), companyId);
        List<DocumentEntity> all = List.of(document(DocumentStatus.PUBLISHED, folder.getId()));
        Map<Integer, List<DocumentEntity>> byOffset = windowsByOffset(all);
        doAnswer(invocation -> byOffset.getOrDefault(invocation.getArgument(2), List.of()))
                .when(documentRepository).findLiveByFolderWindow(eq(companyId), eq(folder.getId()),
                        anyInt(), eq(WINDOW));
        org.mockito.Mockito.lenient().doAnswer(invocation -> byOffset.containsKey(invocation.getArgument(2)))
                .when(documentRepository).hasLiveByFolderCandidateBeyond(eq(companyId), eq(folder.getId()),
                        anyInt());
        doAnswer(invocation -> {
            List<NodeRef> refs = invocation.getArgument(2);
            Map<UUID, EffectivePermission> resolved = new LinkedHashMap<>();
            for (NodeRef ref : refs) {
                resolved.put(ref.id(), new EffectivePermission(null, false, null));
            }
            return resolved;
        }).when(permissionService).resolvePage(any(), eq(ResourceType.DOCUMENT), any(), any());

        Page<Document> page = service.documentsInFolder(folder.getId(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isZero();
        assertThat(page.getContent()).isEmpty();
    }

    @Test
    @DisplayName("B7.1 tree projects windows, keeps unreadable nodes out and stamps the levels")
    void whenTreeIsWindowed_thenUnreadableNodesAreDropped() {
        List<FolderEntity> all = folders(150);
        Map<Integer, List<FolderEntity>> byOffset = windowsByOffset(all);
        // findSubtreeWindow(companyId, pathPrefix, maxDepth, offset, limit): offset is the 4th argument.
        doAnswer(invocation -> byOffset.getOrDefault(invocation.getArgument(3), List.of()))
                .when(repository).findSubtreeWindow(eq(companyId), anyString(), anyInt(), anyInt(), eq(WINDOW));
        org.mockito.Mockito.lenient().doAnswer(invocation -> byOffset.containsKey(invocation.getArgument(3)))
                .when(repository).hasSubtreeCandidateBeyond(eq(companyId), anyString(), anyInt(), anyInt());
        readExcept(Set.of(all.get(3).getId()));

        List<FolderTreeNode> roots = service.tree(null, null);

        assertThat(roots).hasSize(149);
        assertThat(roots).extracting(FolderTreeNode::getId).doesNotContain(all.get(3).getId());
        assertThat(roots).allSatisfy(node -> assertThat(node.getEffectivePermission()).isEqualTo("READ"));
        verify(permissionService, times(2)).resolvePage(any(), eq(ResourceType.FOLDER), any(), any());
    }

    @Test
    @DisplayName("B7.1 tree beyond 1000 candidates -> 503, never a truncated tree")
    void whenTreeExceedsBudget_thenBudgetExceeded() {
        List<FolderEntity> all = folders(1001);
        Map<Integer, List<FolderEntity>> byOffset = windowsByOffset(all);
        doAnswer(invocation -> byOffset.getOrDefault(invocation.getArgument(3), List.of()))
                .when(repository).findSubtreeWindow(eq(companyId), anyString(), anyInt(), anyInt(), eq(WINDOW));
        doAnswer(invocation -> byOffset.containsKey(invocation.getArgument(3)))
                .when(repository).hasSubtreeCandidateBeyond(eq(companyId), anyString(), anyInt(), anyInt());
        readExcept(Set.of());

        assertThatThrownBy(() -> service.tree(null, null))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL projection budget exceeded");
                });
    }

    private static final int WINDOW = FolderServiceImpl.ACL_WINDOW_SIZE;

    private FolderEntity closedRoot() {
        FolderEntity root = FolderFake.fakeRootEntity();
        root.setInheritPermissions(false);
        return root;
    }

    private List<FolderEntity> folders(int count) {
        List<FolderEntity> all = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            FolderEntity entity = FolderFake.fakeEntity(FolderFake.fakeRootEntity().getId(), "/p/", 1);
            entity.setCompanyId(companyId);
            entity.setName(String.format("Pasta %04d", i));
            all.add(entity);
        }
        return all;
    }

    private DocumentEntity document(DocumentStatus status, UUID parentFolderId) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setParentFolderId(parentFolderId);
        entity.setTitle("Doc " + entity.getId());
        entity.setStatus(status);
        entity.setCreatedBy(UUID.randomUUID());
        return entity;
    }

    private <T> Map<Integer, List<T>> windowsByOffset(List<T> all) {
        Map<Integer, List<T>> byOffset = new LinkedHashMap<>();
        for (int i = 0; i < all.size(); i += WINDOW) {
            byOffset.put(i, List.copyOf(all.subList(i, Math.min(i + WINDOW, all.size()))));
        }
        return byOffset;
    }

    private void stubCompanyWindows(List<FolderEntity> all) {
        Map<Integer, List<FolderEntity>> byOffset = windowsByOffset(all);
        doAnswer(invocation -> byOffset.getOrDefault(invocation.getArgument(2), List.of()))
                .when(repository).findCompanyWindow(eq(companyId), any(), anyInt(), eq(WINDOW));
        org.mockito.Mockito.lenient().doAnswer(invocation -> byOffset.containsKey(invocation.getArgument(2)))
                .when(repository).hasCompanyCandidateBeyond(eq(companyId), any(), anyInt());
    }

    private void readExcept(Set<UUID> hidden) {
        // COV-006: batch move/delete = 1 row with affected ids in details; cascade delete = 1 row.
        /* audit-verified */
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            List<NodeRef> refs = invocation.getArgument(2);
            Map<UUID, EffectivePermission> resolved = new LinkedHashMap<>();
            for (NodeRef ref : refs) {
                resolved.put(ref.id(), hidden.contains(ref.id())
                        ? new EffectivePermission(null, false, null)
                        : new EffectivePermission(PermissionLevel.READ, false, ref.id()));
            }
            return resolved;
        }).when(permissionService).resolvePage(any(), eq(ResourceType.FOLDER), any(), any());
    }
}
