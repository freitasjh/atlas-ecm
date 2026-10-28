package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AclGateImplTest {

    @Mock
    private NodeGrantRepository repository;
    @Mock
    private br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader inheritanceReader;
    @Mock
    private AclMembershipStatusProvider membershipStatusProvider;

    private AclGateImpl gate;

    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID COMPANY_USER = UUID.randomUUID();
    private static final UUID NODE = UUID.randomUUID();
    private static final UUID GROUP = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        gate = new AclGateImpl(repository, inheritanceReader, membershipStatusProvider, true);
        org.mockito.Mockito.lenient().doReturn(true).when(inheritanceReader)
                .inheritPermissions(COMPANY, ResourceType.DOCUMENT, NODE);
        org.mockito.Mockito.lenient().doReturn(true).when(membershipStatusProvider)
                .isActive(COMPANY, COMPANY_USER);
    }

    @Test
    void whenLoadWithValidSnapshot_thenReturnsDirectReadContext() {
        doReturn(List.of(userGrant(NODE, PermissionLevel.READ))).when(repository)
                .findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        EffectivePermission result = gate.load(subject(), ResourceType.DOCUMENT, NODE, List.of());

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isFalse();
        verify(inheritanceReader).inheritPermissions(COMPANY, ResourceType.DOCUMENT, NODE);
    }

    @Test
    void whenRequireWithActiveMembershipAndRead_thenPasses() {
        doReturn(List.of(userGrant(NODE, PermissionLevel.READ))).when(repository)
                .findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        gate.require(subject(), ResourceType.DOCUMENT, NODE, List.of(), PermissionLevel.READ);

        verify(membershipStatusProvider).isActive(COMPANY, COMPANY_USER);
    }

    @Test
    void whenRequireWithBlockedOrRemovedMembership_thenReturnsGeneric404() {
        doReturn(false).when(membershipStatusProvider).isActive(COMPANY, COMPANY_USER);

        assertThatThrownBy(() -> gate.require(subject(), ResourceType.DOCUMENT, NODE, List.of(),
                PermissionLevel.READ))
                .isInstanceOf(TenantResourceNotFoundException.class)
                .hasMessage("Resource not found");
        verifyNoInteractions(repository, inheritanceReader);
    }

    @Test
    void whenRequireWithNoRead_thenReturnsGeneric404() {
        doReturn(List.of()).when(repository).findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        assertThatThrownBy(() -> gate.require(subject(), ResourceType.DOCUMENT, NODE, List.of(),
                PermissionLevel.READ))
                .isInstanceOf(TenantResourceNotFoundException.class)
                .hasMessage("Resource not found");
    }

    @Test
    void whenRequireWithReadButMissingManage_thenReturns403() {
        doReturn(List.of(userGrant(NODE, PermissionLevel.READ))).when(repository)
                .findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        assertThatThrownBy(() -> gate.require(subject(), ResourceType.DOCUMENT, NODE, List.of(),
                PermissionLevel.MANAGE))
                .isInstanceOf(NodeAccessDeniedException.class);
    }

    @Test
    void whenSubjectHasNoCompany_thenReturnsGeneric404BeforeRepository() {
        NodeSubject subject = new NodeSubject(null, COMPANY_USER, List.of());

        assertThatThrownBy(() -> gate.require(subject, ResourceType.DOCUMENT, NODE, List.of(),
                PermissionLevel.READ))
                .isInstanceOf(TenantResourceNotFoundException.class);
        verifyNoInteractions(repository, inheritanceReader, membershipStatusProvider);
    }

    @Test
    void whenForeignCompanyGrantExists_thenReturnsGeneric404() {
        NodeSubject subject = new NodeSubject(UUID.randomUUID(), COMPANY_USER, List.of());
        doReturn(true).when(membershipStatusProvider).isActive(subject.companyId(), COMPANY_USER);
        doReturn(List.of(userGrant(NODE, PermissionLevel.MANAGE))).when(repository)
                .findByResourceIdsInAndCompany(subject.companyId(), List.of(NODE));

        assertThatThrownBy(() -> gate.require(subject, ResourceType.DOCUMENT, NODE, List.of(),
                PermissionLevel.READ))
                .isInstanceOf(TenantResourceNotFoundException.class);
    }

    @Test
    void whenMembershipProviderFails_thenReturns503FailClosed() {
        doThrow(new IllegalStateException("database unavailable")).when(membershipStatusProvider)
                .isActive(COMPANY, COMPANY_USER);

        assertThatThrownBy(() -> gate.require(subject(), ResourceType.DOCUMENT, NODE, List.of(),
                PermissionLevel.READ))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
        verifyNoInteractions(repository, inheritanceReader);
    }

    @Test
    void whenRepositoryFails_thenReturns503FailClosed() {
        doThrow(new IllegalStateException("database unavailable")).when(repository)
                .findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        assertThatThrownBy(() -> gate.load(subject(), ResourceType.DOCUMENT, NODE, List.of()))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
    }

    @Test
    void whenAncestorSnapshotIsMissing_thenReturns503() {
        assertThatThrownBy(() -> gate.load(subject(), ResourceType.DOCUMENT, NODE, null))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
        verifyNoInteractions(repository, inheritanceReader);
    }

    @Test
    void whenAncestorSnapshotContainsNull_thenReturns503() {
        List<PathNode> invalid = java.util.Arrays.asList(new PathNode(UUID.randomUUID(), 1, true), null);

        assertThatThrownBy(() -> gate.load(subject(), ResourceType.DOCUMENT, NODE, invalid))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503));
    }

    @Test
    void whenDRAFTPermissionIsInherited_thenContextMarksItInherited() {
        UUID ancestor = UUID.randomUUID();
        doReturn(List.of(userGrant(ancestor, PermissionLevel.READ))).when(repository)
                .findByResourceIdsInAndCompany(COMPANY, List.of(NODE, ancestor));

        EffectivePermission result = gate.load(subject(), ResourceType.DOCUMENT, NODE,
                List.of(new PathNode(ancestor, 1, true)));

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isTrue();
    }

    @Test
    void whenDRAFTPermissionIsDirect_thenContextMarksItDirect() {
        doReturn(List.of(userGrant(NODE, PermissionLevel.READ))).when(repository)
                .findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        EffectivePermission result = gate.load(subject(), ResourceType.DOCUMENT, NODE, List.of());

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isFalse();
    }

    @Test
    void whenGroupIsActive_thenGroupGrantCanResolve() {
        NodeSubject subject = new NodeSubject(COMPANY, COMPANY_USER, List.of(GROUP));
        NodeGrantEntity groupGrant = new NodeGrantEntity();
        groupGrant.setCompanyId(COMPANY);
        groupGrant.setResourceType(ResourceType.DOCUMENT);
        groupGrant.setResourceId(NODE);
        groupGrant.setSubjectGroupId(GROUP);
        groupGrant.setLevel(PermissionLevel.READ.value());
        doReturn(List.of(groupGrant)).when(repository).findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        EffectivePermission result = gate.load(subject, ResourceType.DOCUMENT, NODE, List.of());

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
    }

    @Test
    void whenGroupIsNotActive_thenGroupGrantCannotResolve() {
        NodeGrantEntity groupGrant = new NodeGrantEntity();
        groupGrant.setCompanyId(COMPANY);
        groupGrant.setResourceType(ResourceType.DOCUMENT);
        groupGrant.setResourceId(NODE);
        groupGrant.setSubjectGroupId(GROUP);
        groupGrant.setLevel(PermissionLevel.MANAGE.value());
        doReturn(List.of(groupGrant)).when(repository).findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        EffectivePermission result = gate.load(subject(), ResourceType.DOCUMENT, NODE, List.of());

        assertThat(result.level()).isNull();
    }

    @Test
    @DisplayName("B5.3 phantom UUID: batch node without inheritance flag fails closed (503), never permissive")
    void whenBatchInheritanceFlagIsMissingForPhantomNode_thenReturns503() {
        UUID phantom = UUID.randomUUID();
        doReturn(java.util.Map.of(NODE, true)).when(inheritanceReader)
                .inheritPermissionsBatch(org.mockito.ArgumentMatchers.eq(COMPANY),
                        org.mockito.ArgumentMatchers.eq(ResourceType.DOCUMENT),
                        org.mockito.ArgumentMatchers.any());

        assertThatThrownBy(() -> gate.resolvePage(subject(), ResourceType.DOCUMENT,
                List.of(new br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef(
                                ResourceType.DOCUMENT, NODE),
                        new br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef(
                                ResourceType.DOCUMENT, phantom)),
                java.util.Map.of(NODE, List.of(), phantom, List.of())))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(503))
                .hasMessage("ACL inheritance snapshot is incomplete");
    }

    @Test
    @DisplayName("B5.3 batch: exactly one grant query for a 100-node window")
    void whenBatchHas100Nodes_thenSingleGrantQuery() {
        java.util.List<br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef> refs = new java.util.ArrayList<>();
        java.util.Map<UUID, List<PathNode>> chains = new java.util.LinkedHashMap<>();
        java.util.Map<UUID, Boolean> flags = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 100; i++) {
            UUID id = UUID.randomUUID();
            refs.add(new br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef(ResourceType.DOCUMENT, id));
            chains.put(id, List.of());
            flags.put(id, true);
        }
        doReturn(java.util.Map.copyOf(flags)).when(inheritanceReader)
                .inheritPermissionsBatch(COMPANY, ResourceType.DOCUMENT, refs.stream()
                        .map(br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef::id).toList());
        doReturn(List.of()).when(repository).findByResourceIdsInAndCompany(eq(COMPANY), anyList());

        java.util.Map<UUID, EffectivePermission> result = gate.resolvePage(subject(),
                ResourceType.DOCUMENT, refs, chains);

        assertThat(result).hasSize(100);
        verify(repository, times(1)).findByResourceIdsInAndCompany(eq(COMPANY), anyList());
    }

    @Test
    @DisplayName("BE-18: including-deleted variant reads the flag through the including-deleted reader only")
    void whenIncludingDeletedVariant_thenUsesIncludingDeletedReader() {
        doReturn(true).when(inheritanceReader)
                .inheritPermissionsIncludingDeleted(COMPANY, ResourceType.DOCUMENT, NODE);
        doReturn(List.of(userGrant(NODE, PermissionLevel.READ))).when(repository)
                .findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        EffectivePermission result = gate.loadIncludingDeletedTarget(subject(),
                ResourceType.DOCUMENT, NODE, List.of());

        assertThat(result.level()).isEqualTo(PermissionLevel.READ);
        assertThat(result.inherited()).isFalse();
        verify(inheritanceReader, times(1))
                .inheritPermissionsIncludingDeleted(COMPANY, ResourceType.DOCUMENT, NODE);
        verify(inheritanceReader, never()).inheritPermissions(any(), any(), any());
    }

    @Test
    @DisplayName("BE-18: load keeps the filtered reader (parity for every other caller)")
    void whenLoad_thenKeepsFilteredReader() {
        doReturn(List.of(userGrant(NODE, PermissionLevel.READ))).when(repository)
                .findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        gate.load(subject(), ResourceType.DOCUMENT, NODE, List.of());

        verify(inheritanceReader, times(1)).inheritPermissions(COMPANY, ResourceType.DOCUMENT, NODE);
        verify(inheritanceReader, never()).inheritPermissionsIncludingDeleted(any(), any(), any());
    }

    @Test
    @DisplayName("BE-18: empty effective permission -> null level, never 503")
    void whenIncludingDeletedVariantHasNoGrant_thenReturnsEmptyContextNever503() {
        doReturn(true).when(inheritanceReader)
                .inheritPermissionsIncludingDeleted(COMPANY, ResourceType.DOCUMENT, NODE);
        doReturn(List.of()).when(repository).findByResourceIdsInAndCompany(COMPANY, List.of(NODE));

        EffectivePermission result = gate.loadIncludingDeletedTarget(subject(),
                ResourceType.DOCUMENT, NODE, List.of());

        assertThat(result).isNotNull();
        assertThat(result.level()).isNull();
    }

    @Test
    @DisplayName("BE-18: the same dependency guards answer the same 503 map on both variants")
    void whenDependenciesMissing_thenBothVariantsThrow503() {
        List<AclGateImpl> broken = List.of(
                new AclGateImpl(null, inheritanceReader, membershipStatusProvider, true),
                new AclGateImpl(repository, null, membershipStatusProvider, true),
                new AclGateImpl(repository, inheritanceReader, null, true),
                new AclGateImpl(repository, inheritanceReader, membershipStatusProvider, false));

        for (AclGateImpl gate : broken) {
            BaseException loadError = errorOf(() -> gate.load(subject(),
                    ResourceType.DOCUMENT, NODE, List.of()));
            BaseException includingDeletedError = errorOf(() -> gate.loadIncludingDeletedTarget(subject(),
                    ResourceType.DOCUMENT, NODE, List.of()));

            assertThat(loadError.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(includingDeletedError.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(includingDeletedError.getMessage()).isEqualTo(loadError.getMessage());
        }
    }

    private static BaseException errorOf(Runnable call) {
        try {
            call.run();
        } catch (BaseException e) {
            return e;
        }
        throw new AssertionError("expected a BaseException");
    }

    private NodeSubject subject() {
        return new NodeSubject(COMPANY, COMPANY_USER, List.of());
    }

    private NodeGrantEntity userGrant(UUID resourceId, PermissionLevel level) {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setCompanyId(COMPANY);
        entity.setResourceType(ResourceType.DOCUMENT);
        entity.setResourceId(resourceId);
        entity.setSubjectUserId(COMPANY_USER);
        entity.setLevel(level.value());
        return entity;
    }
}
