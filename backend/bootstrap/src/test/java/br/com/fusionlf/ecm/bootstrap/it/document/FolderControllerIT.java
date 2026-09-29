package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.TenantSuspendedException;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.api.domain.FolderTreeNode;
import br.com.fusionlf.ecm.document.api.exception.CyclicMoveException;
import br.com.fusionlf.ecm.document.api.exception.DepthExceededException;
import br.com.fusionlf.ecm.document.api.exception.FolderHasDocumentsException;
import br.com.fusionlf.ecm.document.api.exception.FolderNameConflictException;
import br.com.fusionlf.ecm.document.api.exception.FolderNotEmptyException;
import br.com.fusionlf.ecm.document.api.exception.FolderNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.ParentFolderRequiredException;
import br.com.fusionlf.ecm.document.api.exception.RootCannotContainDocumentsException;
import br.com.fusionlf.ecm.document.api.exception.RootImmutableException;
import br.com.fusionlf.ecm.document.api.service.DocumentService;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
import br.com.fusionlf.ecm.document.api.service.FolderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (BE-09): real context + filter chain.
 */
class FolderControllerIT extends AbstractIT {

    @MockitoBean
    private FolderService folderService;
    @MockitoBean
    private DocumentService documentService;
    @MockitoBean
    private DocumentVersionService versionService;

    @BeforeEach
    void seedAclFixture() {
        seedSecureAclFixture();
    }

    private Folder fakeFolder(UUID id, UUID parentId, String name, int depth) {
        Folder folder = new Folder();
        folder.setId(id);
        folder.setCompanyId(UUID.randomUUID());
        folder.setParentId(parentId);
        folder.setCode(FolderCode.CUSTOM);
        folder.setName(name);
        folder.setPath("/root/" + id + "/");
        folder.setDepth(depth);
        folder.setCreatedBy(UUID.randomUUID());
        folder.setCreatedAt(LocalDateTime.now());
        folder.setUpdatedAt(LocalDateTime.now());
        return folder;
    }

