package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.organization.api.service.GroupMembershipQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Answers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * B6.2 fix — {@link AclManageGuard} is the single L2 entry of the ACL write pipeline, so both
 * invariants of the guard are pinned here: the ancestor chain is read with the <b>ancestor</b>
 * type (a {@code DOCUMENT} ancestor is a {@code FOLDER}, never a {@code DOCUMENT}) and the answer
 * is anti-oracle (no {@code READ} → generic {@code 404}, {@code READ} without {@code MANAGE} →
 * {@code 403}).
 */
@ExtendWith(MockitoExtension.class)
class AclManageGuardTest {

    private static final UUID COMPANY = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID DOCUMENT = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID PARENT_FOLDER = UUID.fromString("00000000-0000-0000-0000-0000000000a3");
    private static final UUID ROOT_FOLDER = UUID.fromString("00000000-0000-0000-0000-0000000000a4");
    private static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-0000000000a5");
    private static final UUID GROUP = UUID.fromString("00000000-0000-0000-0000-0000000000a6");

    @Mock
    private NodeGrantRepository repository;
    @Mock
    private AclGate gate;
    // CALLS_REAL_METHODS keeps the production default of ancestorType (FOLDER) in place while every
    // read of the chain stays stubbed, so the tests exercise the shipped behaviour of the interface.
    @Mock(answer = Answers.CALLS_REAL_METHODS)
    private NodeInheritanceReader inheritanceReader;
    @Mock
    private GroupMembershipQuery membershipQuery;

    @InjectMocks
    private AclManageGuard guard;

    @Nested
    @DisplayName("ancestor chain type")
    class AncestorChainType {

        @Test
        @DisplayName("whenDocumentChain_thenEveryAncestorFlagIsReadAsFolder")
        void whenDocumentChain_thenEveryAncestorFlagIsReadAsFolder() {
            doReturn(List.of(PARENT_FOLDER, ROOT_FOLDER))
                    .when(inheritanceReader).ancestorIds(COMPANY, ResourceType.DOCUMENT, DOCUMENT);
            doReturn(true).when(inheritanceReader).inheritPermissions(COMPANY, ResourceType.FOLDER, PARENT_FOLDER);
            doReturn(false).when(inheritanceReader).inheritPermissions(COMPANY, ResourceType.FOLDER, ROOT_FOLDER);

            List<PathNode> chain = guard.ancestorChain(COMPANY, ResourceType.DOCUMENT, DOCUMENT);

            assertThat(chain).containsExactly(
                    new PathNode(PARENT_FOLDER, 1, true),
                    new PathNode(ROOT_FOLDER, 2, false));
            verify(inheritanceReader).inheritPermissions(COMPANY, ResourceType.FOLDER, PARENT_FOLDER);
            verify(inheritanceReader).inheritPermissions(COMPANY, ResourceType.FOLDER, ROOT_FOLDER);
            verify(inheritanceReader, never()).inheritPermissions(COMPANY, ResourceType.DOCUMENT, PARENT_FOLDER);
            verify(inheritanceReader, never()).inheritPermissions(COMPANY, ResourceType.DOCUMENT, ROOT_FOLDER);
        }

        @Test
        @DisplayName("whenFolderChain_thenEveryAncestorFlagIsReadAsFolder")
        void whenFolderChain_thenEveryAncestorFlagIsReadAsFolder() {
            doReturn(List.of(ROOT_FOLDER)).when(inheritanceReader)
                    .ancestorIds(COMPANY, ResourceType.FOLDER, PARENT_FOLDER);
            doReturn(false).when(inheritanceReader).inheritPermissions(COMPANY, ResourceType.FOLDER, ROOT_FOLDER);

            List<PathNode> chain = guard.ancestorChain(COMPANY, ResourceType.FOLDER, PARENT_FOLDER);

            assertThat(chain).containsExactly(new PathNode(ROOT_FOLDER, 1, false));
            verify(inheritanceReader).inheritPermissions(COMPANY, ResourceType.FOLDER, ROOT_FOLDER);
            verify(inheritanceReader, never()).inheritPermissions(eq(COMPANY), eq(ResourceType.DOCUMENT), any());
        }

        @Test
        @DisplayName("whenRootFolder_thenEmptyChainAndNoFlagRead")
        void whenRootFolder_thenEmptyChainAndNoFlagRead() {
            doReturn(List.of()).when(inheritanceReader)
                    .ancestorIds(COMPANY, ResourceType.FOLDER, ROOT_FOLDER);

            assertThat(guard.ancestorChain(COMPANY, ResourceType.FOLDER, ROOT_FOLDER)).isEmpty();
            verify(inheritanceReader, never()).inheritPermissions(any(), any(), any());
        }

