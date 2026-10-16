package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantRequest;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantView;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionDeleteCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceResult;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionWarning;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.InheritanceRequiresOwnGrantException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.RootImmutableInheritanceException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.accesscontrol.api.service.PermissionApplicationService;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.organization.api.service.GroupMembershipQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * The write paths are adapters: they normalize the legacy {@code level} DTO and delegate to the
 * single application service. The grant pipeline itself is covered by
 * {@link PermissionApplicationServiceImplTest}.
 */
@ExtendWith(MockitoExtension.class)
class NodeGrantServiceImplTest {

    @Mock
    private NodeGrantRepository repository;
    @Mock
    private AclGate permissionService;
    @Mock
    private GroupMembershipQuery membershipQuery;
    @Mock
    private DomainEventPublisher eventPublisher;
    // CALLS_REAL_METHODS keeps the production default of ancestorType (FOLDER) in place while every
    // read of the chain stays stubbed: a parent of a document is a folder, and the guard must ask
    // the reader for that type instead of reusing the type of the target (B6.2 fix).
    @Mock(answer = Answers.CALLS_REAL_METHODS)
    private NodeInheritanceReader inheritanceReader;
    @Mock
    private AclGrantViewFactory viewFactory;
    @Mock
    private PermissionApplicationService applicationService;
    @Mock
    private RootWriteGuard rootWriteGuard;
    @Mock
    private br.com.fusionlf.ecm.accesscontrol.api.service.PersonalNodeAwareness personalNodeAwareness;

    private NodeGrantService service() {
        AclManageGuard guard = new AclManageGuard(repository, permissionService, inheritanceReader, membershipQuery);
        return new NodeGrantServiceImpl(repository, guard, viewFactory, permissionService, inheritanceReader,
                eventPublisher, applicationService, rootWriteGuard, personalNodeAwareness);
    }

    private void stubManageOk(UUID actor, UUID resourceId) {
        doReturn(List.of()).when(membershipQuery).findActiveGroupIds(actor);
        doReturn(Map.of(resourceId, new EffectivePermission(PermissionLevel.MANAGE, false, resourceId)))
                .when(permissionService).resolvePage(any(), eq(ResourceType.FOLDER), anyList(), anyMap());
    }

    private NodeGrantEntity entity(UUID companyId, UUID resourceId, UUID subjectUserId, int level) {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setResourceType(ResourceType.FOLDER);
        entity.setResourceId(resourceId);
        entity.setSubjectUserId(subjectUserId);
        entity.setSubjectEveryone(false);
        entity.setLevel(level);
        return entity;
    }

    @Test
    @DisplayName("whenReplace_thenDelegatesToTheApplicationServiceWithCumulativeCapabilities")
    void whenReplace_thenDelegatesToTheApplicationServiceWithCumulativeCapabilities() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        UUID subject = UUID.randomUUID();
        doReturn(new PermissionReplaceResult(List.of(), List.of(PermissionWarning.everyonePublicExposure()), false))
                .when(applicationService).replaceAll(any());

        List<GrantView> views = service().replace(companyId, ResourceType.FOLDER, resourceId, List.of(
                new GrantRequest(ResourceType.FOLDER, resourceId, SubjectRef.ofUser(subject),
                        PermissionLevel.MANAGE)), actor);

        assertThat(views).isEmpty();
        ArgumentCaptor<PermissionReplaceCommand> command =
                ArgumentCaptor.forClass(PermissionReplaceCommand.class);
        verify(applicationService).replaceAll(command.capture());
        assertThat(command.getValue().companyId()).isEqualTo(companyId);
        assertThat(command.getValue().actorCompanyUserId()).isEqualTo(actor);
        assertThat(command.getValue().idempotencyKey()).isNull();
        assertThat(command.getValue().grants()).singleElement().satisfies(grant -> {
            assertThat(grant.subject()).isEqualTo(SubjectRef.ofUser(subject));
            assertThat(grant.capabilities().names()).containsExactly("READ", "WRITE", "DELETE", "MANAGE");
            assertThat(grant.capabilities().level()).isEqualTo(PermissionLevel.MANAGE);
            assertThat(grant.capabilities().isCumulative()).isTrue();
        });
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("whenReplaceLevelWrite_thenNormalizesToReadAndWrite")
    void whenReplaceLevelWrite_thenNormalizesToReadAndWrite() {
        UUID resourceId = UUID.randomUUID();
        doReturn(new PermissionReplaceResult(List.of(), List.of(), false))
                .when(applicationService).replaceAll(any());

        service().replace(UUID.randomUUID(), ResourceType.FOLDER, resourceId, List.of(
                new GrantRequest(ResourceType.FOLDER, resourceId, SubjectRef.everyone(),
                        PermissionLevel.WRITE)), UUID.randomUUID());

        ArgumentCaptor<PermissionReplaceCommand> command =
                ArgumentCaptor.forClass(PermissionReplaceCommand.class);
        verify(applicationService).replaceAll(command.capture());
        assertThat(command.getValue().grants().getFirst().capabilities().names())
                .containsExactly("READ", "WRITE");
        assertThat(command.getValue().everyoneRequested()).isTrue();
    }

