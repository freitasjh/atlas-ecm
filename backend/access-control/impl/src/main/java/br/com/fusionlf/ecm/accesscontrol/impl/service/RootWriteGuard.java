package br.com.fusionlf.ecm.accesscontrol.impl.service;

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
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * BE-01 + BE-02 — the write policy of the tenant root, in ONE class with TWO methods
 * (ADR-023, {@code acl-root-everyone-permissao-perdida}).
 *
 * <h2>Why this class exists at all</h2>
 * <p>The P0 was not one bug: the writer asked "does the payload carry {@code MANAGE}?" while the
 * reader asked "does an <b>identifiable and active</b> subject carry {@code MANAGE} on the root?".
 * Two questions, one invariant, and a state the first accepted that the second called a dead tenant
 * for <em>every</em> user of it. Fixing it at each call site would have written the same rule twice
 * and let the copies drift; so the rule lives here, once, and the two call sites ask.</p>
 *
 * <h2>Why two methods and not one</h2>
 * <p>There is no single call site of {@code isTenantRoot} in production, and there cannot be: BE-01
 * and BE-02 are two pipelines over two aggregates ({@code node_grant} and
 * {@code folders.inherit_permissions}), so they cannot be fused. What is shared is the DECISION and
 * the POLICY — both are "is this the root, and may this write stand" — and both live in this class.
 * A third write path that touches the root must come through here; the static check that keeps it
 * honest is the reason {@code RootNodeAwareness} alone is not enough (a boolean port cannot stop a
 * developer from skipping it).</p>
 *
 * <h2>The invariant</h2>
 * <p>{@code EVERYONE} MAY carry {@code MANAGE} on the root, and MAY NOT be its only carrier. The
 * reader ({@code RootAccessStateReaderImpl}) is deliberately left untouched: it keeps
 * {@code subject_everyone = FALSE} and the two {@code = 'ACTIVE'} branches, and this class answers
 * the same question from the other side, so the state the writer refuses is exactly the state the
 * reader rejects. Presence alone is not enough either — a {@code MANAGE} held only by a
 * {@code BLOCKED} membership is indistinguishable, to the reader, from no {@code MANAGE} at all.</p>
 */
@Service
public class RootWriteGuard {

    private static final Logger log = LoggerFactory.getLogger(RootWriteGuard.class);

    private final RootNodeAwareness rootNodeAwareness;
    private final CompanyUserService companyUserService;
    private final GroupService groupService;

    public RootWriteGuard(RootNodeAwareness rootNodeAwareness,
                          CompanyUserService companyUserService,
                          GroupService groupService) {
        this.rootNodeAwareness = Objects.requireNonNull(rootNodeAwareness, "rootNodeAwareness must not be null");
        this.companyUserService = Objects.requireNonNull(companyUserService, "companyUserService must not be null");
        this.groupService = Objects.requireNonNull(groupService, "groupService must not be null");
    }

    /**
     * BE-01. Refuses a replace that would leave the tenant root with no {@code MANAGE} held by an
     * <b>identifiable and active</b> subject — {@code 409 LAST_MANAGE_REQUIRED}, the same answer the
     * closed-node guard already gives, because it is the same fact: the node would be left
     * unmanageable.
     *
     * <p>Called as the FIRST instruction of {@code requireLastManage}, before the
     * {@code if (inherit) return;} early exit: a root whose inheritance is (wrongly) open still
     * needs this rule, and an inheriting node's early exit would otherwise skip it.</p>
     *
     * <p>Non-root nodes are none of this method's business: {@code EVERYONE} as the sole
     * {@code MANAGE} of an ordinary folder is severe public exposure — a real problem with a
     * different repair — not a tenant-wide lockout, and the panel's own gate is where that decision
     * is confirmed.</p>
     */
    public void requireRootKeepsIdentifiableManage(PermissionReplaceCommand command, List<GrantCommand> requested) {
        if (command == null) {
            return;
        }
        if (!isTenantRoot(command.companyId(), command.resourceType(), command.resourceId())) {
            return;
        }
        List<GrantCommand> grants = requested == null ? List.of() : requested;
        for (GrantCommand grant : grants) {
            if (grant == null || grant.capabilities() == null || grant.subject() == null) {
                continue;
            }
            if (grant.capabilities().level() != PermissionLevel.MANAGE) {
                continue;
            }
            if (isActiveIdentifiableManage(command.companyId(), grant.subject())) {
                return;
            }
        }
        log.info("acl_action=ROOT_LAST_MANAGE_REFUSED companyId={} resourceType={} resourceId={} grants={}",
                command.companyId(), command.resourceType(), command.resourceId(), grants.size());
        throw new LastManageRequiredException();
    }

