package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootAccessStateReader;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.api.domain.FolderTreeNode;
import br.com.fusionlf.ecm.document.api.events.FolderEventPublisher;
import br.com.fusionlf.ecm.document.api.exception.FolderNotFoundException;
import br.com.fusionlf.ecm.document.api.port.TenantStatusProvider;
import br.com.fusionlf.ecm.document.fake.FolderFake;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class FolderServiceAclTest {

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

    private final UUID companyId = FolderFake.companyId();
    private final UUID userId = UUID.randomUUID();
    private final UUID companyUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, userId, companyUserId, List.of("COMPANY_MEMBER"));
        service = new FolderServiceImpl(repository, documentRepository, publisher, tenantStatus,
                rootGrantSeeder, rootAccessStateReader, permissionService, grantService, acl, new RootFolderCreationGuard(repository), personalNodeAwareness, auditRecorder, true, 2000);
        org.mockito.Mockito.lenient().doReturn(false).when(tenantStatus).isSuspended(any());
        org.mockito.Mockito.lenient().doNothing().when(publisher).publish(any());
        NodeSubject subject = new NodeSubject(companyId, companyUserId, List.of());
        org.mockito.Mockito.lenient().doReturn(subject).when(acl).currentSubject();
        FolderEntity readableRoot = FolderFake.fakeRootEntity();
        readableRoot.setInheritPermissions(false);
        org.mockito.Mockito.lenient().doReturn(Optional.of(readableRoot)).when(repository)
                .findRootByCompany(companyId);
        org.mockito.Mockito.lenient().doReturn(br.com.fusionlf.ecm.accesscontrol.api.domain.RootAccessState.ready())
                .when(rootAccessStateReader).read(eq(companyId), any(UUID.class));
        org.mockito.Mockito.lenient().doReturn(new EffectivePermission(PermissionLevel.MANAGE, false,
                readableRoot.getId())).when(permissionService)
                .load(any(), eq(ResourceType.FOLDER), any(), any());
        org.mockito.Mockito.lenient().doReturn(List.of()).when(acl)
                .folderChain(any(UUID.class), eq(companyId));
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            List<FolderEntity> entities = invocation.getArgument(1);
            java.util.Map<UUID, List<br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode>> chains =
                    new java.util.LinkedHashMap<>();
            for (FolderEntity entity : entities) {
                chains.put(entity.getId(), List.of());
            }
            return chains;
        }).when(acl).folderChainsForEntities(eq(companyId), any());
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("RN-08: cross-tenant load -> 404 before any gate call")
    void whenWrongCompany_then404BeforeGate() {
        UUID id = UUID.randomUUID();
        doReturn(Optional.empty()).when(repository).findByIdAndCompany(id, companyId);

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(FolderNotFoundException.class);
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("RN-08: require denies rename without READ -> 404 propagates")
    void whenNoGrant_thenRename404() {
        FolderEntity existing = FolderFake.fakeEntity(UUID.randomUUID(), "/p/", 1);
        existing.setCompanyId(companyId);
        existing.setCode(FolderCode.CUSTOM);
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(existing.getId(), companyId);
        doThrow(new TenantResourceNotFoundException("Resource not found")).when(permissionService)
                .require(any(), any(), any(), any(), eq(PermissionLevel.WRITE));

        assertThatThrownBy(() -> service.rename(existing.getId(), "Novo"))
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    @Test
    @DisplayName("BE-30b: creator receives MANAGE in the creation transaction")
    void whenCreate_thenCreatorAutoGrantManage() throws Exception {
        FolderEntity parent = FolderFake.fakeRootEntity();
        parent.setCompanyId(companyId);
        doReturn(Optional.of(parent)).when(repository).findByIdAndCompany(any(), eq(companyId));
        doReturn(false).when(repository).existsByCompanyAndParentAndName(eq(companyId), any(), any());
        FolderEntity saved = FolderFake.fakeEntity(parent.getId(), "/p/", 1);
        saved.setCompanyId(companyId);
        saved.setCode(FolderCode.CUSTOM);
        doReturn(saved).when(repository).save(any(FolderEntity.class));
        doReturn(saved).when(repository).update(any(FolderEntity.class));

        var result = service.create("Filha", parent.getId());

        assertThat(result).isNotNull();
        verify(grantService).ensureCreatorManage(eq(companyId), eq(ResourceType.FOLDER), eq(saved.getId()),
                eq(companyUserId), any(UUID.class));
    }

    @Test
    @DisplayName("BE-32b: move deletes subtree grants, forces inherit=true, keeps audit event")
    void whenMove_thenSubtreeGrantsDeletedAndInheritTrue() throws Exception {
        FolderEntity locked = FolderFake.fakeEntity(UUID.randomUUID(), "/r/" + UUID.randomUUID() + "/", 1);
        locked.setCompanyId(companyId);
        locked.setCode(FolderCode.CUSTOM);
        locked.setName("movida");
        FolderEntity dest = FolderFake.fakeRootEntity();
        dest.setCompanyId(companyId);
        UUID docId = UUID.randomUUID();
        doReturn(locked).when(repository).lockForUpdate(locked.getId());
        doReturn(Optional.of(dest)).when(repository).findByIdAndCompany(dest.getId(), companyId);
        doReturn(List.of()).when(repository)
                .findSubtree(eq(companyId), eq(locked.getPath()), any(Integer.class));
        doReturn(false).when(repository).existsByCompanyAndParentAndNameExcluding(eq(companyId), any(),
                any(), any());
        List<UUID> subtreeIds = List.of(locked.getId(), UUID.randomUUID());
        doReturn(subtreeIds).when(repository).findSubtreeIdsRecursive(companyId, locked.getId());
        FolderEntity lockedRow = FolderFake.fakeEntity(UUID.randomUUID(), "/x/", 1);
        lockedRow.setCompanyId(companyId);
        doReturn(List.of(locked, lockedRow)).when(repository).lockOrderedForUpdate(any());
        doReturn(List.of(docId)).when(documentRepository).findIdsByFolderIds(eq(companyId), any());
        doReturn(1).when(repository).updateSubtreePaths(eq(companyId), any(), any(), any(Integer.class));
        doReturn(locked).when(repository).update(any(FolderEntity.class));

        service.move(locked.getId(), dest.getId());

        verify(grantService).deleteAllForResources(eq(companyId), eq(ResourceType.FOLDER), any());
        verify(grantService).deleteAllForResources(eq(companyId), eq(ResourceType.DOCUMENT), eq(List.of(docId)));
        verify(documentRepository).resetInheritInDocuments(eq(companyId), eq(List.of(docId)));
        verify(repository).resetInheritInFolders(eq(companyId), any());
        verify(publisher).publish(any(br.com.fusionlf.ecm.document.api.events.FolderMoved.class));
    }

    @Test
    @DisplayName("B7.1 BE-33a: filter attaches effectivePermission and drops unreadable items")
    void whenFilterPage_thenSingleAclQueryAndFiltered() {
        FolderEntity visible = FolderFake.fakeEntity(UUID.randomUUID(), "/p/", 1);
        visible.setCompanyId(companyId);
        FolderEntity hidden = FolderFake.fakeEntity(UUID.randomUUID(), "/p/", 1);
        hidden.setCompanyId(companyId);
        doReturn(List.of(visible, hidden), List.of())
                .when(repository).findCompanyWindow(eq(companyId), any(), eq(0), eq(100));
        doReturn(java.util.Map.of(visible.getId(),
                        new EffectivePermission(PermissionLevel.READ, false, visible.getId()),
                        hidden.getId(), new EffectivePermission(null, false, null)))
                .when(permissionService).resolvePage(any(NodeSubject.class), eq(ResourceType.FOLDER),
                        any(), any());

        var result = service.filter(null, org.springframework.data.domain.PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getEffectivePermission()).isEqualTo("READ");
        verify(permissionService, org.mockito.Mockito.times(1)).resolvePage(any(NodeSubject.class),
                eq(ResourceType.FOLDER), any(), any());
    }

    @Test
    @DisplayName("B7.1: totalElements is the exact visible count, not count minus hidden")
    void whenFilterHidesOne_thenTotalIsExactVisibleCount() {
        FolderEntity visible = FolderFake.fakeEntity(UUID.randomUUID(), "/p/", 1);
        visible.setCompanyId(companyId);
        FolderEntity hidden = FolderFake.fakeEntity(UUID.randomUUID(), "/p/", 1);
        hidden.setCompanyId(companyId);
        doReturn(List.of(visible, hidden), List.of())
                .when(repository).findCompanyWindow(eq(companyId), any(), eq(0), eq(100));
        doReturn(java.util.Map.of(visible.getId(),
                        new EffectivePermission(PermissionLevel.READ, false, visible.getId()),
                        hidden.getId(), new EffectivePermission(null, false, null)))
                .when(permissionService).resolvePage(any(NodeSubject.class), eq(ResourceType.FOLDER),
                        any(), any());

        var result = service.filter(null, org.springframework.data.domain.PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    @DisplayName("RF-01 B7.1 B2-4: tree carries effectivePermission per node, hides the root and the unreadable")
    void whenTree_thenNodesCarryEffectivePermission() {
        FolderEntity root = FolderFake.fakeRootEntity();
        root.setCompanyId(companyId);
        root.setInheritPermissions(false);
        FolderEntity child = FolderFake.fakeChildOf(root, "Filha");
        FolderEntity hidden = FolderFake.fakeChildOf(root, "Oculta");
        doReturn(Optional.of(root)).when(repository).findRootByCompany(companyId);
        doReturn(List.of(root, child, hidden), List.of()).when(repository)
                .findSubtreeWindow(eq(companyId), eq(root.getPath()), any(Integer.class), eq(0), eq(100));
        doReturn(java.util.Map.of(
                        root.getId(), List.of(),
                        child.getId(), List.of(),
                        hidden.getId(), List.of()))
                .when(acl).folderChainsForEntities(eq(companyId), any());
        doReturn(java.util.Map.of(root.getId(),
                        new EffectivePermission(PermissionLevel.MANAGE, false, root.getId()),
                        child.getId(), new EffectivePermission(PermissionLevel.READ, false, child.getId()),
                        hidden.getId(), new EffectivePermission(null, false, null)))
                .when(permissionService).resolvePage(any(NodeSubject.class), eq(ResourceType.FOLDER),
                        any(), any());

        var roots = service.tree(1, null);

        // RF-01: the root is a candidate (it spends one of the 1.000 slots) but it is not a node.
        // The node root is the readable first-level folder, and the unreadable sibling is dropped.
        assertThat(roots).hasSize(1);
        assertThat(roots.get(0).getId()).isEqualTo(child.getId());
        assertThat(roots.get(0).getEffectivePermission()).isEqualTo("READ");
        assertThat(roots.get(0).getChildren()).isEmpty();
        assertThat(roots).extracting(FolderTreeNode::getId)
                .doesNotContain(root.getId(), hidden.getId());
        verify(permissionService, org.mockito.Mockito.times(1)).resolvePage(any(NodeSubject.class),
                eq(ResourceType.FOLDER), any(), any());
    }
}