    @Test
    @DisplayName("whenReplaceGrantOfAnotherNode_then400WithoutDelegation")
    void whenReplaceGrantOfAnotherNode_then400WithoutDelegation() {
        UUID resourceId = UUID.randomUUID();

        assertThatThrownBy(() -> service().replace(UUID.randomUUID(), ResourceType.FOLDER, resourceId, List.of(
                new GrantRequest(ResourceType.FOLDER, UUID.randomUUID(), SubjectRef.everyone(),
                        PermissionLevel.READ)), UUID.randomUUID()))
                .isInstanceOf(br.com.fusionlf.ecm.commons.api.exceptions.DomainException.class);

        verifyNoInteractions(applicationService);
    }

    @Test
    @DisplayName("whenDeleteGrant_thenDelegatesToTheApplicationService")
    void whenDeleteGrant_thenDelegatesToTheApplicationService() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID grantId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();

        service().deleteGrant(companyId, ResourceType.FOLDER, resourceId, grantId, actor);

        ArgumentCaptor<PermissionDeleteCommand> command = ArgumentCaptor.forClass(PermissionDeleteCommand.class);
        verify(applicationService).deleteGrant(command.capture());
        assertThat(command.getValue().grantId()).isEqualTo(grantId);
        assertThat(command.getValue().actorCompanyUserId()).isEqualTo(actor);
    }

    @Test
    @DisplayName("whenSetInheritanceWithoutOwnGrant_thenThrow422")
    void whenSetInheritanceWithoutOwnGrant_thenThrow422() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        stubManageOk(actor, resourceId);
        doReturn(List.of()).when(repository).findByResource(companyId, ResourceType.FOLDER, resourceId);

        assertThatThrownBy(() -> service().setInheritance(companyId, ResourceType.FOLDER, resourceId, false, actor))
                .isInstanceOf(InheritanceRequiresOwnGrantException.class);
    }

    @Test
    @DisplayName("whenSetInheritanceWithoutManageBoth_thenForbidden")
    void whenSetInheritanceWithoutManageBoth_thenForbidden() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID parentId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        UUID subject = UUID.randomUUID();
        doReturn(List.of()).when(membershipQuery).findActiveGroupIds(actor);
        doReturn(Map.of(resourceId, new EffectivePermission(PermissionLevel.MANAGE, false, resourceId)))
                .when(permissionService).resolvePage(any(), eq(ResourceType.FOLDER), anyList(), anyMap());
        doReturn(new EffectivePermission(PermissionLevel.READ, true, parentId))
                .when(permissionService).load(any(), eq(ResourceType.FOLDER), eq(parentId), anyList());
        doReturn(List.of(entity(companyId, resourceId, subject, 4)))
                .when(repository).findByResource(companyId, ResourceType.FOLDER, resourceId);
        doReturn(List.of(parentId)).when(inheritanceReader)
                .ancestorIds(companyId, ResourceType.FOLDER, resourceId);

        assertThatThrownBy(() -> service().setInheritance(companyId, ResourceType.FOLDER, resourceId, false, actor))
                .isInstanceOf(NodeAccessDeniedException.class);
    }

    @Test
    @DisplayName("whenSetInheritanceWithManageBoth_thenInheritanceFlagIsUpdated")
    void whenSetInheritanceWithManageBoth_thenInheritanceFlagIsUpdated() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID parentId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        UUID subject = UUID.randomUUID();
        doReturn(List.of()).when(membershipQuery).findActiveGroupIds(actor);
        doReturn(Map.of(resourceId, new EffectivePermission(PermissionLevel.MANAGE, false, resourceId)))
                .when(permissionService).resolvePage(any(), eq(ResourceType.FOLDER), anyList(), anyMap());
        doReturn(new EffectivePermission(PermissionLevel.MANAGE, false, parentId))
                .when(permissionService).load(any(), eq(ResourceType.FOLDER), eq(parentId), anyList());
        doReturn(List.of(entity(companyId, resourceId, subject, 4)))
                .when(repository).findByResource(companyId, ResourceType.FOLDER, resourceId);
        doReturn(List.of(parentId)).when(inheritanceReader)
                .ancestorIds(companyId, ResourceType.FOLDER, resourceId);

        service().setInheritance(companyId, ResourceType.FOLDER, resourceId, false, actor);

        verify(inheritanceReader).setInheritPermissions(companyId, ResourceType.FOLDER, resourceId, false);
    }

    /**
     * BE-02 wiring ({@code acl-root-everyone-permissao-perdida}, ADR-023).
     *
     * <p>The guard sits AFTER {@code requireManage} and BEFORE the node's own grants are read. Both
     * halves are pinned: a 403 still dominates (the root rule never leaks to a caller that could
     * not have changed the root), and the flag is never written for a refused root.</p>
     */
    @Test
    @DisplayName("whenTheRootIsReopened_then422AndTheFlagIsNeverWritten")
    void whenTheRootIsReopened_then422AndTheFlagIsNeverWritten() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        stubManageOk(actor, resourceId);
        doThrow(new RootImmutableInheritanceException())
                .when(rootWriteGuard).requireRootInheritanceClosed(companyId, ResourceType.FOLDER, resourceId, true);

        assertThatThrownBy(() -> service().setInheritance(companyId, ResourceType.FOLDER, resourceId, true, actor))
                .isInstanceOf(RootImmutableInheritanceException.class)
                .satisfies(error -> assertThat(((RootImmutableInheritanceException) error).getHttpStatus().value())
                        .isEqualTo(422));

        // requireManage ran first...
        verify(permissionService).resolvePage(any(), eq(ResourceType.FOLDER), anyList(), anyMap());
        // ...and nothing after the guard did.
        verify(repository, never()).findByResource(any(), any(), any());
        verify(inheritanceReader, never()).setInheritPermissions(any(), any(), any(), anyBoolean());
    }

    /**
     * BE-10 / F-03 (ADR-022 rev.3): the inheritance route does NOT pass through {@code replaceAll},
     * so reopening inheritance inside a personal area is refused here with 422 — otherwise the root
     * baseline would propagate into the private area.
     */
    @Test
    @DisplayName("whenThePersonalAreaInheritanceIsReopened_then422AndTheFlagIsNeverWritten")
    void whenThePersonalAreaInheritanceIsReopened_then422() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        stubManageOk(actor, resourceId);
        doReturn(true).when(personalNodeAwareness)
                .isWithinPersonalArea(companyId, ResourceType.FOLDER, resourceId);

        assertThatThrownBy(() -> service().setInheritance(companyId, ResourceType.FOLDER, resourceId, true, actor))
                .isInstanceOf(br.com.fusionlf.ecm.accesscontrol.api.exception.PersonalFolderInheritanceForbiddenException.class)
                .satisfies(error -> assertThat(((br.com.fusionlf.ecm.accesscontrol.api.exception
                        .PersonalFolderInheritanceForbiddenException) error).getHttpStatus().value())
                        .isEqualTo(422));

        verify(repository, never()).findByResource(any(), any(), any());
        verify(inheritanceReader, never()).setInheritPermissions(any(), any(), any(), anyBoolean());
    }

    @Test
    @DisplayName("whenTheRootIsReopenedWithoutManage_then403StillDominates")
    void whenTheRootIsReopenedWithoutManage_then403StillDominates() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        doReturn(List.of()).when(membershipQuery).findActiveGroupIds(actor);
        doReturn(Map.of(resourceId, new EffectivePermission(PermissionLevel.READ, false, resourceId)))
                .when(permissionService).resolvePage(any(), eq(ResourceType.FOLDER), anyList(), anyMap());

        assertThatThrownBy(() -> service().setInheritance(companyId, ResourceType.FOLDER, resourceId, true, actor))
                .isInstanceOf(NodeAccessDeniedException.class);

        verifyNoInteractions(rootWriteGuard);
    }

    @Test
    @DisplayName("whenANonRootFolderInherits_thenTheGuardIsAskedAndTheFlagIsWritten")
    void whenANonRootFolderInherits_thenTheGuardIsAskedAndTheFlagIsWritten() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        stubManageOk(actor, resourceId);

        service().setInheritance(companyId, ResourceType.FOLDER, resourceId, true, actor);

        verify(rootWriteGuard).requireRootInheritanceClosed(companyId, ResourceType.FOLDER, resourceId, true);
        verify(inheritanceReader).setInheritPermissions(companyId, ResourceType.FOLDER, resourceId, true);
    }

    @Test
    @DisplayName("whenDeleteAllForResources_thenRemoveBothTypes")
    void whenDeleteAllForResources_thenRemoveBothTypes() {
        UUID companyId = UUID.randomUUID();
        List<UUID> folderIds = List.of(UUID.randomUUID(), UUID.randomUUID());
        List<UUID> documentIds = List.of(UUID.randomUUID());

        service().deleteAllForResources(companyId, ResourceType.FOLDER, folderIds);
        service().deleteAllForResources(companyId, ResourceType.DOCUMENT, documentIds);

        verify(repository).deleteByResourcesBulk(companyId, ResourceType.FOLDER, folderIds);
        verify(repository).deleteByResourcesBulk(companyId, ResourceType.DOCUMENT, documentIds);
        verify(eventPublisher, times(2)).publish(any());
    }

    @Test
    @DisplayName("whenListWithoutManage_thenForbidden")
    void whenListWithoutManage_thenForbidden() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        doReturn(List.of()).when(membershipQuery).findActiveGroupIds(actor);
        doReturn(Map.of(resourceId, new EffectivePermission(PermissionLevel.READ, true, UUID.randomUUID())))
                .when(permissionService).resolvePage(any(), eq(ResourceType.FOLDER), anyList(), anyMap());

        assertThatThrownBy(() -> service().list(companyId, ResourceType.FOLDER, resourceId, actor))
                .isInstanceOf(NodeAccessDeniedException.class);
    }

    @Test
    @DisplayName("whenListWithManage_thenReturnViews")
    void whenListWithManage_thenReturnViews() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        UUID subject = UUID.randomUUID();
        List<GrantView> expected = List.of(new GrantView(UUID.randomUUID(), SubjectType.USER, subject, null,
                "label", PermissionLevel.MANAGE, actor, null));
        stubManageOk(actor, resourceId);
        doReturn(List.of(entity(companyId, resourceId, subject, 4)))
                .when(repository).findByResource(companyId, ResourceType.FOLDER, resourceId);
        doReturn(expected).when(viewFactory)
                .toViews(anyList());

        assertThat(service().list(companyId, ResourceType.FOLDER, resourceId, actor)).isEqualTo(expected);
    }

    @Test
    @DisplayName("BE-30b: no grant yet -> creator gets MANAGE without prior MANAGE")
    void whenNoGrant_thenCreatorGetsManage() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID creator = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        doReturn(List.of()).when(repository).findByResource(companyId, ResourceType.FOLDER, resourceId);

        service().ensureCreatorManage(companyId, ResourceType.FOLDER, resourceId, creator, actor);

        var captor = ArgumentCaptor.forClass(NodeGrantEntity.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getSubjectUserId()).isEqualTo(creator);
        assertThat(captor.getValue().getLevel()).isEqualTo(PermissionLevel.MANAGE.value());
    }

    @Test
    @DisplayName("BE-30b: lower creator grant -> upgraded to MANAGE")
    void whenLowerGrant_thenUpgradedToManage() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID creator = UUID.randomUUID();
        NodeGrantEntity existing = entity(companyId, resourceId, creator, 1);
        doReturn(List.of(existing)).when(repository).findByResource(companyId, ResourceType.FOLDER, resourceId);

        service().ensureCreatorManage(companyId, ResourceType.FOLDER, resourceId, creator, creator);

        assertThat(existing.getLevel()).isEqualTo(PermissionLevel.MANAGE.value());
        verify(repository).update(existing);
        verify(repository, never()).save(any(NodeGrantEntity.class));
    }

    @Test
    @DisplayName("BE-30b: creator already MANAGE -> no write")
    void whenAlreadyManage_thenNoWrite() {
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID creator = UUID.randomUUID();
        doReturn(List.of(entity(companyId, resourceId, creator, 4)))
                .when(repository).findByResource(companyId, ResourceType.FOLDER, resourceId);

        service().ensureCreatorManage(companyId, ResourceType.FOLDER, resourceId, creator, creator);

        verify(repository, never()).save(any(NodeGrantEntity.class));
        verify(repository, never()).update(any(NodeGrantEntity.class));
    }
}