    @Test
    @DisplayName("F1 create A na root -> 201 (BDD-01)")
    void whenCreateRootChild_thenReturn201() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeFolder(id, null, "Pasta A", 1)).when(folderService).create(eq("Pasta A"), any());

        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Pasta A\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.depth").value(1));
    }

    @Test
    @DisplayName("F1 create A/B aninhada -> 201 depth+1 (BDD-02)")
    void whenCreateNested_thenReturn201() throws Exception {
        UUID parentId = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        doReturn(fakeFolder(id, parentId, "Pasta B", 2)).when(folderService).create(eq("Pasta B"), eq(parentId));

        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Pasta B\",\"parentId\":\"" + parentId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.depth").value(2));
    }

    @Test
    @DisplayName("F1 blank name -> 400")
    void whenCreateBlankName_thenReturn400() throws Exception {
        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("F1 name com slash -> 400")
    void whenCreateSlashName_thenReturn400() throws Exception {
        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"a/b\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("F1 duplicado mesmo pai -> 409 (BDD-03)")
    void whenCreateDuplicate_thenReturn409() throws Exception {
        doThrow(new FolderNameConflictException("FOLDER_NAME_CONFLICT"))
                .when(folderService).create(any(), any());

        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Pasta A\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("F1 parent outro tenant -> 404")
    void whenCreateCrossTenantParent_thenReturn404() throws Exception {
        doThrow(new FolderNotFoundException("Folder not found"))
                .when(folderService).create(any(), any());

        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Pasta A\",\"parentId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("F1 depth21 -> 422 (E05)")
    void whenCreateDepthExceeded_thenReturn422() throws Exception {
        doThrow(new DepthExceededException("DEPTH_EXCEEDED"))
                .when(folderService).create(any(), any());

        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Profunda\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("F1 tenant suspenso -> 422 (E06)")
    void whenCreateTenantSuspended_thenReturn422() throws Exception {
        doThrow(new TenantSuspendedException("TENANT_SUSPENDED"))
                .when(folderService).create(any(), any());

        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Pasta A\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("F5 rename -> 200 (BDD-04)")
    void whenRename_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeFolder(id, null, "Novo", 1)).when(folderService).rename(eq(id), eq("Novo"));

        mockMvc.perform(put("/internal/folders/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Novo\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Novo"));
    }

    @Test
    @DisplayName("F5 rename root -> 422 (E01)")
    void whenRenameRoot_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new RootImmutableException("ROOT_IMMUTABLE"))
                .when(folderService).rename(eq(id), any());

        mockMvc.perform(put("/internal/folders/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nova Raiz\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("F2 filter size=500 -> 200 clamp 100")
    void whenFilterOversize_thenClamp100() throws Exception {
        doReturn(new PageImpl<>(List.of())).when(folderService).filter(any(), any(Pageable.class));

        mockMvc.perform(get("/internal/folders").param("size", "500"))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        org.mockito.Mockito.verify(folderService).filter(any(), captor.capture());
        assertThat(captor.getValue().getPageSize()).isLessThanOrEqualTo(100);
    }

    @Test
    @DisplayName("F4 get cross-tenant -> 404 (BDD-11)")
    void whenGetCrossTenant_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new FolderNotFoundException("Folder not found: " + id))
                .when(folderService).findById(id);

        mockMvc.perform(get("/internal/folders/" + id))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("F3 tree -> 200")
    void whenTree_thenReturn200() throws Exception {
        // WHY THIS FIXTURE IS NOT THE L1 SHAPE (review 🟡-04 / 🟢-01) - read this before "fixing" it.
        // This is a controller->DTO **mapping** test: `FilterStep` is a lambda parameter of
        // `scanProjected`, which the controller never executes, so no change in
        // `FolderServiceImpl` can reach it. It is green by construction, which is the correct property
        // for a mapping test.
        //
        // The node below is deliberately synthetic: after RF-01 (L1) the backend never emits a
        // `depth: 0` / `parentId: null` node, because that node IS the root. So do NOT read this
        // fixture as "the backend can still return the root at the top" - that is exactly the
        // misreading that would undo the filter. The real shape is pinned by
        // `RootVisibilityGateIT` (G-04), and the discriminator between this case and BDD-12 - which
        // L1 *did* update - is not mock-vs-not-mock (both are mocked): BDD-12 mocked a payload whose
        // FORM the backend changed and so asserted observable behaviour, while F3 only checks the
        // mapping of one node.
        FolderTreeNode node = new FolderTreeNode(UUID.randomUUID(), null, "Raiz", 0);
        doReturn(List.of(node)).when(folderService).tree(any(), any());

        mockMvc.perform(get("/internal/folders/tree"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Raiz"));
    }

    @Test
    @DisplayName("F8 children + F9 breadcrumb consistentes (BDD-12)")
    void whenChildrenAndBreadcrumb_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(new PageImpl<>(List.of(fakeFolder(UUID.randomUUID(), id, "Filha", 2))))
                .when(folderService).children(eq(id), any(Pageable.class));
        // RF-01 (L1-08): the breadcrumb of a first-level folder has one item - the old expectation
        // fixed a two-item trail opening with "Raiz", which was the physical root as a crumb.
        doReturn(List.of(fakeFolder(id, null, "Pai", 1)))
                .when(folderService).breadcrumb(id);

        mockMvc.perform(get("/internal/folders/" + id + "/children"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/folders/" + id + "/breadcrumb"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].name").value("Pai"));
    }

    @Test
    @DisplayName("F10 docs-in-folder -> 200")
    void whenDocumentsInFolder_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        Document doc = new Document();
        doc.setId(UUID.randomUUID());
        doc.setTitle("Contrato");
        doc.setStatus(DocumentStatus.DRAFT);
        doReturn(new PageImpl<>(List.of(doc))).when(folderService).documentsInFolder(eq(id), any(Pageable.class));

        mockMvc.perform(get("/internal/folders/" + id + "/documents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Contrato"));
    }

    @Test
    @DisplayName("F6 move B para C -> 200 (BDD-05)")
    void whenMove_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        UUID dest = UUID.randomUUID();
        doReturn(fakeFolder(id, dest, "B", 2)).when(folderService).move(id, dest);

        mockMvc.perform(post("/internal/folders/" + id + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinationParentId\":\"" + dest + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parentId").value(dest.toString()));
    }

    @Test
    @DisplayName("F6 move ciclo -> 422 (BDD-06)")
    void whenMoveCyclic_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new CyclicMoveException("CYCLIC_MOVE"))
                .when(folderService).move(eq(id), any());

        mockMvc.perform(post("/internal/folders/" + id + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinationParentId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("F6 move noop mesmo parent -> 200 (E04)")
    void whenMoveNoop_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        UUID dest = UUID.randomUUID();
        doReturn(fakeFolder(id, dest, "B", 2)).when(folderService).move(id, dest);

        mockMvc.perform(post("/internal/folders/" + id + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinationParentId\":\"" + dest + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("F6 move root -> 422 (E02)")
    void whenMoveRoot_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new RootImmutableException("ROOT_IMMUTABLE"))
                .when(folderService).move(eq(id), any());

        mockMvc.perform(post("/internal/folders/" + id + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinationParentId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("F6 move dest null -> 400")
    void whenMoveNullDest_thenReturn400() throws Exception {
        mockMvc.perform(post("/internal/folders/" + UUID.randomUUID() + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("F7 delete vazia -> 204 (BDD-07)")
    void whenDeleteEmpty_thenReturn204() throws Exception {
        UUID id = UUID.randomUUID();
        doNothing().when(folderService).delete(id, false);

        mockMvc.perform(delete("/internal/folders/" + id))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("F7 delete com filhos sem force -> 409 (BDD-08)")
    void whenDeleteNotEmpty_thenReturn409() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new FolderNotEmptyException("FOLDER_NOT_EMPTY"))
                .when(folderService).delete(id, false);

        mockMvc.perform(delete("/internal/folders/" + id))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("F7 delete force com docs -> 422 (BDD-09)")
    void whenDeleteForceWithDocs_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new FolderHasDocumentsException("FOLDER_HAS_DOCUMENTS"))
                .when(folderService).delete(id, true);

        mockMvc.perform(delete("/internal/folders/" + id).param("force", "true"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("F7 delete root -> 422 (E03)")
    void whenDeleteRoot_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new RootImmutableException("ROOT_IMMUTABLE"))
                .when(folderService).delete(id, true);

        mockMvc.perform(delete("/internal/folders/" + id).param("force", "true"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("Doc sem parentFolder -> 422 (BDD-10)")
    void whenDocCreateWithoutParent_thenReturn422() throws Exception {
        byte[] pdf = new byte[]{'%', 'P', 'D', 'F'};
        doThrow(new ParentFolderRequiredException("PARENT_FOLDER_REQUIRED"))
                .when(documentService).create(any(), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents")
                        .file(new MockMultipartFile("file", "a.pdf", "application/pdf", pdf))
                        .param("title", "Contrato"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("Doc parent=root -> 422 (BDD-10)")
    void whenDocCreateInRoot_thenReturn422() throws Exception {
        byte[] pdf = new byte[]{'%', 'P', 'D', 'F'};
        doThrow(new RootCannotContainDocumentsException("ROOT_CANNOT_CONTAIN_DOCUMENTS"))
                .when(documentService).create(any(), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents")
                        .file(new MockMultipartFile("file", "a.pdf", "application/pdf", pdf))
                        .param("title", "Contrato")
                        .param("parentFolderId", UUID.randomUUID().toString()))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("Doc update move pasta -> 200 (BDD-10)")
    void whenDocUpdateMoveFolder_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        UUID folderId = UUID.randomUUID();
        Document doc = new Document();
        doc.setId(id);
        doc.setTitle("Contrato");
        doc.setStatus(DocumentStatus.DRAFT);
        doc.setParentFolderId(folderId);
        doReturn(doc).when(documentService).update(eq(id), any());

        mockMvc.perform(put("/internal/documents/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentFolderId\":\"" + folderId + "\"}"))
                .andExpect(status().isOk());
    }
}