    /**
     * BE-02. Refuses reopening the tenant root's inheritance — {@code 422 ROOT_IMMUTABLE}, the
     * literal the document aggregate already answers for a rename/move/delete of the root.
     *
     * <p>Closing an already closed root is a no-op and is never refused: it is the documented
     * recovery for a tenant a previous batch already broke, and a guard that refused the repair
     * would turn a recoverable lockout into a permanent one. That is also why {@code inherit=false}
     * does not consult the port at all — a broken coordinate must not be able to reject the write
     * that undoes the damage.</p>
     */
    public void requireRootInheritanceClosed(UUID companyId, ResourceType type, UUID resourceId, boolean inherit) {
        if (!inherit) {
            return;
        }
        if (!isTenantRoot(companyId, type, resourceId)) {
            return;
        }
        log.info("acl_action=ROOT_INHERITANCE_REFUSED companyId={} resourceType={} resourceId={}",
                companyId, type, resourceId);
        throw new RootImmutableInheritanceException();
    }

    /**
     * BE-01 / P4. Refuses a <b>removal</b> on the tenant root that would leave no {@code MANAGE}
     * held by an identifiable and active subject — {@code 409 LAST_MANAGE_REQUIRED}, the same answer
     * and the same sentence as {@link #requireRootKeepsIdentifiableManage}.
     *
     * <p><strong>Why this is not the sibling guard's job.</strong> {@code requireAnotherManageOnClosedNode}
     * asks "is there another MANAGE row besides this one" — and {@code EVERYONE MANAGE} is a row.
     * On an ordinary folder that question is the right one; on the root it is the second half of the
     * very defect BE-01 closed on the replace path: {@code DELETE} the admin's grant beside an
     * {@code EVERYONE} one, get a truthful {@code 204}, and leave the tenant unreadable for
     * everybody — including the caller, who did not lose access to anything by asking.</p>
     *
     * <p><strong>Why a {@code Supplier} and not the list.</strong> The sibling set is a query, and off
     * the root it is a query nobody needs: the guard only asks for it after the port has said
     * "this is the root". Passing the query as a supplier keeps a removal of a {@code READ} grant on
     * an ordinary folder exactly as cheap — and exactly as governed — as it was before.</p>
     *
     * <p><strong>Why a non-MANAGE removal returns without asking anything.</strong> Removing a grant
     * that is not {@code MANAGE} cannot change who manages the root, so a refusal there would turn a
     * no-op write on an already-broken tenant into an error — and a lockout the user cannot write
     * their way out of. Same reasoning as {@code inherit=false} being a no-op.</p>
     *
     * @param command          the removal being attempted
     * @param removed          the grant row about to disappear
     * @param persistedGrants  the node's current grants, read only when the node is the root
     */
    public void requireRootKeepsIdentifiableManageAfterRemoval(PermissionDeleteCommand command,
                                                               NodeGrantEntity removed,
                                                               Supplier<List<NodeGrantEntity>> persistedGrants) {
        if (command == null || removed == null) {
            return;
        }
        if (removed.getLevel() != PermissionLevel.MANAGE.value()) {
            return;
        }
        if (!isTenantRoot(command.companyId(), command.resourceType(), command.resourceId())) {
            return;
        }
        List<NodeGrantEntity> current = Objects.requireNonNull(persistedGrants, "persistedGrants must not be null")
                .get();
        boolean keeps = current != null && current.stream()
                .filter(candidate -> candidate != null && !Objects.equals(removed.getId(), candidate.getId()))
                .filter(candidate -> candidate.getLevel() == PermissionLevel.MANAGE.value())
                .map(RootWriteGuard::subjectOf)
                .filter(Objects::nonNull)
                .anyMatch(subject -> isActiveIdentifiableManage(command.companyId(), subject));
        if (keeps) {
            return;
        }
        log.info("acl_action=ROOT_LAST_MANAGE_REFUSED companyId={} resourceType={} resourceId={} "
                + "pipeline=GRANT_DELETE grantId={}", command.companyId(), command.resourceType(),
                command.resourceId(), removed.getId());
        throw new LastManageRequiredException();
    }

