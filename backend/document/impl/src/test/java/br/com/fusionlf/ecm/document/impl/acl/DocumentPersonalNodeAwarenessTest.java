package br.com.fusionlf.ecm.document.impl.acl;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

/**
 * BE-07 — the document side of ADR-022 rev.3's inverted {@code PersonalNodeAwareness} port.
 *
 * <p>The whole point is the <b>walk-up</b>: a personal area is identified by the owner column of a
 * folder on the materialised ancestor path, never by a flag on the node. So a subfolder and a
 * document inside "Meus Documentos" are inside the area, while a corporate node is not.</p>
 */
@ExtendWith(MockitoExtension.class)
class DocumentPersonalNodeAwarenessTest {

    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final UUID ROOT_ID = UUID.randomUUID();
    private static final UUID PERSONAL_ID = UUID.randomUUID();
    private static final UUID SUBFOLDER_ID = UUID.randomUUID();
    private static final UUID CORPORATE_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID DOCUMENT_ID = UUID.randomUUID();

    @Mock
    private FolderRepository folderRepository;
    @Mock
    private DocumentRepository documentRepository;

    private DocumentPersonalNodeAwareness awareness() {
        return new DocumentPersonalNodeAwareness(folderRepository, documentRepository);
    }

    @Test
    @DisplayName("whenTheFolderIsThePersonalFolder_thenOwnerIsReturned")
    void whenTheFolderIsThePersonalFolder_thenOwnerIsReturned() {
        doReturn(Optional.of(personal())).when(folderRepository).findByIdAndCompany(PERSONAL_ID, COMPANY_ID);
        doReturn(List.of(root(), personal())).when(folderRepository).findByIds(eq(COMPANY_ID), any());

        assertThat(awareness().ownerOf(COMPANY_ID, ResourceType.FOLDER, PERSONAL_ID)).contains(OWNER_ID);
        assertThat(awareness().isWithinPersonalArea(COMPANY_ID, ResourceType.FOLDER, PERSONAL_ID)).isTrue();
    }

    @Test
    @DisplayName("whenTheFolderIsASubfolderOfThePersonalArea_thenOwnerIsReturnedByWalkUp")
    void whenTheFolderIsASubfolder_thenOwnerIsReturnedByWalkUp() {
        doReturn(Optional.of(subfolder())).when(folderRepository).findByIdAndCompany(SUBFOLDER_ID, COMPANY_ID);
        doReturn(List.of(root(), personal(), subfolder())).when(folderRepository).findByIds(eq(COMPANY_ID), any());

        assertThat(awareness().ownerOf(COMPANY_ID, ResourceType.FOLDER, SUBFOLDER_ID)).contains(OWNER_ID);
    }

    @Test
    @DisplayName("whenTheDocumentIsInsideThePersonalArea_thenOwnerIsReturned")
    void whenTheDocumentIsInsideThePersonalArea_thenOwnerIsReturned() {
        doReturn(Optional.of(document(DOCUMENT_ID, PERSONAL_ID))).when(documentRepository)
                .findActiveByIdAndCompany(DOCUMENT_ID, COMPANY_ID);
        doReturn(Optional.of(personal())).when(folderRepository).findByIdAndCompany(PERSONAL_ID, COMPANY_ID);
        doReturn(List.of(root(), personal())).when(folderRepository).findByIds(eq(COMPANY_ID), any());

        assertThat(awareness().ownerOf(COMPANY_ID, ResourceType.DOCUMENT, DOCUMENT_ID)).contains(OWNER_ID);
    }

    @Test
    @DisplayName("whenTheNodeIsCorporate_thenEmpty")
    void whenTheNodeIsCorporate_thenEmpty() {
        doReturn(Optional.of(corporate())).when(folderRepository).findByIdAndCompany(CORPORATE_ID, COMPANY_ID);
        doReturn(List.of(root(), corporate())).when(folderRepository).findByIds(eq(COMPANY_ID), any());

        assertThat(awareness().ownerOf(COMPANY_ID, ResourceType.FOLDER, CORPORATE_ID)).isEmpty();
        assertThat(awareness().isWithinPersonalArea(COMPANY_ID, ResourceType.FOLDER, CORPORATE_ID)).isFalse();
    }

    @Test
    @DisplayName("whenTheNodeDoesNotExist_thenEmptyWithoutFailing")
    void whenTheNodeDoesNotExist_thenEmpty() {
        doReturn(Optional.empty()).when(folderRepository).findByIdAndCompany(CORPORATE_ID, COMPANY_ID);

        assertThat(awareness().ownerOf(COMPANY_ID, ResourceType.FOLDER, CORPORATE_ID)).isEmpty();
        assertThat(awareness().ownerOf(COMPANY_ID, ResourceType.DOCUMENT, CORPORATE_ID)).isEmpty();
    }

    @Test
    @DisplayName("whenTheScopeIsIncomplete_thenFailClosedWith503")
    void whenTheScopeIsIncomplete_thenFailClosedWith503() {
        assertThatThrownBy(() -> awareness().ownerOf(null, ResourceType.FOLDER, PERSONAL_ID))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> awareness().ownerOf(COMPANY_ID, null, PERSONAL_ID))
                .isInstanceOf(BaseException.class);
        assertThatThrownBy(() -> awareness().ownerOf(COMPANY_ID, ResourceType.FOLDER, null))
                .isInstanceOf(BaseException.class);
    }

    @Test
    @DisplayName("whenTheDatabaseFails_thenPropagate503NeverEmpty")
    void whenTheDatabaseFails_thenPropagate503NeverEmpty() {
        doThrow(new IllegalStateException("database unavailable")).when(folderRepository)
                .findByIdAndCompany(PERSONAL_ID, COMPANY_ID);

        assertThatThrownBy(() -> awareness().ownerOf(COMPANY_ID, ResourceType.FOLDER, PERSONAL_ID))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    private FolderEntity root() {
        return folder(ROOT_ID, null, FolderCode.ROOT, "/" + ROOT_ID + "/", 0, null);
    }

    private FolderEntity personal() {
        return folder(PERSONAL_ID, ROOT_ID, FolderCode.CUSTOM,
                "/" + ROOT_ID + "/" + PERSONAL_ID + "/", 1, OWNER_ID);
    }

    private FolderEntity subfolder() {
        return folder(SUBFOLDER_ID, PERSONAL_ID, FolderCode.CUSTOM,
                "/" + ROOT_ID + "/" + PERSONAL_ID + "/" + SUBFOLDER_ID + "/", 2, null);
    }

    private FolderEntity corporate() {
        return folder(CORPORATE_ID, ROOT_ID, FolderCode.CUSTOM,
                "/" + ROOT_ID + "/" + CORPORATE_ID + "/", 1, null);
    }

    private FolderEntity folder(UUID id, UUID parentId, FolderCode code, String path, int depth, UUID owner) {
        FolderEntity entity = new FolderEntity();
        entity.setId(id);
        entity.setCompanyId(COMPANY_ID);
        entity.setParentId(parentId);
        entity.setCode(code);
        entity.setName("Pasta");
        entity.setPath(path);
        entity.setDepth(depth);
        entity.setOwnerCompanyUserId(owner);
        return entity;
    }

    private DocumentEntity document(UUID id, UUID parentFolderId) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(id);
        entity.setCompanyId(COMPANY_ID);
        entity.setParentFolderId(parentFolderId);
        entity.setTitle("Documento");
        return entity;
    }
}
