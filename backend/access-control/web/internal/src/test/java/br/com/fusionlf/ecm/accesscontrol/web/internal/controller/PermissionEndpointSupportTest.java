package br.com.fusionlf.ecm.accesscontrol.web.internal.controller;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantView;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionDeleteCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceResult;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionWarning;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSemanticException;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.accesscontrol.api.service.PermissionApplicationService;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantListResponseDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantSaveItemDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantSaveRequestDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PermissionEndpointSupportTest {

    private static final UUID COMPANY = UUID.fromString("00000000-0000-0000-0000-00000000b001");
    private static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-00000000b002");
    private static final UUID RESOURCE = UUID.fromString("00000000-0000-0000-0000-00000000b003");

    @Mock
    private PermissionApplicationService applicationService;

    @Mock
    private NodeGrantService grantService;

    @Mock
    private NodeInheritanceReader inheritanceReader;

    private PermissionEndpointSupport support;

    @BeforeEach
    void setUp() {
        CompanyContext.set(COMPANY, ACTOR, ACTOR, List.of("COMPANY_ADMIN"));
        support = new PermissionEndpointSupport(applicationService, grantService, inheritanceReader);
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenReplace_thenDelegatesCanonicalCommandAndReturnsWarnings")
    void whenReplace_thenDelegatesCanonicalCommandAndReturnsWarnings() {
        when(inheritanceReader.inheritPermissions(COMPANY, ResourceType.FOLDER, RESOURCE)).thenReturn(true);
        when(applicationService.replaceAll(any(PermissionReplaceCommand.class)))
                .thenReturn(new PermissionReplaceResult(
                        List.of(view()), List.of(PermissionWarning.everyonePublicExposure()), false));

        GrantListResponseDTO response = support.replace(ResourceType.FOLDER, RESOURCE,
                request("key-1", true, item(PermissionLevel.READ)));

        ArgumentCaptor<PermissionReplaceCommand> captor = ArgumentCaptor.forClass(PermissionReplaceCommand.class);
        verify(applicationService).replaceAll(captor.capture());
        PermissionReplaceCommand command = captor.getValue();
        assertThat(command.idempotencyKey()).isEqualTo("key-1");
        assertThat(command.contract().name()).isEqualTo("CANONICAL");
        assertThat(command.publicExposureConfirmed()).isTrue();
        assertThat(command.grants().get(0).capabilities().level()).isEqualTo(PermissionLevel.READ);
        assertThat(response.getWarnings()).hasSize(1);
        assertThat(response.isInheritPermissions()).isTrue();
    }

    @Test
    @DisplayName("whenList_thenReturnsGrantsAndInheritanceFlag")
    void whenList_thenReturnsGrantsAndInheritanceFlag() {
        when(grantService.list(COMPANY, ResourceType.DOCUMENT, RESOURCE, ACTOR)).thenReturn(List.of(view()));
        when(inheritanceReader.inheritPermissions(COMPANY, ResourceType.DOCUMENT, RESOURCE)).thenReturn(false);

        GrantListResponseDTO response = support.list(ResourceType.DOCUMENT, RESOURCE);

        assertThat(response.getResourceType()).isEqualTo(ResourceType.DOCUMENT);
        assertThat(response.getGrants()).hasSize(1);
        assertThat(response.isInheritPermissions()).isFalse();
        assertThat(response.getWarnings()).isEmpty();
    }

    @Test
    @DisplayName("whenSetInheritance_thenDelegatesAndReturnsFreshGrants")
    void whenSetInheritance_thenDelegatesAndReturnsFreshGrants() {
        when(grantService.list(COMPANY, ResourceType.FOLDER, RESOURCE, ACTOR)).thenReturn(List.of(view()));
        when(inheritanceReader.inheritPermissions(COMPANY, ResourceType.FOLDER, RESOURCE)).thenReturn(false);

        GrantListResponseDTO response = support.setInheritance(ResourceType.FOLDER, RESOURCE, false);

        verify(grantService).setInheritance(COMPANY, ResourceType.FOLDER, RESOURCE, false, ACTOR);
        assertThat(response.isInheritPermissions()).isFalse();
    }

    @Test
    @DisplayName("whenDeleteGrant_thenDelegatesCanonicalDeleteCommand")
    void whenDeleteGrant_thenDelegatesCanonicalDeleteCommand() {
        UUID grantId = UUID.randomUUID();

        support.deleteGrant(ResourceType.DOCUMENT, RESOURCE, grantId, "key-2");

        ArgumentCaptor<PermissionDeleteCommand> captor = ArgumentCaptor.forClass(PermissionDeleteCommand.class);
        verify(applicationService).deleteGrant(captor.capture());
        assertThat(captor.getValue().grantId()).isEqualTo(grantId);
        assertThat(captor.getValue().idempotencyKey()).isEqualTo("key-2");
        assertThat(captor.getValue().contract().name()).isEqualTo("CANONICAL");
    }

    @Test
    @DisplayName("whenTenantScopeMissing_thenAntiOracle404AndNoDelegation")
    void whenTenantScopeMissing_thenAntiOracle404AndNoDelegation() {
        CompanyContext.clear();

        assertThatThrownBy(() -> support.list(ResourceType.FOLDER, RESOURCE))
                .isInstanceOfSatisfying(TenantResourceNotFoundException.class,
                        failure -> assertThat(failure.getMessage()).isEqualTo("Resource not found"));
        verify(applicationService, never()).replaceAll(any());
    }

    @Test
    @DisplayName("whenLegacyPayload_thenDelegatedAndMarkedNonCanonicalSoTheServiceAnswersAfterRequireManage")
    void whenLegacyPayload_thenDelegatedAndMarkedNonCanonical() {
        GrantSaveItemDTO legacy = item(PermissionLevel.MANAGE);
        legacy.setLevel(PermissionLevel.MANAGE);
        when(applicationService.replaceAll(any(PermissionReplaceCommand.class)))
                .thenThrow(new AclSemanticException(AclSemanticException.NON_CANONICAL_PAYLOAD));

        assertThatThrownBy(() -> support.replace(ResourceType.FOLDER, RESOURCE, request("key-1", true, legacy)))
                .isInstanceOf(AclSemanticException.class);

        ArgumentCaptor<PermissionReplaceCommand> command =
                ArgumentCaptor.forClass(PermissionReplaceCommand.class);
        verify(applicationService).replaceAll(command.capture());
        assertThat(command.getValue().nonCanonicalShape())
                .as("the support must not classify the payload: only the application service may")
                .isTrue();
    }

    @Test
    @DisplayName("whenReplaceFails_thenTheApplicationFailurePropagatesUnchanged")
    void whenReplaceFails_thenTheApplicationFailurePropagatesUnchanged() {
        RuntimeException failure = new RuntimeException("boom");
        when(applicationService.replaceAll(any(PermissionReplaceCommand.class))).thenThrow(failure);

        assertThatThrownBy(() -> support.replace(ResourceType.FOLDER, RESOURCE,
                request("key-1", null, item(PermissionLevel.READ))))
                .isSameAs(failure);
    }

    @Test
    @DisplayName("whenSupportCreated_thenNullCollaboratorsAreRejected")
    void whenSupportCreated_thenNullCollaboratorsAreRejected() {
        assertThatThrownBy(() -> new PermissionEndpointSupport(null, grantService, inheritanceReader))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new PermissionEndpointSupport(applicationService, null, inheritanceReader))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new PermissionEndpointSupport(applicationService, grantService, null))
                .isInstanceOf(NullPointerException.class);
    }

    private GrantSaveItemDTO item(PermissionLevel... permissions) {
        GrantSaveItemDTO item = new GrantSaveItemDTO();
        item.setSubjectType(SubjectType.EVERYONE);
        item.setPermissions(List.of(permissions));
        return item;
    }

    private GrantSaveRequestDTO request(String idempotencyKey, Boolean confirm, GrantSaveItemDTO... items) {
        GrantSaveRequestDTO request = new GrantSaveRequestDTO();
        request.setIdempotencyKey(idempotencyKey);
        request.setConfirmPublicExposure(confirm);
        request.setGrants(List.of(items));
        return request;
    }

    private GrantView view() {
        return new GrantView(UUID.randomUUID(), SubjectType.EVERYONE, null, null, null,
                PermissionLevel.READ, UUID.randomUUID(), java.time.Instant.now());
    }
}
