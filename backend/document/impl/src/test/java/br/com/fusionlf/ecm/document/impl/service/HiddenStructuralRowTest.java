package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.document.fake.FolderFake;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * UT of the single predicate that hides a structural row from a projection (RF-01 / INV-06).
 *
 * <p>The target is the <strong>service projection</strong>, not the web mapper: a test that only
 * checks the mapper passes with the filter installed in the repository, which is the mistake the
 * batch forbids.</p>
 */
@ExtendWith(MockitoExtension.class)
class HiddenStructuralRowTest {

    @Test
    @DisplayName("RF-01 a ROOT row is hidden, a CUSTOM row never is")
    void whenFolderRows_thenOnlyTheRootIsHidden() {
        FolderEntity root = FolderFake.fakeRootEntity();
        FolderEntity custom = FolderFake.fakeChildOf(root, "Financeiro");

        assertThat(HiddenStructuralRow.isHiddenStructuralRow(root)).isTrue();
        assertThat(HiddenStructuralRow.isHiddenStructuralRow(custom)).isFalse();
        assertThat(HiddenStructuralRow.isHiddenStructuralRow(null)).isFalse();
    }

    @Test
    @DisplayName("RF-01 a row without code is not hidden - the predicate never swallows a customer folder")
    void whenFolderRowHasNoCode_thenItIsNotHidden() {
        FolderEntity malformed = FolderFake.fakeChildOf(FolderFake.fakeRootEntity(), "Sem codigo");
        malformed.setCode(null);

        assertThat(HiddenStructuralRow.isHiddenStructuralRow(malformed)).isFalse();
    }

    @Test
    @DisplayName("RF-01 a document row is hidden only when it is anchored on the root")
    void whenDocumentRows_thenOnlyTheRootAnchoredRowIsHidden() {
        FolderEntity root = FolderFake.fakeRootEntity();
        DocumentEntity onRoot = document(root.getId());
        DocumentEntity onChild = document(UUID.randomUUID());

        assertThat(HiddenStructuralRow.isHiddenStructuralRow(onRoot, root.getId())).isTrue();
        assertThat(HiddenStructuralRow.isHiddenStructuralRow(onChild, root.getId())).isFalse();
        assertThat(HiddenStructuralRow.isHiddenStructuralRow(onRoot, null)).isFalse();
    }

    @Test
    @DisplayName("INV-09 the drop happens on the window, so the reported total is the filtered one")
    void whenWindowCarriesTheRoot_thenTheDroppedRowIsNotCounted() {
        List<FolderEntity> window = List.of(
                FolderFake.fakeRootEntity(), FolderFake.fakeChildOf(FolderFake.fakeRootEntity(), "A"));

        assertThat(HiddenStructuralRow.withoutHiddenStructuralRows(window)).hasSize(1);
        assertThat(HiddenStructuralRow.withoutHiddenStructuralRows(List.of())).isEmpty();
        assertThat(HiddenStructuralRow.withoutHiddenStructuralRows(null)).isEmpty();
    }

    @Test
    @DisplayName("RF-01 a document window anchored on the root loses the row and nothing else")
    void whenDocumentWindowCarriesTheRootAnchor_thenOnlyThatRowIsDropped() {
        UUID rootId = UUID.randomUUID();
        List<DocumentEntity> window = List.of(document(rootId), document(UUID.randomUUID()));

        assertThat(HiddenStructuralRow.withoutHiddenStructuralRows(window, rootId)).hasSize(1);
        assertThat(HiddenStructuralRow.withoutHiddenStructuralRows(window, null)).hasSize(2);
    }

    private DocumentEntity document(UUID parentFolderId) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(FolderFake.companyId());
        entity.setParentFolderId(parentFolderId);
        return entity;
    }
}
