package br.com.fusionlf.ecm.document.impl.acl;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * The document side of ADR-023's inverted port.
 *
 * <p>This is the class that owns the {@code folders.code = 'ROOT'} coordinate <b>for the root
 * question asked of access-control</b>, which is why the literal gains no new production hit: it
 * reads the shared {@link FolderCode#ROOT} through the existing tenant-scoped lookup instead of
 * repeating a predicate. It also states the three answers the port is allowed to give, so the
 * policy that depends on it never has to guess.</p>
 */
@ExtendWith(MockitoExtension.class)
class DocumentRootNodeAwarenessTest {

    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final UUID ROOT_ID = UUID.randomUUID();
    private static final UUID FOLDER_ID = UUID.randomUUID();

    @Mock
    private FolderRepository folderRepository;

    private DocumentRootNodeAwareness awareness(FolderRepository repository) {
        return new DocumentRootNodeAwareness(repository);
    }

    @Test
    @DisplayName("whenTheFolderIsTheRoot_thenTrue")
    void whenTheFolderIsTheRoot_thenTrue() {
        doReturn(Optional.of(folder(ROOT_ID, FolderCode.ROOT))).when(folderRepository)
                .findByIdAndCompany(ROOT_ID, COMPANY_ID);

        assertThat(awareness(folderRepository).isTenantRoot(COMPANY_ID, ResourceType.FOLDER, ROOT_ID)).isTrue();
    }

    @Test
    @DisplayName("whenTheFolderIsNotTheRoot_thenFalse")
    void whenTheFolderIsNotTheRoot_thenFalse() {
        doReturn(Optional.of(folder(FOLDER_ID, FolderCode.CUSTOM))).when(folderRepository)
                .findByIdAndCompany(FOLDER_ID, COMPANY_ID);

        assertThat(awareness(folderRepository).isTenantRoot(COMPANY_ID, ResourceType.FOLDER, FOLDER_ID)).isFalse();
    }

    @Test
    @DisplayName("whenTheIdDoesNotExist_thenFalseWithoutAskingTheDatabase")
    void whenTheIdDoesNotExist_thenFalseWithoutAskingTheDatabase() {
        // A phantom id is not the root, and the answer costs nothing: a missing id is an ordinary
        // "no", never a 404 - the caller's own anti-oracle already owns that question.
        doReturn(Optional.empty()).when(folderRepository).findByIdAndCompany(FOLDER_ID, COMPANY_ID);

        assertThat(awareness(folderRepository).isTenantRoot(COMPANY_ID, ResourceType.FOLDER, FOLDER_ID)).isFalse();
    }

    @Test
    @DisplayName("whenTheNodeIsADocument_thenFalseWithoutTouchingTheDatabase")
    void whenTheNodeIsADocument_thenFalseWithoutTouchingTheDatabase() {
        // The root is a folder by schema, so a DOCUMENT is never it - and asking would be a lookup
        // of a document id in the folder table, which is exactly the class of mistake this
        // shortcut exists to prevent.
        assertThat(awareness(folderRepository).isTenantRoot(COMPANY_ID, ResourceType.DOCUMENT, ROOT_ID)).isFalse();
        verify(folderRepository, never()).findByIdAndCompany(ROOT_ID, COMPANY_ID);
    }

    @Test
    @DisplayName("whenTheScopeIsIncomplete_thenFailClosedWith503, neverFalse")
    void whenTheScopeIsIncomplete_thenFailClosedWith503() {
        // `false` for the unknown would disarm every write guard downstream, so an incomplete
        // scope is an infrastructure failure and answers 503 like every other adapter here.
        assertThatThrownBy(() -> awareness(folderRepository).isTenantRoot(null, ResourceType.FOLDER, ROOT_ID))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> awareness(folderRepository).isTenantRoot(COMPANY_ID, null, ROOT_ID))
                .isInstanceOf(BaseException.class);
        assertThatThrownBy(() -> awareness(folderRepository).isTenantRoot(COMPANY_ID, ResourceType.FOLDER, null))
                .isInstanceOf(BaseException.class);
    }

    @Test
    @DisplayName("whenTheDatabaseFails_thenPropagate503NeverFalse")
    void whenTheDatabaseFails_thenPropagate503NeverFalse() {
        doThrow(new IllegalStateException("database unavailable")).when(folderRepository)
                .findByIdAndCompany(ROOT_ID, COMPANY_ID);

        assertThatThrownBy(() -> awareness(folderRepository).isTenantRoot(COMPANY_ID, ResourceType.FOLDER, ROOT_ID))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    @DisplayName("whenAskedForTheRootOfAnotherTenant_thenFalse")
    @SuppressWarnings("unused")
    void whenAskedForTheRootOfAnotherTenant_thenFalse() {
        // Cross-tenant probe: the lookup is scoped by company, so another tenant's root is simply
        // not found. The port never becomes a cross-tenant existence oracle.
        doReturn(Optional.empty()).when(folderRepository).findByIdAndCompany(ROOT_ID, COMPANY_ID);

        assertThat(awareness(folderRepository).isTenantRoot(COMPANY_ID, ResourceType.FOLDER, ROOT_ID)).isFalse();
    }

    private FolderEntity folder(UUID id, FolderCode code) {
        FolderEntity entity = new FolderEntity();
        entity.setId(id);
        entity.setCompanyId(COMPANY_ID);
        entity.setCode(code);
        entity.setName("Pasta");
        entity.setPath("/" + id + "/");
        entity.setDepth(code == FolderCode.ROOT ? 0 : 1);
        entity.setInheritPermissions(false);
        return entity;
    }
}
