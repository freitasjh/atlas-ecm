package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.AclCapabilities;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclPayloadContract;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionDeleteCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand.GrantCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectRef;
import br.com.fusionlf.ecm.accesscontrol.api.exception.LastManageRequiredException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.RootBaselineRequiredException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.RootImmutableInheritanceException;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootNodeAwareness;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * BE-01 / BE-02 - the write policy of the tenant root (ADR-023).
 *
 * <p>The guard asks the {@link RootNodeAwareness} port the one question the root answer needs
 * ("is this node the tenant root?") and then applies the same question the readiness reader applies
 * ("does a MANAGE of an <b>identifiable and active</b> subject survive?"). The two are the same
 * policy expressed on two sides of the write/read boundary, which is the only thing that keeps the
 * system from accepting a state its own reader calls dead.</p>
 */
@ExtendWith(MockitoExtension.class)
class RootWriteGuardTest {

    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final UUID ROOT_ID = UUID.randomUUID();
    private static final UUID FOLDER_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID SUBJECT_ID = UUID.randomUUID();
    private static final UUID SUBJECT_USER_ID = UUID.randomUUID();
    private static final UUID GROUP_ID = UUID.randomUUID();
    private static final UUID BLOCKED_ID = UUID.randomUUID();
    private static final UUID BLOCKED_USER_ID = UUID.randomUUID();
    private static final UUID INACTIVE_GROUP_ID = UUID.randomUUID();
    private static final UUID OTHER_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();
    private static final String KEY = "root-write-guard-0001";

    @Mock
    private RootNodeAwareness rootAwareness;
    @Mock
    private CompanyUserService companyUserService;
    @Mock
    private GroupService groupService;

    @InjectMocks
    private RootWriteGuard guard;

    // ------------------------------------------------------------------ BE-01

    @Test
    @DisplayName("BE-01: on the root, EVERYONE as the only MANAGE is 409 LAST_MANAGE_REQUIRED")
    void whenRootReplaceWithOnlyEveryoneManage_thenLastManageRequired() {
        stubRoot();

        assertThatThrownBy(() -> requireRootKeeps(everyoneManage()))
                .isInstanceOf(LastManageRequiredException.class)
                .satisfies(error -> assertThat(((LastManageRequiredException) error).getHttpStatus().value())
                        .isEqualTo(409))
                .satisfies(error -> assertThat(error.getMessage()).isEqualTo("LAST_MANAGE_REQUIRED"));
    }

