package br.com.fusionlf.ecm.document.impl.acl;

import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Proves the single implementation point of the inclusive-deleted read (ADENDO-03 §3.1(4)).
 *
 * <p>BE-21-m3: the lookup path must never read the target through
 * {@code findActiveByIdAndCompany}. That prohibition is asserted here for the reader and is
 * registered again as {@code never().findActiveByIdAndCompany(...)} in
 * {@code DocumentLookupResolverTest} (BE-23), which is the file that owns the resolver assertions.</p>
 */
@ExtendWith(MockitoExtension.class)
class DocumentNodeInheritanceReaderTest {

    @Mock
    private FolderRepository folderRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private AclContextAssembler assembler;

    private DocumentNodeInheritanceReader reader;

    private final UUID companyId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        reader = new DocumentNodeInheritanceReader(folderRepository, documentRepository, assembler);
    }

    @Test
    @DisplayName("BE-20: DOCUMENT reads the row including deleted and never through the active read")
    void whenDocumentDeleted_thenUsesIncludingDeletedRead() {
        UUID documentId = UUID.randomUUID();
        doReturn(Optional.of(documentEntity(documentId, false))).when(documentRepository)
                .findByIdAndCompanyIncludingDeleted(documentId, companyId);

        boolean inherit = reader.inheritPermissionsIncludingDeleted(companyId, ResourceType.DOCUMENT,
                documentId);

        assertThat(inherit).isFalse();
        verify(documentRepository).findByIdAndCompanyIncludingDeleted(documentId, companyId);
        verify(documentRepository, never()).findActiveByIdAndCompany(any(), any());
        verifyNoInteractions(assembler);
    }

    @Test
    @DisplayName("BE-20: absent document row in the tenant -> generic 404")
    void whenDocumentMissing_then404() {
        UUID documentId = UUID.randomUUID();
        doReturn(Optional.empty()).when(documentRepository)
                .findByIdAndCompanyIncludingDeleted(documentId, companyId);

        assertThatThrownBy(() -> reader.inheritPermissionsIncludingDeleted(companyId,
                ResourceType.DOCUMENT, documentId))
                .isInstanceOf(TenantResourceNotFoundException.class)
                .hasMessage("Resource not found");
    }

    @Test
    @DisplayName("BE-20: FOLDER keeps the current behaviour (delegates to inheritPermissions)")
    void whenFolder_thenDelegatesToInheritPermissions() {
        UUID folderId = UUID.randomUUID();
        doReturn(false).when(assembler).folderInherit(folderId, companyId);

        boolean inherit = reader.inheritPermissionsIncludingDeleted(companyId, ResourceType.FOLDER,
                folderId);

        assertThat(inherit).isFalse();
        verify(assembler).folderInherit(folderId, companyId);
        verifyNoInteractions(documentRepository);
    }

    private static DocumentEntity documentEntity(UUID id, boolean inherit) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(id);
        entity.setCompanyId(UUID.randomUUID());
        entity.setParentFolderId(UUID.randomUUID());
        entity.setTitle("d");
        entity.setInheritPermissions(inherit);
        return entity;
    }
}