    /**
     * BE-04b / RF-10 (ADR-024). The baseline cannot be removed through the single-grant DELETE:
     * deleting the {@code ROOT_BASELINE} row of the root would drop the member access the baseline
     * exists to provide (and the reader's {@code subject_everyone = FALSE} predicate would not
     * recreate it). Non-system grants and non-root nodes are untouched.
     *
     * <p><strong>Why there is no {@code requireBaselinePreserved} on the replace path.</strong> A
     * {@code PUT} of the root preserves system-origin grants <em>unconditionally</em> in
     * {@code replaceAll} (they are excluded from the delete+insert), so the replace path answers
     * {@code 200} with the baseline intact and never a {@code 409} — see SPEC §12.8. A guard there
     * would only fire on a hardcoded {@code false}, a promise of a {@code 409} that does not exist;
     * the {@code 409} belongs to the explicit removal and lives here. The property that the replace
     * preserves the baseline is pinned by IT ({@code RootSystemBaselineIT}), not by a dead branch.</p>
     */
    public void requireBaselineNotRemoved(PermissionDeleteCommand command, NodeGrantEntity removed) {
        if (command == null || removed == null) {
            return;
        }
        if (removed.getGrantOrigin() != GrantOrigin.ROOT_BASELINE) {
            return;
        }
        if (!isTenantRoot(command.companyId(), command.resourceType(), command.resourceId())) {
            return;
        }
        log.info("acl_action=ROOT_BASELINE_REFUSED companyId={} resourceType={} resourceId={} "
                        + "pipeline=GRANT_DELETE grantId={}", command.companyId(), command.resourceType(),
                command.resourceId(), removed.getId());
        throw new RootBaselineRequiredException();
    }

    /**
     * Exposes the tenant-root coordinate so a caller that must decide a root-specific rule can ask
     * the same port this class asks, without duplicating the {@code RootNodeAwareness} wiring.
     */
    public boolean isRoot(UUID companyId, ResourceType type, UUID resourceId) {
        return isTenantRoot(companyId, type, resourceId);
    }

    /**
     * {@code false} for {@code EVERYONE}, by construction: a public subject is nobody, and the
     * reader's {@code subject_everyone = FALSE} says exactly that. Everything else has to be
     * <b>present and ACTIVE</b> on both sides of the membership — a {@code MANAGE} whose only holder
     * is blocked leaves the reader with a dead tenant, and a write guard that accepted it would
     * happily produce the lockout it exists to prevent.
     */
    private boolean isActiveIdentifiableManage(UUID companyId, SubjectRef subject) {
        return switch (subject.type()) {
            case EVERYONE -> false;
            case USER -> isActiveMembership(companyId, subject.companyUserId());
            case GROUP -> isActiveGroup(companyId, subject.groupId());
        };
    }

    /**
     * The persisted row's subject, in the same vocabulary the payload path uses. {@code null} for a
     * row that names nobody — a subject the reader's own {@code LEFT JOIN} predicates would never
     * match either, so it cannot be a carrier.
     */
    private static SubjectRef subjectOf(NodeGrantEntity grant) {
        if (grant.isSubjectEveryone()) {
            return SubjectRef.everyone();
        }
        if (grant.getSubjectUserId() != null && grant.getSubjectGroupId() == null) {
            return SubjectRef.ofUser(grant.getSubjectUserId());
        }
        if (grant.getSubjectGroupId() != null && grant.getSubjectUserId() == null) {
            return SubjectRef.ofGroup(grant.getSubjectGroupId());
        }
        return null;
    }

    private boolean isActiveMembership(UUID companyId, UUID companyUserId) {
        Optional<CompanyUser> membership = companyUserService.findByIdAndCompanyId(companyUserId, companyId);
        if (membership.isEmpty()) {
            // An absent membership is caught earlier, by the anti-oracle, and answers 404. Reaching
            // here means an infrastructure failure or a caller that skipped that step: treat it as
            // "not a valid carrier" rather than trusting it.
            return false;
        }
        CompanyUser record = membership.get();
        if (record.getStatus() != CompanyUserStatus.ACTIVE) {
            return false;
        }
        UUID userId = record.getUserId();
        if (userId == null) {
            return false;
        }
        User user = companyUserService.resolveUser(userId);
        return user != null && user.getGlobalStatus() == UserStatus.ACTIVE;
    }

    private boolean isActiveGroup(UUID companyId, UUID groupId) {
        Optional<Group> group = groupService.findByIdAndCompany(groupId, companyId);
        return group.isPresent() && group.get().getStatus() == GroupStatus.ACTIVE;
    }

    /** {@code false} only for a real "not the root"; a coordinate that could not be read propagates. */
    private boolean isTenantRoot(UUID companyId, ResourceType type, UUID resourceId) {
        if (companyId == null || type == null || resourceId == null) {
            // Scope the caller never validated. `requireManage` ran before this in both call sites,
            // so this is a programming error, not a request: fail closed rather than guess.
            throw new BaseException("Tenant root coordinate is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return rootNodeAwareness.isTenantRoot(companyId, type, resourceId);
    }
}