        @Test
        @DisplayName("whenNoAncestorSnapshot_thenEmptyChainNeverNull")
        void whenNoAncestorSnapshot_thenEmptyChainNeverNull() {
            doReturn(null).when(inheritanceReader)
                    .ancestorIds(COMPANY, ResourceType.DOCUMENT, DOCUMENT);

            assertThat(guard.ancestorChain(COMPANY, ResourceType.DOCUMENT, DOCUMENT)).isEmpty();
        }

        @Test
        @DisplayName("whenAncestorTypeRequested_thenFolderIsTheOnlyAncestorType")
        void whenAncestorTypeRequested_thenFolderIsTheOnlyAncestorType() {
            assertThat(guard.ancestorType(ResourceType.DOCUMENT)).isEqualTo(ResourceType.FOLDER);
            assertThat(guard.ancestorType(ResourceType.FOLDER)).isEqualTo(ResourceType.FOLDER);
        }
    }

    @Nested
    @DisplayName("anti-oracle requireManage")
    class AntiOracleRequireManage {

        @Test
        @DisplayName("whenEffectiveIsNull_thenGeneric404AndNoTenantProbe")
        void whenEffectiveIsNull_thenGeneric404AndNoTenantProbe() {
            stubResolution(null);

            assertThatThrownBy(() -> guard.requireManage(subject(), ResourceType.DOCUMENT, DOCUMENT))
                    .isInstanceOfSatisfying(TenantResourceNotFoundException.class, failure -> {
                        assertThat(failure.getHttpStatus().value()).isEqualTo(404);
                        assertThat(failure.getMessage()).isEqualTo("Resource not found");
                    });
            verify(repository, never()).existsInOtherCompany(any(), any(), any());
        }

        @Test
        @DisplayName("whenEffectiveHasNoLevel_thenGeneric404")
        void whenEffectiveHasNoLevel_thenGeneric404() {
            stubResolution(new EffectivePermission(null, false, null));

            assertThatThrownBy(() -> guard.requireManage(subject(), ResourceType.DOCUMENT, DOCUMENT))
                    .isInstanceOf(TenantResourceNotFoundException.class);
        }

        @Test
        @DisplayName("whenReadWithoutManage_then403")
        void whenReadWithoutManage_then403() {
            stubResolution(new EffectivePermission(PermissionLevel.READ, false, DOCUMENT));

            assertThatThrownBy(() -> guard.requireManage(subject(), ResourceType.DOCUMENT, DOCUMENT))
                    .isInstanceOfSatisfying(NodeAccessDeniedException.class, failure -> {
                        assertThat(failure.getHttpStatus().value()).isEqualTo(403);
                        assertThat(failure.getMessage()).isEqualTo("Access denied");
                    });
        }

        @Test
        @DisplayName("whenWriteOrDeleteWithoutManage_then403AfterReadIsConfirmed")
        void whenWriteOrDeleteWithoutManage_then403AfterReadIsConfirmed() {
            for (PermissionLevel level : new PermissionLevel[]{PermissionLevel.WRITE, PermissionLevel.DELETE}) {
                stubResolution(new EffectivePermission(level, true, ROOT_FOLDER));

                assertThatThrownBy(() -> guard.requireManage(subject(), ResourceType.DOCUMENT, DOCUMENT))
                        .isInstanceOf(NodeAccessDeniedException.class);
            }
        }

        @Test
        @DisplayName("whenReadComesFromAnotherTenant_thenGeneric404EvenWithOwnReadGrant")
        void whenReadComesFromAnotherTenant_thenGeneric404EvenWithOwnReadGrant() {
            stubResolution(new EffectivePermission(PermissionLevel.READ, false, DOCUMENT));
            doReturn(true).when(repository)
                    .existsInOtherCompany(COMPANY, ResourceType.DOCUMENT, DOCUMENT);

            assertThatThrownBy(() -> guard.requireManage(subject(), ResourceType.DOCUMENT, DOCUMENT))
                    .isInstanceOfSatisfying(TenantResourceNotFoundException.class,
                            failure -> assertThat(failure.getMessage()).isEqualTo("Resource not found"));
        }

