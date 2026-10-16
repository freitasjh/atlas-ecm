package br.com.fusionlf.ecm.document.web.internal.mapper;

import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.api.domain.FolderTreeNode;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentSummaryDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderResponseDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderTreeNodeDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BE-18 / BE-19 (ADR-025) — the folder DTO contract: {@code personal} (walk-up, set by the service
 * and copied here), {@code displayName} (the fixed personal label, never the physical name) and
 * {@code canManage} (explicit, never inferred from an absent field).
 */
class FolderWebMapperTest {

    private final FolderWebMapper mapper = FolderWebMapper.of();

    private Folder folder(String name) {
        Folder folder = new Folder();
        folder.setId(UUID.randomUUID());
        folder.setName(name);
        folder.setCode(FolderCode.CUSTOM);
        return folder;
    }

    @Test
    @DisplayName("whenPersonalFolder_thenDisplayNameIsTheFixedLabelNotThePhysicalName")
    void whenPersonalFolder_thenDisplayNameIsTheFixedLabel() {
        Folder physical = folder(Folder.PERSONAL_DISPLAY_NAME + " \u00b7 " + UUID.randomUUID());
        physical.setOwnerCompanyUserId(UUID.randomUUID());
        physical.setPersonal(true);

        FolderResponseDTO dto = mapper.toResponseDTO(physical);

        assertThat(dto.getDisplayName()).isEqualTo(Folder.PERSONAL_DISPLAY_NAME);
        assertThat(dto.getDisplayName()).doesNotContain("\u00b7");
        assertThat(dto.isPersonal()).isTrue();
    }

    @Test
    @DisplayName("whenCorporateFolder_thenDisplayNameIsItsOwnName")
    void whenCorporateFolder_thenDisplayNameIsItsOwnName() {
        FolderResponseDTO dto = mapper.toResponseDTO(folder("Contratos"));

        assertThat(dto.getDisplayName()).isEqualTo("Contratos");
        assertThat(dto.isPersonal()).isFalse();
    }

    @Test
    @DisplayName("canManage is explicit: only an effective MANAGE is true")
    void whenEffectivePermission_thenCanManageIsExplicit() {
        Folder manage = folder("A");
        manage.setEffectivePermission("MANAGE");
        Folder read = folder("B");
        read.setEffectivePermission("READ");
        Folder unknown = folder("C");
        unknown.setEffectivePermission(null);

        assertThat(mapper.toResponseDTO(manage).isCanManage()).isTrue();
        assertThat(mapper.toResponseDTO(read).isCanManage()).isFalse();
        assertThat(mapper.toResponseDTO(unknown).isCanManage()).isFalse();
    }

    @Test
    @DisplayName("subtree nodes carry the walk-up personal flag on the DTO")
    void whenPersonalFlagOnDomain_thenCopiedToDto() {
        Folder subtree = folder("Subpasta");
        subtree.setPersonal(true);

        assertThat(mapper.toResponseDTO(subtree).isPersonal()).isTrue();
    }

    @Test
    @DisplayName("tree node keeps its own name and carries personal/canManage")
    void whenTreeNode_thenFieldsMapped() {
        FolderTreeNode node = new FolderTreeNode(UUID.randomUUID(), UUID.randomUUID(), "Relatorios", 2, "MANAGE");
        node.setPersonal(true);

        FolderTreeNodeDTO dto = mapper.toTreeNodeDTO(node);

        assertThat(dto.getDisplayName()).isEqualTo("Relatorios");
        assertThat(dto.isPersonal()).isTrue();
        assertThat(dto.isCanManage()).isTrue();
    }

    @Test
    @DisplayName("tree node with an explicit displayName keeps it (the personal folder label)")
    void whenTreeNodeHasDisplayName_thenItWins() {
        FolderTreeNode node = new FolderTreeNode(UUID.randomUUID(), UUID.randomUUID(), "Meus Documentos \u00b7 x", 1, "READ");
        node.setDisplayName(Folder.PERSONAL_DISPLAY_NAME);
        node.setPersonal(true);

        FolderTreeNodeDTO dto = mapper.toTreeNodeDTO(node);

        assertThat(dto.getDisplayName()).isEqualTo(Folder.PERSONAL_DISPLAY_NAME);
        assertThat(dto.isCanManage()).isFalse();
    }

    @Test
    @DisplayName("document summary carries personal and canManage")
    void whenDocumentSummary_thenFieldsMapped() {
        Document document = new Document();
        document.setId(UUID.randomUUID());
        document.setTitle("Ata.pdf");
        document.setEffectivePermission("MANAGE");
        document.setPersonal(true);

        DocumentSummaryDTO dto = mapper.toSummaryDTO(document);

        assertThat(dto.isPersonal()).isTrue();
        assertThat(dto.isCanManage()).isTrue();
    }
}
