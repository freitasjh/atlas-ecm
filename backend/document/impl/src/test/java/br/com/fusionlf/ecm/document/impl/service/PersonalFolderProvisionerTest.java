package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * BE-08 — the runtime materialisation of "Meus Documentos".
 *
 * <p>Pinned properties: the folder carries the owner and {@code inherit=false} under the root, the
 * single owner MANAGE grant is written with a {@code null} origin (the runtime shape), the physical
 * name is unique per {@code (company, root)}, and a second call is a no-op.</p>
 */
@ExtendWith(MockitoExtension.class)
class PersonalFolderProvisionerTest {

    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final UUID ROOT_ID = UUID.randomUUID();
    private static final UUID MEMBERSHIP_ID = UUID.randomUUID();
    private static final UUID PERSONAL_ID = UUID.randomUUID();

    @Mock
    private FolderRepository folderRepository;
    @Mock
    private NodeGrantService grantService;

    private PersonalFolderProvisioner provisioner() {
        return new PersonalFolderProvisioner(folderRepository, grantService);
    }

    @Test
    @DisplayName("whenAnActiveMembershipHasNoFolder_thenAFolderAndTheOwnerGrantAreWritten")
    void whenAnActiveMembershipHasNoFolder_thenAFolderAndTheOwnerGrantAreWritten() {
        doReturn(Optional.of(root())).when(folderRepository).findRootByCompany(COMPANY_ID);
        doReturn(Optional.empty()).when(folderRepository).findPersonalByCompanyAndOwner(COMPANY_ID, MEMBERSHIP_ID);
        doAnswer(invocation -> {
            FolderEntity entity = invocation.getArgument(0);
            entity.setId(PERSONAL_ID);
            return entity;
        }).when(folderRepository).save(any(FolderEntity.class));
        doReturn(saved()).when(folderRepository).update(any(FolderEntity.class));

        provisioner().provision(COMPANY_ID, MEMBERSHIP_ID);

        ArgumentCaptor<FolderEntity> captor = ArgumentCaptor.forClass(FolderEntity.class);
        verify(folderRepository).save(captor.capture());
        FolderEntity inserted = captor.getValue();
        assertThat(inserted.getCompanyId()).isEqualTo(COMPANY_ID);
        assertThat(inserted.getParentId()).isEqualTo(ROOT_ID);
        assertThat(inserted.getCode()).isEqualTo(FolderCode.CUSTOM);
        assertThat(inserted.getOwnerCompanyUserId()).isEqualTo(MEMBERSHIP_ID);
        assertThat(inserted.isInheritPermissions()).isFalse();
        assertThat(inserted.getDepth()).isEqualTo(1);
        assertThat(inserted.getName())
                .isEqualTo(PersonalFolderProvisioner.DISPLAY_NAME + " \u00b7 " + MEMBERSHIP_ID);
        verify(grantService).ensureCreatorManage(COMPANY_ID, ResourceType.FOLDER, PERSONAL_ID,
                MEMBERSHIP_ID, null);
    }

    @Test
    @DisplayName("whenThePersonalFolderAlreadyExists_thenItIsANoOp")
    void whenThePersonalFolderAlreadyExists_thenItIsANoOp() {
        doReturn(Optional.of(root())).when(folderRepository).findRootByCompany(COMPANY_ID);
        doReturn(Optional.of(saved())).when(folderRepository).findPersonalByCompanyAndOwner(COMPANY_ID, MEMBERSHIP_ID);

        provisioner().provision(COMPANY_ID, MEMBERSHIP_ID);

        verify(folderRepository, never()).save(any());
        verify(grantService, never()).ensureCreatorManage(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("whenTheTenantRootDoesNotExist_thenFailClosed")
    void whenTheTenantRootDoesNotExist_thenFailClosed() {
        doReturn(Optional.empty()).when(folderRepository).findRootByCompany(COMPANY_ID);

        assertThatThrownBy(() -> provisioner().provision(COMPANY_ID, MEMBERSHIP_ID))
                .isInstanceOf(DomainException.class);

        verify(folderRepository, never()).save(any());
    }

    private FolderEntity root() {
        FolderEntity entity = new FolderEntity();
        entity.setId(ROOT_ID);
        entity.setCompanyId(COMPANY_ID);
        entity.setCode(FolderCode.ROOT);
        entity.setName("Raiz");
        entity.setPath("/" + ROOT_ID + "/");
        entity.setDepth(0);
        return entity;
    }

    private FolderEntity saved() {
        FolderEntity entity = new FolderEntity();
        entity.setId(PERSONAL_ID);
        entity.setCompanyId(COMPANY_ID);
        entity.setParentId(ROOT_ID);
        entity.setOwnerCompanyUserId(MEMBERSHIP_ID);
        entity.setPath("/" + ROOT_ID + "/" + PERSONAL_ID + "/");
        entity.setDepth(1);
        return entity;
    }
}