    @Test
    @DisplayName("BE-01: EVERYONE MANAGE beside an ACTIVE identifiable MANAGE is accepted")
    void whenRootReplaceKeepsActiveIdentifiableManage_thenAccepted() {
        stubRoot();
        stubActiveMembership(SUBJECT_ID, SUBJECT_USER_ID);

        assertThatCode(() -> requireRootKeeps(everyoneManage(), userManage(SUBJECT_ID)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("BE-01: EVERYONE MANAGE beside an ACTIVE group MANAGE is accepted")
    void whenRootReplaceKeepsActiveGroupManage_thenAccepted() {
        stubRoot();
        stubActiveGroup(GROUP_ID);

        assertThatCode(() -> requireRootKeeps(everyoneManage(), groupManage(GROUP_ID)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("BE-01b: a MANAGE held only by a BLOCKED membership is refused")
    void whenRootReplaceKeepsOnlyBlockedMembershipManage_thenLastManageRequired() {
        stubRoot();
        stubBlockedMembership(BLOCKED_ID, BLOCKED_USER_ID);

        assertThatThrownBy(() -> requireRootKeeps(everyoneManage(), userManage(BLOCKED_ID)))
                .isInstanceOf(LastManageRequiredException.class);
    }

    @Test
    @DisplayName("BE-01b: a MANAGE held only by a membership whose user is globally BLOCKED is refused")
    void whenRootReplaceKeepsOnlyGloballyBlockedUserManage_thenLastManageRequired() {
        stubRoot();
        stubMembership(SUBJECT_ID, SUBJECT_USER_ID, CompanyUserStatus.ACTIVE);
        stubGlobalUser(SUBJECT_USER_ID, UserStatus.BLOCKED_GLOBAL);

        assertThatThrownBy(() -> requireRootKeeps(everyoneManage(), userManage(SUBJECT_ID)))
                .isInstanceOf(LastManageRequiredException.class);
    }

    @Test
    @DisplayName("BE-01b: a MANAGE held only by an INACTIVE group is refused")
    void whenRootReplaceKeepsOnlyInactiveGroupManage_thenLastManageRequired() {
        stubRoot();
        stubGroup(INACTIVE_GROUP_ID, GroupStatus.INACTIVE);

        assertThatThrownBy(() -> requireRootKeeps(everyoneManage(), groupManage(INACTIVE_GROUP_ID)))
                .isInstanceOf(LastManageRequiredException.class);
    }

    @Test
    @DisplayName("BE-01: an empty payload on the root is refused - it would leave no MANAGE at all")
    void whenRootReplaceWithNoGrants_thenLastManageRequired() {
        stubRoot();

        assertThatThrownBy(() -> requireRootKeeps())
                .isInstanceOf(LastManageRequiredException.class);
    }

    @Test
    @DisplayName("BE-01: off the root the payload is not the root's business")
    void whenNonRootReplaceWithOnlyEveryoneManage_thenNotGuarded() {
        stubNotRoot();

        assertThatCode(() -> requireRootKeeps(everyoneManage())).doesNotThrowAnyException();
        verify(companyUserService, never()).findByIdAndCompanyId(any(), any());
        verify(groupService, never()).findByIdAndCompany(any(), any());
    }

    @Test
    @DisplayName("BE-01: EVERYONE without MANAGE is not the root's business either (409 by the sibling guard)")
    void whenRootReplaceWithEveryoneWithoutManage_thenGuarded() {
        stubRoot();

        assertThatThrownBy(() -> requireRootKeeps(
                GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.READ))))
                .isInstanceOf(LastManageRequiredException.class);
    }

    // ------------------------------------------------------------------ BE-02

    @Test
    @DisplayName("BE-02: inherit=true on the root is 422 ROOT_IMMUTABLE")
    void whenRootSetInheritanceTrue_thenRootImmutable() {
        stubRoot();

        assertThatThrownBy(() -> guard.requireRootInheritanceClosed(
                COMPANY_ID, ResourceType.FOLDER, ROOT_ID, true))
                .isInstanceOf(RootImmutableInheritanceException.class)
                .satisfies(error -> assertThat(((RootImmutableInheritanceException) error).getHttpStatus().value())
                        .isEqualTo(422))
                .satisfies(error -> assertThat(error.getMessage()).isEqualTo("ROOT_IMMUTABLE"));
    }

    @Test
    @DisplayName("BE-02: inherit=false is a no-op that never asks whether the node is the root")
    void whenRootSetInheritanceFalse_thenAcceptedWithoutAskingThePort() {
        assertThatCode(() -> guard.requireRootInheritanceClosed(
                COMPANY_ID, ResourceType.FOLDER, ROOT_ID, false)).doesNotThrowAnyException();
        verifyNoInteractions(rootAwareness);
    }

    @Test
    @DisplayName("BE-02: inherit=true on a non-root folder is untouched")
    void whenNonRootSetInheritanceTrue_thenAccepted() {
        stubRootAware(ResourceType.FOLDER, FOLDER_ID, false);

        assertThatCode(() -> guard.requireRootInheritanceClosed(
                COMPANY_ID, ResourceType.FOLDER, FOLDER_ID, true)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("BE-02: the root is decided by the port, so a DOCUMENT can never be one")
    void whenDocumentType_thenPortDecidesAndGuardFollows() {
        stubRootAware(ResourceType.DOCUMENT, ROOT_ID, true);

        assertThatThrownBy(() -> guard.requireRootInheritanceClosed(
                COMPANY_ID, ResourceType.DOCUMENT, ROOT_ID, true))
                .isInstanceOf(RootImmutableInheritanceException.class);
    }

    // ------------------------------------------------------------------ P4: the removal pipeline

    /**
     * The second writer of {@code node_grant}. The predicate is the SAME one as BE-01's — that is
     * the point of these tests: a copy of the rule in a second method is how the two halves drift,
     * so every case here re-uses the same subject fixtures the replace path uses.
     */
    @Test
    @DisplayName("P4: on the root, removing the last identifiable MANAGE is 409 even with EVERYONE left")
    void whenRootRemovalLeavesEveryoneAsOnlyManage_thenLastManageRequired() {
        stubRoot();
        NodeGrantEntity removed = userManageGrant(SUBJECT_ID);
        NodeGrantEntity everyone = everyoneManageGrant();

        assertThatThrownBy(() -> guard.requireRootKeepsIdentifiableManageAfterRemoval(
                deleteCommand(), removed, () -> List.of(removed, everyone)))
                .isInstanceOf(LastManageRequiredException.class)
                .satisfies(error -> assertThat(((LastManageRequiredException) error).getHttpStatus().value())
                        .isEqualTo(409))
                .satisfies(error -> assertThat(error.getMessage()).isEqualTo("LAST_MANAGE_REQUIRED"));
    }

    @Test
    @DisplayName("P4: removing a MANAGE that leaves another ACTIVE identifiable one is accepted")
    void whenRootRemovalKeepsActiveIdentifiableManage_thenAccepted() {
        stubRoot();
        // The SURVIVOR is the one that has to be active - stubbing the removed subject would leave
        // the guard asking about a membership it is not allowed to accept, and the test would pass
        // for the wrong reason.
        stubActiveMembership(OTHER_ID, OTHER_USER_ID);
        NodeGrantEntity removed = userManageGrant(SUBJECT_ID);
        NodeGrantEntity other = userManageGrant(OTHER_ID);

        assertThatCode(() -> guard.requireRootKeepsIdentifiableManageAfterRemoval(
                deleteCommand(), removed, () -> List.of(removed, other))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("P4: a MANAGE left only by a BLOCKED membership is refused, exactly like the replace")
    void whenRootRemovalLeavesOnlyBlockedMembershipManage_thenLastManageRequired() {
        stubRoot();
        stubBlockedMembership(BLOCKED_ID, BLOCKED_USER_ID);
        NodeGrantEntity removed = userManageGrant(SUBJECT_ID);
        NodeGrantEntity blocked = userManageGrant(BLOCKED_ID);

        assertThatThrownBy(() -> guard.requireRootKeepsIdentifiableManageAfterRemoval(
                deleteCommand(), removed, () -> List.of(removed, blocked, everyoneManageGrant())))
                .isInstanceOf(LastManageRequiredException.class);
    }

    @Test
    @DisplayName("P4: a removal that is not a MANAGE never reads the sibling set and never asks the port")
    void whenRemovalIsNotManage_thenNothingIsAskedAndNothingIsRefused() {
        NodeGrantEntity removed = userManageGrant(SUBJECT_ID);
        removed.setLevel(PermissionLevel.READ.value());

        assertThatCode(() -> guard.requireRootKeepsIdentifiableManageAfterRemoval(
                deleteCommand(), removed, () -> {
                    throw new AssertionError("a non-MANAGE removal must not read the sibling set");
                })).doesNotThrowAnyException();

        // The supplier is not even built into a call: removing a READ grant cannot change who
        // manages the root, so a refusal here would make a no-op write on an already-broken tenant
        // an error, and the lockout permanent.
        verifyNoInteractions(rootAwareness);
    }

    @Test
    @DisplayName("P4: off the root the sibling set is not read at all")
    void whenNonRootRemoval_thenTheSiblingSetIsNeverRead() {
        stubNotRoot();

        assertThatCode(() -> guard.requireRootKeepsIdentifiableManageAfterRemoval(
                deleteCommand(), userManageGrant(SUBJECT_ID), () -> {
                    throw new AssertionError("off the root the root rule must not cost a query");
                })).doesNotThrowAnyException();
    }

    // ------------------------------------------------------------------ BE-04b
    //
    // SPEC §12.8: the replace path preserves the system baseline unconditionally and answers 200 —
    // there is no 409 on that path (a guard there could only fire on a hardcoded `false`). The 409
    // belongs to the explicit removal below, and the preservation property is pinned by IT
    // (RootSystemBaselineIT).

    @Test
    @DisplayName("BE-04b: deleting the baseline grant of the root is 409 ROOT_BASELINE_REQUIRED")
    void whenDeleteBaselineGrant_then409() {
        stubRoot();

        assertThatThrownBy(() -> guard.requireBaselineNotRemoved(deleteCommand(), baselineGrant()))
                .isInstanceOf(RootBaselineRequiredException.class)
                .satisfies(error -> assertThat(error.getMessage()).isEqualTo("ROOT_BASELINE_REQUIRED"));
    }

    @Test
    @DisplayName("BE-04b: deleting a non-system grant is not this guard's business (no root lookup at all)")
    void whenDeleteNonSystemGrant_thenAccepted() {
        assertThatCode(() -> guard.requireBaselineNotRemoved(deleteCommand(), userManageGrant(SUBJECT_ID)))
                .doesNotThrowAnyException();

        verifyNoInteractions(rootAwareness);
    }

    // ------------------------------------------------------------------ stubs

    private void stubRoot() {
        doReturn(true).when(rootAwareness)
                .isTenantRoot(COMPANY_ID, ResourceType.FOLDER, ROOT_ID);
    }

    /** The port's own answer, not the guard's: what the coordinate knows, node by node. */
    private void stubRootAware(ResourceType type, UUID id, boolean isRoot) {
        doReturn(isRoot).when(rootAwareness).isTenantRoot(COMPANY_ID, type, id);
    }

    private void stubNotRoot() {
        stubRootAware(ResourceType.FOLDER, ROOT_ID, false);
    }

    private void stubActiveMembership(UUID companyUserId, UUID userId) {
        stubMembership(companyUserId, userId, CompanyUserStatus.ACTIVE);
        stubGlobalUser(userId, UserStatus.ACTIVE);
    }

    /**
     * A blocked membership, and NOTHING ELSE stubbed: the guard short-circuits on the membership
     * status, so the global user is never asked. That is also the point - the blocked membership
     * alone has to be enough, which is why there is no user stub here to make the test pass for a
     * second reason. The global block is covered on its own, by
     * {@code whenRootReplaceKeepsOnlyGloballyBlockedUserManage_thenLastManageRequired}.
     */
    private void stubBlockedMembership(UUID companyUserId, UUID userId) {
        stubMembership(companyUserId, userId, CompanyUserStatus.BLOCKED);
    }

    private void stubMembership(UUID companyUserId, UUID userId, CompanyUserStatus status) {
        CompanyUser record = new CompanyUser();
        record.setId(companyUserId);
        record.setCompanyId(COMPANY_ID);
        record.setUserId(userId);
        record.setStatus(status);
        doReturn(Optional.of(record)).when(companyUserService)
                .findByIdAndCompanyId(companyUserId, COMPANY_ID);
    }

    private void stubGlobalUser(UUID userId, UserStatus status) {
        User user = new User();
        user.setId(userId);
        user.setGlobalStatus(status);
        doReturn(user).when(companyUserService).resolveUser(userId);
    }

    private void stubActiveGroup(UUID groupId) {
        stubGroup(groupId, GroupStatus.ACTIVE);
    }

    private void stubGroup(UUID groupId, GroupStatus status) {
        Group group = new Group();
        group.setId(groupId);
        group.setCompanyId(COMPANY_ID);
        group.setStatus(status);
        doReturn(Optional.of(group)).when(groupService)
                .findByIdAndCompany(groupId, COMPANY_ID);
    }

    private GrantCommand everyoneManage() {
        return GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.MANAGE));
    }

    private GrantCommand userManage(UUID companyUserId) {
        return GrantCommand.of(SubjectRef.ofUser(companyUserId), AclCapabilities.upTo(PermissionLevel.MANAGE));
    }

    private GrantCommand groupManage(UUID groupId) {
        return GrantCommand.of(SubjectRef.ofGroup(groupId), AclCapabilities.upTo(PermissionLevel.MANAGE));
    }

    /**
     * The two arguments are never written out separately: a guard call that passed a grant list
     * different from the command's own would test a payload the service never builds.
     */
    private void requireRootKeeps(GrantCommand... grants) {
        PermissionReplaceCommand command = new PermissionReplaceCommand(COMPANY_ID, ResourceType.FOLDER, ROOT_ID,
                ACTOR_ID, KEY, AclPayloadContract.CANONICAL, Boolean.TRUE, List.of(grants));
        guard.requireRootKeepsIdentifiableManage(command, command.grants());
    }

    private NodeGrantEntity baselineGrant() {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(COMPANY_ID);
        entity.setResourceType(ResourceType.FOLDER);
        entity.setResourceId(ROOT_ID);
        entity.setSubjectEveryone(true);
        entity.setLevel(PermissionLevel.WRITE.value());
        entity.setGrantOrigin(GrantOrigin.ROOT_BASELINE);
        return entity;
    }

    private PermissionDeleteCommand deleteCommand() {
        return new PermissionDeleteCommand(COMPANY_ID, ResourceType.FOLDER, ROOT_ID,
                userManageGrant(SUBJECT_ID).getId(), ACTOR_ID, "root-write-guard-delete-0001",
                AclPayloadContract.CANONICAL);
    }

    private NodeGrantEntity userManageGrant(UUID companyUserId) {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(COMPANY_ID);
        entity.setResourceType(ResourceType.FOLDER);
        entity.setResourceId(ROOT_ID);
        entity.setSubjectUserId(companyUserId);
        entity.setLevel(PermissionLevel.MANAGE.value());
        return entity;
    }

    private NodeGrantEntity everyoneManageGrant() {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(COMPANY_ID);
        entity.setResourceType(ResourceType.FOLDER);
        entity.setResourceId(ROOT_ID);
        entity.setSubjectEveryone(true);
        entity.setLevel(PermissionLevel.MANAGE.value());
        return entity;
    }
}
