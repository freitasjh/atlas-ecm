package br.com.fusionlf.ecm.document.impl.acl;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import br.com.fusionlf.ecm.organization.api.service.GroupMembershipQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AclContextAssemblerTest {

    /*
     * BE-21-m3 (prohibition registered here because DocumentLookupResolverTest is born only in
     * BE-23): the lookup path must never read the target through findActiveByIdAndCompany — that
     * read filters deleted_at and reintroduces the N1 406. The never() assertions below are the
     * registration for this batch; BE-23 repeats them in DocumentLookupResolverTest.
     */

    @Mock
    private FolderRepository folderRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private GroupMembershipQuery membershipQuery;

    @InjectMocks
    private AclContextAssembler assembler;

    private final UUID companyId = UUID.randomUUID();
    private final UUID companyUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        CompanyContext.set(companyId, UUID.randomUUID(), companyUserId, List.of("COMPANY_MEMBER"));
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("S1: user in 2 ACTIVE groups -> subject carries both ids (1 query per request)")
    void whenTwoActiveGroups_thenSubjectHasTwoIds() {
        UUID g1 = UUID.randomUUID();
        UUID g2 = UUID.randomUUID();
        doReturn(List.of(g1, g2)).when(membershipQuery).findActiveGroupIds(companyUserId);

        NodeSubject subject = assembler.currentSubject();

        assertThat(subject.companyId()).isEqualTo(companyId);
        assertThat(subject.companyUserId()).isEqualTo(companyUserId);
        assertThat(subject.activeGroupIds()).containsExactlyInAnyOrder(g1, g2);
    }

    @Test
    @DisplayName("S2: missing company_user_id -> fail-closed 404, never NPE")
    void whenNoCompanyUser_thenFailClosed() {
        CompanyContext.clear();
        CompanyContext.set(companyId, UUID.randomUUID(), List.of("COMPANY_MEMBER"));

        assertThatThrownBy(() -> assembler.currentSubject())
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    @Test
    @DisplayName("S3: 3-level path -> ancestors nearest-first, root last, real inherit flags")
    void whenDeepPath_thenOrderedRootLast() {
        UUID rootId = UUID.randomUUID();
        UUID midId = UUID.randomUUID();
        UUID leafId = UUID.randomUUID();
        FolderEntity leaf = folderEntity(leafId, midId, "/" + rootId + "/" + midId + "/" + leafId + "/", 2, true);
        FolderEntity mid = folderEntity(midId, rootId, "/" + rootId + "/" + midId + "/", 1, false);
        FolderEntity root = folderEntity(rootId, null, "/" + rootId + "/", 0, true);
        doReturn(Optional.of(leaf)).when(folderRepository).findByIdAndCompany(leafId, companyId);
        doReturn(List.of(mid, root)).when(folderRepository).findByIds(eq(companyId), any());

        List<PathNode> chain = assembler.folderChain(leafId, companyId);

        assertThat(chain).hasSize(2);
        assertThat(chain.get(0).id()).isEqualTo(midId);
        assertThat(chain.get(0).inheritPermissions()).isFalse();
        assertThat(chain.get(1).id()).isEqualTo(rootId);
        assertThat(chain.get(1).inheritPermissions()).isTrue();
    }

    @Test
    @DisplayName("folder inherit flag comes from the database, not from a placeholder")
    void whenFolderFlagFalse_thenReaderReturnsFalse() {
        UUID folderId = UUID.randomUUID();
        FolderEntity entity = folderEntity(folderId, null, "/" + folderId + "/", 0, false);
        doReturn(Optional.of(entity)).when(folderRepository).findByIdAndCompany(folderId, companyId);

        assertThat(assembler.folderInherit(folderId, companyId)).isFalse();
    }

    @Test
    @DisplayName("group membership dependency failure -> fail closed 503")
    void whenGroupMembershipUnavailable_then503() {
        doThrow(new IllegalStateException("database unavailable")).when(membershipQuery)
                .findActiveGroupIds(companyUserId);

        assertThatThrownBy(assembler::currentSubject)
                .isInstanceOfSatisfying(br.com.fusionlf.ecm.commons.api.exceptions.BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
    }

    @Test
    @DisplayName("missing folder resource -> generic 404")
    void whenFolderDoesNotExist_then404() {
        UUID folderId = UUID.randomUUID();
        doReturn(Optional.empty()).when(folderRepository).findByIdAndCompany(folderId, companyId);

        assertThatThrownBy(() -> assembler.folderChain(folderId, companyId))
                .isInstanceOf(TenantResourceNotFoundException.class)
                .hasMessage("Resource not found");
    }

    @Test
    @DisplayName("BE-19: chain reads the target including deleted rows and prepends the parent folder")
    void whenDocumentChainIncludingDeleted_thenReadsTargetIncludingDeletedAndPrependsParent() {
        UUID documentId = UUID.randomUUID();
        UUID parentId = UUID.randomUUID();
        UUID rootId = UUID.randomUUID();
        doReturn(Optional.of(documentEntity(documentId, parentId))).when(documentRepository)
                .findByIdAndCompanyIncludingDeleted(documentId, companyId);
        FolderEntity parent = folderEntity(parentId, rootId, "/" + rootId + "/" + parentId + "/", 1, false);
        FolderEntity root = folderEntity(rootId, null, "/" + rootId + "/", 0, true);
        doReturn(Optional.of(parent)).when(folderRepository).findByIdAndCompany(parentId, companyId);
        doReturn(List.of(root)).when(folderRepository).findByIds(companyId, List.of(rootId));

        List<PathNode> chain = assembler.documentChainIncludingDeleted(documentId, companyId);

        assertThat(chain).hasSize(2);
        assertThat(chain.get(0).id()).isEqualTo(parentId);
        assertThat(chain.get(0).depth()).isEqualTo(1);
        assertThat(chain.get(0).inheritPermissions()).isFalse();
        assertThat(chain.get(1).id()).isEqualTo(rootId);
        verify(documentRepository).findByIdAndCompanyIncludingDeleted(documentId, companyId);
        verify(documentRepository, never()).findActiveByIdAndCompany(any(), any());
    }

    @Test
    @DisplayName("BE-19: parent chain of a root parent has exactly one node (the parent itself)")
    void whenParentFolderIsRoot_thenChainHasSingleNode() {
        UUID documentId = UUID.randomUUID();
        UUID rootId = UUID.randomUUID();
        doReturn(Optional.of(documentEntity(documentId, rootId))).when(documentRepository)
                .findByIdAndCompanyIncludingDeleted(documentId, companyId);
        doReturn(Optional.of(folderEntity(rootId, null, "/" + rootId + "/", 0, true)))
                .when(folderRepository).findByIdAndCompany(rootId, companyId);

        List<PathNode> chain = assembler.documentChainIncludingDeleted(documentId, companyId);

        assertThat(chain).hasSize(1);
        assertThat(chain.get(0).id()).isEqualTo(rootId);
        verify(documentRepository, times(1)).findByIdAndCompanyIncludingDeleted(documentId, companyId);
        verify(documentRepository, never()).findActiveByIdAndCompany(any(), any());
    }

    @Test
    @DisplayName("BE-19: null parent folder id is an inconsistent snapshot -> 503, never 404")
    void whenParentFolderIdIsNull_then503() {
        UUID documentId = UUID.randomUUID();
        doReturn(Optional.of(documentEntity(documentId, null))).when(documentRepository)
                .findByIdAndCompanyIncludingDeleted(documentId, companyId);

        assertThatThrownBy(() -> assembler.documentChainIncludingDeleted(documentId, companyId))
                .isInstanceOfSatisfying(br.com.fusionlf.ecm.commons.api.exceptions.BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
    }

    @Test
    @DisplayName("BE-19: absent parent folder is an inconsistent snapshot -> 503, never 404")
    void whenParentFolderMissing_then503() {
        UUID documentId = UUID.randomUUID();
        UUID parentId = UUID.randomUUID();
        doReturn(Optional.of(documentEntity(documentId, parentId))).when(documentRepository)
                .findByIdAndCompanyIncludingDeleted(documentId, companyId);
        doReturn(Optional.empty()).when(folderRepository).findByIdAndCompany(parentId, companyId);

        assertThatThrownBy(() -> assembler.documentChainIncludingDeleted(documentId, companyId))
                .isInstanceOfSatisfying(br.com.fusionlf.ecm.commons.api.exceptions.BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
    }

    private static DocumentEntity documentEntity(UUID id, UUID parentFolderId) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(id);
        entity.setCompanyId(UUID.randomUUID());
        entity.setParentFolderId(parentFolderId);
        entity.setTitle("d");
        entity.setInheritPermissions(true);
        return entity;
    }

    private static FolderEntity folderEntity(UUID id, UUID parentId, String path, int depth, boolean inherit) {
        FolderEntity entity = new FolderEntity();
        entity.setId(id);
        entity.setCompanyId(UUID.randomUUID());
        entity.setParentId(parentId);
        entity.setName("n");
        entity.setPath(path);
        entity.setDepth(depth);
        entity.setInheritPermissions(inherit);
        return entity;
    }
}