        @Test
        @DisplayName("whenManage_thenPassesWithoutTenantProbe")
        void whenManage_thenPassesWithoutTenantProbe() {
            stubResolution(new EffectivePermission(PermissionLevel.MANAGE, true, ROOT_FOLDER));

            guard.requireManage(subject(), ResourceType.DOCUMENT, DOCUMENT);

            verify(repository, never()).existsInOtherCompany(any(), any(), any());
        }

        @Test
        @DisplayName("whenTenantProbeIsNeeded_thenItIsScopedByCompanyAndResourceType")
        void whenTenantProbeIsNeeded_thenItIsScopedByCompanyAndResourceType() {
            stubResolution(new EffectivePermission(PermissionLevel.READ, false, DOCUMENT));
            doReturn(false).when(repository)
                    .existsInOtherCompany(COMPANY, ResourceType.DOCUMENT, DOCUMENT);

            assertThatThrownBy(() -> guard.requireManage(subject(), ResourceType.DOCUMENT, DOCUMENT))
                    .isInstanceOf(NodeAccessDeniedException.class);

            verify(repository).existsInOtherCompany(COMPANY, ResourceType.DOCUMENT, DOCUMENT);
        }

        @Test
        @DisplayName("whenManageOnDocument_thenResolutionUsesTheRealAncestorChain")
        void whenManageOnDocument_thenResolutionUsesTheRealAncestorChain() {
            doReturn(List.of(PARENT_FOLDER, ROOT_FOLDER))
                    .when(inheritanceReader).ancestorIds(COMPANY, ResourceType.DOCUMENT, DOCUMENT);
            doReturn(true).when(inheritanceReader).inheritPermissions(COMPANY, ResourceType.FOLDER, PARENT_FOLDER);
            doReturn(false).when(inheritanceReader).inheritPermissions(COMPANY, ResourceType.FOLDER, ROOT_FOLDER);
            doReturn(Map.of(DOCUMENT, new EffectivePermission(PermissionLevel.MANAGE, true, ROOT_FOLDER)))
                    .when(gate).resolvePage(ArgumentMatchers.any(), eq(ResourceType.DOCUMENT),
                            eq(List.of(new NodeRef(ResourceType.DOCUMENT, DOCUMENT))),
                            ArgumentMatchers.anyMap());

            guard.requireManage(subject(), ResourceType.DOCUMENT, DOCUMENT);

            verify(gate).resolvePage(ArgumentMatchers.any(), eq(ResourceType.DOCUMENT),
                    eq(List.of(new NodeRef(ResourceType.DOCUMENT, DOCUMENT))),
                    eq(Map.of(DOCUMENT, List.of(new PathNode(PARENT_FOLDER, 1, true),
                            new PathNode(ROOT_FOLDER, 2, false)))));
        }
    }

    @Nested
    @DisplayName("subject resolution")
    class SubjectResolution {

        @Test
        @DisplayName("whenActorIsActive_thenSubjectCarriesItsGroups")
        void whenActorIsActive_thenSubjectCarriesItsGroups() {
            doReturn(List.of(GROUP)).when(membershipQuery).findActiveGroupIds(ACTOR);

            assertThat(guard.subjectOf(COMPANY, ACTOR))
                    .isEqualTo(new NodeSubject(COMPANY, ACTOR, List.of(GROUP)));
        }

        @Test
        @DisplayName("whenScopeIsIncomplete_thenGeneric404")
        void whenScopeIsIncomplete_thenGeneric404() {
            assertThatThrownBy(() -> guard.subjectOf(null, ACTOR))
                    .isInstanceOfSatisfying(TenantResourceNotFoundException.class,
                            failure -> assertThat(failure.getMessage()).isEqualTo("Resource not found"));
            assertThatThrownBy(() -> guard.subjectOf(COMPANY, null))
                    .isInstanceOf(TenantResourceNotFoundException.class);
        }
    }

    /** An absent effective permission is expressed as a resolution without the node, never as a null value. */
    private void stubResolution(EffectivePermission effective) {
        doReturn(List.of(PARENT_FOLDER, ROOT_FOLDER))
                .when(inheritanceReader).ancestorIds(COMPANY, ResourceType.DOCUMENT, DOCUMENT);
        if (effective == null) {
            doReturn(Map.of()).when(gate)
                    .resolvePage(ArgumentMatchers.any(), eq(ResourceType.DOCUMENT), any(), any());
            return;
        }
        doReturn(Map.of(DOCUMENT, effective)).when(gate)
                .resolvePage(ArgumentMatchers.any(), eq(ResourceType.DOCUMENT), any(), any());
    }

    private NodeSubject subject() {
        return new NodeSubject(COMPANY, ACTOR, List.of());
    }
}
