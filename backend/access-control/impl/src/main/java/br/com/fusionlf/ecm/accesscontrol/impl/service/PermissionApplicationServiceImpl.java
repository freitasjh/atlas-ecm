package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclCapabilities;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclPayloadContract;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantView;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionDeleteCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand.GrantCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceResult;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionWarning;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditEvent;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOperation;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOutcome;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclEventAction;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclOperationAction;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclPayloadException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSemanticException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.GrantNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.IdempotencyKeyReusedException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.LastManageRequiredException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.PersonalFolderNotShareableException;
import br.com.fusionlf.ecm.accesscontrol.api.service.GrantRevisionAdvancer;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.accesscontrol.api.service.PermissionApplicationService;
import br.com.fusionlf.ecm.accesscontrol.api.service.PersonalNodeAwareness;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditOperationEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclAuditOperationRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * The single application service of ACL writes (B6.1).
 *
 * <p>It owns the whole write pipeline: serialized replace-all, canonical capabilities, EVERYONE
 * opt-in, canonical fingerprint/idempotency, transactional audit and the grant revision hook. There
 * is no parallel path: {@code NodeGrantServiceImpl} only adapts the legacy internal DTO onto this
 * service, so a {@code node_grant} mutation always carries its {@code acl_audit_operation} and
 * child events.</p>
 *
 * <p>Precedence (ADR-018) is enforced by the order of the steps below:</p>
 * <ol>
 *   <li>{@code 400} structural scope/capabilities - no fingerprint, no key reservation, no audit;</li>
 *   <li>{@code 404} anti-oracle resource/tenant scope and {@code 403} MANAGE, inside the advisory
 *       lock, before any semantic decision;</li>
 *   <li>{@code 422} semantic - {@code REJECTED} audit-only in its own transaction, key reserved
 *       when free, zero grant;</li>
 *   <li>{@code 409} idempotency replay/conflict and last-MANAGE protection, inside the lock;</li>
 *   <li>{@code 503} audit or grant infrastructure failure with integral rollback, zero local row
 *       and a best-effort secondary {@code FAILED} log handled by {@link AclAuditServiceImpl}.</li>
 * </ol>
 */
@Service
public class PermissionApplicationServiceImpl implements PermissionApplicationService {

    private static final Logger log = LoggerFactory.getLogger(PermissionApplicationServiceImpl.class);

    private static final int MAX_GRANTS_PER_REPLACE = 200;
    private static final String LEGACY_KEY_PREFIX = "legacy-replace:";
    private static final String LEGACY_DELETE_KEY_PREFIX = "legacy-delete:";

    /**
     * Server-generated idempotency key of the anti-oracle rejection audit. A denial must be
     * traceable without occupying the key the caller chose: the corrected retry of the same key
     * still succeeds, so a cross-tenant typo is not poisoned by its own denial.
     */
    private static final String ANTI_ORACLE_REJECTION_KEY_PREFIX = "anti-oracle-rejection:";
    private static final String SUBJECT_CROSS_TENANT_ERROR = "ACL_SUBJECT_CROSS_TENANT";

    private final NodeGrantRepository grantRepository;
    private final AclAuditOperationRepository auditOperationRepository;
    private final AclAuditServiceImpl auditService;
    private final AclRejectionAuditRecorder rejectionRecorder;
    private final AclManageGuard manageGuard;
    private final AclGrantViewFactory viewFactory;
    private final NodeInheritanceReader inheritanceReader;
    private final CompanyUserService companyUserService;
    private final GroupService groupService;
    private final GrantRevisionAdvancer revisionAdvancer;
    private final RootWriteGuard rootWriteGuard;
    private final PersonalNodeAwareness personalNodeAwareness;
    private final AuditRecorder auditRecorder;

    public PermissionApplicationServiceImpl(NodeGrantRepository grantRepository,
                                            AclAuditOperationRepository auditOperationRepository,
                                            AclAuditServiceImpl auditService,
                                            AclRejectionAuditRecorder rejectionRecorder,
                                            AclManageGuard manageGuard,
                                            AclGrantViewFactory viewFactory,
                                            NodeInheritanceReader inheritanceReader,
                                            CompanyUserService companyUserService,
                                            GroupService groupService,
                                            GrantRevisionAdvancer revisionAdvancer,
                                            RootWriteGuard rootWriteGuard,
                                            PersonalNodeAwareness personalNodeAwareness,
                                            AuditRecorder auditRecorder) {
        this.grantRepository = Objects.requireNonNull(grantRepository, "grantRepository must not be null");
        this.auditOperationRepository = Objects.requireNonNull(auditOperationRepository,
                "auditOperationRepository must not be null");
        this.auditService = Objects.requireNonNull(auditService, "auditService must not be null");
        this.rejectionRecorder = Objects.requireNonNull(rejectionRecorder, "rejectionRecorder must not be null");
        this.manageGuard = Objects.requireNonNull(manageGuard, "manageGuard must not be null");
        this.viewFactory = Objects.requireNonNull(viewFactory, "viewFactory must not be null");
        this.inheritanceReader = Objects.requireNonNull(inheritanceReader, "inheritanceReader must not be null");
        this.companyUserService = Objects.requireNonNull(companyUserService, "companyUserService must not be null");
        this.groupService = Objects.requireNonNull(groupService, "groupService must not be null");
        this.revisionAdvancer = Objects.requireNonNull(revisionAdvancer, "revisionAdvancer must not be null");
        this.rootWriteGuard = Objects.requireNonNull(rootWriteGuard, "rootWriteGuard must not be null");
        this.personalNodeAwareness = Objects.requireNonNull(personalNodeAwareness,
                "personalNodeAwareness must not be null");
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    /**
     * COV-007: one generic global audit line per persisted permission write, at the single
     * post-mutation choke-point. Runs inside the same transaction as the grants and the
     * {@code acl_audit_*} trail (which stays untouched and remains the ACL proof).
     */
    private void recordGlobalAudit(AuditAction action, UUID companyId, ResourceType resourceType,
                                   UUID resourceId, String idempotencyKey, String details) {
        // Batch 5.1 (yellow-5): no companyId override outside registration/onboarding --
        // the recorder resolves companyId from CompanyContext and fails closed (503) when
        // the actor context does not match; {@code companyId} stays the ACL-protocol key
        // source only. The ACL idempotency key is KEPT (replay is protocol-guaranteed).
        auditRecorder.record(new AuditEventDraft(
                action, resourceType.name(), resourceId, AuditOutcome.SUCCESS,
                UUID.randomUUID(), idempotencyKey,
                action.name() + ":" + resourceId, details, null));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public PermissionReplaceResult replaceAll(PermissionReplaceCommand command) {
        try {
            List<GrantCommand> requested = requireStructuralGrants(command);
            boolean confirmed = command.publicExposureConfirmed();
            List<CanonicalAclFingerprint.GrantInput> inputs = grantInputs(requested);
            String fingerprint = CanonicalAclFingerprint.fingerprintForRejectedRequest(command.companyId(),
                    command.resourceType(), command.resourceId(), AclOperationAction.GRANT_REPLACE,
                    inputs, confirmed);
            String idempotencyKey = resolveIdempotencyKey(command, fingerprint);
            String payloadHash = CanonicalAclFingerprint.payloadHashForRejectedRequest(inputs, confirmed);

            grantRepository.acquireWriteLock(command.companyId(), command.resourceType(), command.resourceId());
            NodeSubject subject = manageGuard.subjectOf(command.companyId(), command.actorCompanyUserId());
            manageGuard.requireManage(subject, command.resourceType(), command.resourceId());
            List<NodeGrantEntity> current = grantRepository.findByResource(command.companyId(),
                    command.resourceType(), command.resourceId());
            // BE-04b (ADR-024): system-origin grants of the node (the root baseline) are never part
            // of the replace-set. They are preserved across the delete+insert and excluded from the
            // audit diff, so a replace can neither drop nor reclassify them.
            List<NodeGrantEntity> systemGrants = current.stream().filter(this::isSystemOrigin).toList();
            List<NodeGrantEntity> managedCurrent = current.stream().filter(grant -> !isSystemOrigin(grant))
                    .toList();
            assertSubjectsSameTenantAudited(command, requested, fingerprint, payloadHash);
            // C4 (ADR-022 rev.3) — the personal-area sharing veto runs AFTER the anti-oracle and
            // BEFORE every semantic/conflict decision: a third party is already answered 404 by
            // requireManage above, so what reaches here is the owner, and the owner's only legal
            // grant is to themselves.
            rejectPersonalSharing(command, requested, fingerprint, idempotencyKey, payloadHash);
            rejectSemanticViolations(command, requested, current, inputs, fingerprint, idempotencyKey,
                    payloadHash, confirmed);
            if (isReplayed(command.companyId(), idempotencyKey, fingerprint)) {
                log.info("acl_action=GRANT_REPLACE outcome=REPLAYED companyId={} resourceType={} resourceId={}",
                        command.companyId(), command.resourceType(), command.resourceId());
                return new PermissionReplaceResult(viewFactory.toViews(current), warnings(requested), true);
            }
            requireLastManage(command, requested);
            UUID actorUserId = resolveActorUserId(command.actorCompanyUserId());

            AclAuditOperation operation = operation(command, AclAuditOutcome.SUCCESS, confirmed, idempotencyKey,
                    fingerprint, payloadHash, null);
            List<AclAuditEvent> events = successEvents(operation, managedCurrent, requested);
            List<GrantView> views = new ArrayList<>();
            auditService.recordWithMutation(operation, events, () -> {
                if (systemGrants.isEmpty()) {
                    grantRepository.deleteByResource(command.companyId(), command.resourceType(),
                            command.resourceId());
                } else {
                    grantRepository.deleteByResourceExcludingSystemOrigin(command.companyId(),
                            command.resourceType(), command.resourceId());
                }
                List<NodeGrantEntity> saved = new ArrayList<>(requested.size());
                for (GrantCommand grant : requested) {
                    saved.add(grantRepository.save(newGrant(command, grant, actorUserId)));
                }
                grantRepository.flush();
                revisionAdvancer.advance(command.companyId());
                views.addAll(viewFactory.toViews(saved));
                if (!systemGrants.isEmpty()) {
                    views.addAll(viewFactory.toViews(systemGrants));
                }
            });
            recordGlobalAudit(managedCurrent.isEmpty() ? AuditAction.PERMISSION_GRANTED
                            : AuditAction.PERMISSION_REPLACED,
                    command.companyId(), command.resourceType(), command.resourceId(), idempotencyKey,
                    "{\"grants\":" + requested.size()
                            + ",\"everyone\":" + command.everyoneRequested() + "}");
            log.info("acl_action=GRANT_REPLACE outcome=SUCCESS companyId={} actorCompanyUserId={} resourceType={} "
                            + "resourceId={} grants={} everyone={}", command.companyId(), command.actorCompanyUserId(),
                    command.resourceType(), command.resourceId(), views.size(), command.everyoneRequested());
            return new PermissionReplaceResult(views, warnings(requested), false);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            // Infrastructure failure: the transaction rolls back entirely (zero operation, event,
            // grant and revision) and the audit adapter emits the secondary FAILED log.
            throw new AclAuditServiceImpl.AuditUnavailableException("ACL audit transaction failed", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteGrant(PermissionDeleteCommand command) {
        try {
            if (command.grantId() == null) {
                throw new GrantNotFoundException();
            }
            String fingerprint = CanonicalAclFingerprint.fingerprintForRejectedRequest(command.companyId(),
                    command.resourceType(), command.resourceId(), AclOperationAction.GRANT_DELETE,
                    List.of(), false);
            String idempotencyKey = resolveIdempotencyKey(command, fingerprint);
            String payloadHash = CanonicalAclFingerprint.payloadHashForRejectedRequest(List.of(), false);

            grantRepository.acquireWriteLock(command.companyId(), command.resourceType(), command.resourceId());
            NodeSubject subject = manageGuard.subjectOf(command.companyId(), command.actorCompanyUserId());
            manageGuard.requireManage(subject, command.resourceType(), command.resourceId());
            if (isReplayed(command.companyId(), idempotencyKey, fingerprint)) {
                return;
            }
            NodeGrantEntity grant = grantRepository.findByIdAndCompany(command.companyId(), command.grantId())
                    .filter(candidate -> candidate.getResourceType() == command.resourceType()
                            && command.resourceId().equals(candidate.getResourceId()))
                    .orElseThrow(GrantNotFoundException::new);
            // BE-04b / RF-10: the root's system-owned baseline cannot be removed (409).
            rootWriteGuard.requireBaselineNotRemoved(command, grant);
            requireAnotherManageOnClosedNode(command, grant);

            AclAuditOperation operation = new AclAuditOperation(UUID.randomUUID(), command.companyId(),
                    command.actorCompanyUserId(), command.resourceType(), command.resourceId(),
                    AclOperationAction.GRANT_DELETE, AclAuditOutcome.SUCCESS, now(), UUID.randomUUID(),
                    false, idempotencyKey, fingerprint, payloadHash, null);
            AclAuditEvent event = AclAuditEvent.of(UUID.randomUUID(), operation.operationId(),
                    operation.companyId(), removalActionOf(SubjectKey.of(grant)),
                    auditSubjectOf(SubjectKey.of(grant)), PermissionLevel.fromValue(grant.getLevel()), null,
                    AclAuditOutcome.SUCCESS, operation.occurredAt(),
                    AclAuditEvent.SubjectMetadata.ofGrant(grant.getId(), false));
            UUID removedGrantId = grant.getId();
            auditService.recordWithMutation(operation, List.of(event), () -> {
                grantRepository.deleteById(removedGrantId);
                // A removal changes the effective permission state, so it must invalidate live
                // snapshots exactly like a replace does (B7.2 / ADR-017): audit, mutation and
                // revision share one transaction, or none of them happens.
                revisionAdvancer.advance(command.companyId());
            });
            recordGlobalAudit(AuditAction.PERMISSION_REVOKED,
                    command.companyId(), command.resourceType(), command.resourceId(), idempotencyKey,
                    "{\"grantId\":\"" + removedGrantId + "\"}");
            log.info("acl_action=GRANT_DELETE outcome=SUCCESS companyId={} actorCompanyUserId={} resourceType={} "
                            + "resourceId={} grantId={}", command.companyId(), command.actorCompanyUserId(),
                    command.resourceType(), command.resourceId(), removedGrantId);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new AclAuditServiceImpl.AuditUnavailableException("ACL audit transaction failed", e);
        }
    }

    /**
     * Structural payload check (ADR-018 step 1): a grant without capabilities is {@code 400} and
     * never reaches the fingerprint, the key reservation or the audit. The command invariants
     * already guarantee the tenant/resource/actor scope, whose anti-oracle {@code 404} is produced
     * by the guard. A grant that carries a legacy shape has no capability by construction, so it is
     * not structural here: it is a {@code 422} decided in {@link #rejectSemanticViolations}, after
     * {@code requireManage} (B6.2 fix).
     */
    private List<GrantCommand> requireStructuralGrants(PermissionReplaceCommand command) {
        List<GrantCommand> requested = command.grants() == null ? List.of() : List.copyOf(command.grants());
        for (GrantCommand grant : requested) {
            if (grant == null || grant.subject() == null || grant.capabilities() == null
                    || (grant.capabilities().isEmpty() && !command.nonCanonicalShape())) {
                throw new AclPayloadException(AclPayloadException.PERMISSIONS_REQUIRED);
            }
        }
        return requested;
    }

    private String resolveIdempotencyKey(PermissionReplaceCommand command, String fingerprint) {
        String key = command.idempotencyKey();
        if (key != null && !key.isBlank()) {
            return key.trim();
        }
        if (command.contract() == AclPayloadContract.CANONICAL) {
            throw new AclPayloadException(AclPayloadException.IDEMPOTENCY_KEY_REQUIRED);
        }
        return LEGACY_KEY_PREFIX + fingerprint;
    }

    private String resolveIdempotencyKey(PermissionDeleteCommand command, String fingerprint) {
        String key = command.idempotencyKey();
        if (key != null && !key.isBlank()) {
            return key.trim();
        }
        if (command.contract() == AclPayloadContract.CANONICAL) {
            throw new AclPayloadException(AclPayloadException.IDEMPOTENCY_KEY_REQUIRED);
        }
        return LEGACY_DELETE_KEY_PREFIX + fingerprint + ":" + command.grantId();
    }

    /**
     * Semantic validation (ADR-018 §3.2). A violation is audit-only: when the key is still free the
     * {@code REJECTED} operation and its children are committed in an independent transaction and
     * then the {@code 422} is thrown, rolling back the outer transaction with zero grant. An
     * occupied key is never overwritten and never produces a new row, and semantic failure always
     * dominates {@code 409}.
     */
    private void rejectSemanticViolations(PermissionReplaceCommand command,
                                          List<GrantCommand> requested,
                                          List<NodeGrantEntity> current,
                                          List<CanonicalAclFingerprint.GrantInput> inputs,
                                          String fingerprint,
                                          String idempotencyKey,
                                          String payloadHash,
                                          boolean confirmed) {
        String code = semanticViolation(command, requested, current);
        if (code == null) {
            return;
        }
        if (auditOperationRepository.findByCompanyIdAndIdempotencyKey(command.companyId(), idempotencyKey)
                .isEmpty()) {
            AclAuditOperation operation = operation(command, AclAuditOutcome.REJECTED, false, idempotencyKey,
                    fingerprint, payloadHash, code);
            try {
                rejectionRecorder.record(operation, rejectedEvents(operation, requested));
            } catch (AclAuditServiceImpl.AuditConflictException conflict) {
                log.warn("acl_audit_rejection_race companyId={} resourceType={} resourceId={} errorCode={}",
                        command.companyId(), command.resourceType(), command.resourceId(), code);
            }
        }
        throw new AclSemanticException(code);
    }

    private String semanticViolation(PermissionReplaceCommand command, List<GrantCommand> requested,
                                     List<NodeGrantEntity> current) {
        // The shape of the payload itself dominates every other semantic rule: a legacy
        // level/read/write payload is never converted, so it is rejected before its subjects are
        // compared or its capabilities are expanded (B6.2 fix).
        if (command.nonCanonicalShape()) {
            return AclSemanticException.NON_CANONICAL_PAYLOAD;
        }
        if (requested.size() > MAX_GRANTS_PER_REPLACE) {
            return AclSemanticException.TOO_MANY_GRANTS;
        }
        // BE-17 / SEC-02 (ADR-024): the root's EVERYONE slot is system-owned. Once the baseline
        // exists, a client EVERYONE grant on the root would promote it to a MANUAL, propagant grant;
        // it is refused before ANY other semantic decision (including the confirmation rule).
        if (rootEveryoneIsSystemOwned(command, requested, current)) {
            return AclSemanticException.ROOT_EVERYONE_IS_SYSTEM_OWNED;
        }
        Set<SubjectKey> seen = new HashSet<>();
        for (GrantCommand grant : requested) {
            if (!seen.add(SubjectKey.of(grant.subject()))) {
                return AclSemanticException.DUPLICATE_SUBJECT;
            }
        }
        for (GrantCommand grant : requested) {
            if (!grant.capabilities().isCumulative()) {
                return AclSemanticException.LEVEL_NOT_CUMULATIVE;
            }
        }
        if (command.everyoneRequested() && command.contract() == AclPayloadContract.CANONICAL
                && !command.publicExposureConfirmed()) {
            return AclSemanticException.EVERYONE_CONFIRMATION_REQUIRED;
        }
        return null;
    }

    /**
     * C4 (ADR-022 rev.3, SPEC §12.1) — a personal area is exclusive to its owner.
     *
     * <p>The node asked about may be the personal folder <b>or any descendant</b> (walk-up): the port
     * owns that question, so this method never re-derives it. When the node is inside a personal area,
     * the owner is the only admissible subject; a grant to any other user, a group, or
     * {@code EVERYONE} is refused with {@code 403 PERSONAL_FOLDER_NOT_SHAREABLE}. The owner's own
     * grant — the one the provisioner wrote — is the identity case that keeps a normal read/write
     * intact.</p>
     *
     * <p><b>Why 403 and not 404.</b> {@code requireManage} already ran, so a third party was answered
     * the anti-oracle {@code 404} before reaching here; the caller of this veto holds {@code MANAGE},
     * i.e. is the owner, and the refusal is a policy of the target ("this area is not shareable").</p>
     *
     * <p><b>Audited, never 500 (SEC-04).</b> The denial is recorded as a {@code REJECTED} operation
     * whose child {@code event_action} is admissible by subject type ({@code GRANT_ADDED} for
     * user/group, {@code EVERYONE_EXPOSE} for {@code EVERYONE}), so the audit CHECK never turns the
     * {@code 403} into a {@code 500}.</p>
     */
    private void rejectPersonalSharing(PermissionReplaceCommand command, List<GrantCommand> requested,
                                       String fingerprint, String idempotencyKey, String payloadHash) {
        Optional<UUID> owner = personalNodeAwareness.ownerOf(command.companyId(), command.resourceType(),
                command.resourceId());
        if (owner.isEmpty()) {
            return;
        }
        boolean offender = requested.stream()
                .anyMatch(grant -> !isOwnerSubject(grant.subject(), owner.get()));
        if (!offender) {
            return;
        }
        if (auditOperationRepository.findByCompanyIdAndIdempotencyKey(command.companyId(), idempotencyKey)
                .isEmpty()) {
            AclAuditOperation operation = operation(command, AclAuditOutcome.REJECTED, false, idempotencyKey,
                    fingerprint, payloadHash, PersonalFolderNotShareableException.CODE);
            try {
                rejectionRecorder.record(operation, rejectedEvents(operation, requested));
            } catch (AclAuditServiceImpl.AuditConflictException conflict) {
                log.warn("acl_audit_rejection_race companyId={} resourceType={} resourceId={} errorCode={}",
                        command.companyId(), command.resourceType(), command.resourceId(),
                        PersonalFolderNotShareableException.CODE);
            }
        }
        throw new PersonalFolderNotShareableException();
    }

    private boolean isOwnerSubject(SubjectRef subject, UUID ownerCompanyUserId) {
        return subject.type() == SubjectType.USER && ownerCompanyUserId.equals(subject.companyUserId());
    }

    /**
     * {@code true} when the same key and the same canonical fingerprint were already committed:
     * the original status is replayed with no new audit row and no mutation. A different
     * fingerprint, or a key occupied by a {@code REJECTED} operation, is a {@code 409} and demands
     * a new key.
     */
    private boolean isReplayed(UUID companyId, String idempotencyKey, String fingerprint) {
        Optional<AclAuditOperationEntity> existing = auditOperationRepository
                .findByCompanyIdAndIdempotencyKey(companyId, idempotencyKey);
        if (existing.isEmpty()) {
            return false;
        }
        AclAuditOperationEntity operation = existing.get();
        if (!fingerprint.equals(operation.getRequestFingerprint())
                || operation.getOutcome() == AclAuditOutcome.REJECTED) {
            throw new IdempotencyKeyReusedException();
        }
        return true;
    }

    private void requireLastManage(PermissionReplaceCommand command, List<GrantCommand> requested) {
        // BE-01 (ADR-023): the tenant root's rule FIRST, before the `inherit` early exit below. An
        // inheriting node legitimately skips the closed-node guard; the ROOT does not, and putting
        // the root check next to `keepsManage` would let that early exit swallow it - the second
        // half of the inheritance vector, which locks the whole tenant exactly like the first.
        rootWriteGuard.requireRootKeepsIdentifiableManage(command, requested);
        boolean inherit = inheritanceReader.inheritPermissions(command.companyId(), command.resourceType(),
                command.resourceId());
        if (inherit) {
            return;
        }
        boolean keepsManage = requested.stream()
                .anyMatch(grant -> grant.capabilities().level() == PermissionLevel.MANAGE);
        if (!keepsManage) {
            throw new LastManageRequiredException();
        }
    }

    /**
     * The closed-node guard of the DELETE pipeline, and the reason the root's own rule runs first.
     *
     * <p>P4: {@code requireRootKeepsIdentifiableManageAfterRemoval} is called BEFORE the "is there
     * another MANAGE row" count below, because that count answers the wrong question for the root —
     * {@code EVERYONE MANAGE} is a row, and it is precisely the carrier the reader rejects. Whether a
     * removal is even the root's business is decided inside the guard (one rule, one place), so this
     * method does not repeat its conditions; it only hands the guard a <b>memoized</b> read of the
     * sibling set, so that on an ordinary folder the query stays exactly as rare as it was — the
     * supplier is never forced — and on the root it is paid once for both guards.</p>
     */
    private void requireAnotherManageOnClosedNode(PermissionDeleteCommand command, NodeGrantEntity grant) {
        AtomicReference<List<NodeGrantEntity>> memo = new AtomicReference<>();
        Supplier<List<NodeGrantEntity>> siblings = () -> {
            List<NodeGrantEntity> read = memo.get();
            if (read == null) {
                read = grantRepository.findByResource(command.companyId(), command.resourceType(),
                        command.resourceId());
                memo.set(read);
            }
            return read;
        };
        rootWriteGuard.requireRootKeepsIdentifiableManageAfterRemoval(command, grant, siblings);
        if (grant.getLevel() != PermissionLevel.MANAGE.value()
                || inheritanceReader.inheritPermissions(command.companyId(), command.resourceType(),
                command.resourceId())) {
            return;
        }
        boolean otherManage = siblings.get().stream()
                .anyMatch(candidate -> !grant.getId().equals(candidate.getId())
                        && candidate.getLevel() == PermissionLevel.MANAGE.value());
        if (!otherManage) {
            throw new LastManageRequiredException();
        }
    }

    /**
     * Subject anti-oracle with audit (ADR-018 step 2, OWASP A09). A subject of another tenant and a
     * subject id that does not exist anywhere are the same {@code 404} with the same generic body.
     *
     * <p><strong>How that answer is produced (B8.1-fix, review Y-1):</strong> by <em>absence</em>,
     * never by normalizing an exception. The subject is looked up by {@code id AND company_id}, so
     * "of another tenant" and "does not exist" are literally the same empty result and there is no
     * origin literal left to rewrite. The previous {@code catch (BaseException e) { throw new
     * TenantResourceNotFoundException(...) }} was over-broad: it also converted an <em>infrastructure
     * failure</em> into the anti-oracle {@code 404}, which erased the {@code 5xx} signal and wrote a
     * {@code REJECTED} / {@code ACL_SUBJECT_CROSS_TENANT} row for a denial that never happened. Now
     * nothing but a genuine absence can produce the {@code 404}, and nothing but a genuine absence
     * is audited - a broken database is not a security event.</p>
     *
     * <p><strong>How an infrastructure failure actually surfaces (B8.1-fix, review Y-2):</strong> it does
     * <em>not</em> propagate as itself. The subject lookup is inside the enclosing {@code try}, so a
     * failure of any kind leaves this method through the outer {@code catch (Exception)} of
     * {@link #replaceGrants} and is rethrown as
     * {@link AclAuditServiceImpl.AuditUnavailableException} with the message
     * {@code "ACL audit transaction failed"} - a <em>pre-existing envelope of this service</em> - and
     * therefore surfaces as {@code 503}, never as the anti-oracle {@code 404} and never as a
     * {@code REJECTED} row. The {@code 503} was reviewed and accepted: it is the correct status for a
     * retryable infrastructure fault, it leaks no tenant information (the generic literal, no subject
     * id), and the path is inert against an attacker because no absence is revealed - the caller
     * learns that the database is down, not whether a subject exists.</p>
     *
     * <p><strong>Do not "fix" that {@code 503} into the anti-oracle {@code 404}.</strong> The literal
     * {@code "ACL audit transaction failed"} and the {@code 503} status are a
     * <em>pre-existing contract of this service</em>, not an artefact of the anti-oracle work.
     * Rewriting them to {@code 404} would bring back exactly the over-broad normalization that
     * BUG-ACL-01 removed (an infrastructure failure masquerading as a denial), and would write a
     * {@code REJECTED} row for a denial that never happened. If a future batch needs to reason about
     * this path, the envelope is intentional - fix the underlying failure, never the status.</p>
     *
     * <p>The denial is a security event, so it is recorded as a {@code REJECTED} operation in an
     * independent transaction ({@link AclRejectionAuditRecorder}): audit-only, zero grant, zero
     * revision, and <strong>no reservation of the caller's idempotency key</strong>. The audit never
     * answers the caller - the status stays {@code 404} and the body stays the generic literal - so
     * no new oracle is created (OWASP A09 traceability, not disclosure). That promise is kept even
     * when the audit itself fails: the denial is fail-<em>open</em> with respect to its own audit,
     * while a <em>mutation</em> stays fail-closed with a {@code 503} (B8.1-fix, review Y-2).</p>
     */
    private void assertSubjectsSameTenantAudited(PermissionReplaceCommand command,
                                                 List<GrantCommand> requested,
                                                 String fingerprint,
                                                 String payloadHash) {
        if (firstAbsentSubject(command.companyId(), requested).isEmpty()) {
            return;
        }
        AclAuditOperation operation = operation(command, AclAuditOutcome.REJECTED, false,
                ANTI_ORACLE_REJECTION_KEY_PREFIX + UUID.randomUUID(), fingerprint, payloadHash,
                SUBJECT_CROSS_TENANT_ERROR);
        try {
            rejectionRecorder.record(operation, rejectedEvents(operation, requested));
        } catch (RuntimeException ignored) {
            // Fail-open da negação: a indisponibilidade da auditoria não pode virar uma segunda
            // resposta distinguível para a mesma negação (um 503 seria um oráculo sobre a saúde do
            // subsistema de auditoria). O erro da auditoria fica só no log estruturado, com a
            // correlação que A09 exige e SEM o tipo da exceção: o nome de uma classe contém a
            // palavra "Exception", que o contrato anti-PII de log negado proíbe
            // (DeniedProjectionAssert), e a linha que já detalha a falha é o log secundário
            // `acl_audit_secondary` de AclAuditServiceImpl. A mutação de grants NÃO usa este
            // caminho: ela permanece fail-closed em 503.
            log.error("acl_audit_rejection_unavailable companyId={} resourceType={} resourceId={} errorCode={} "
                            + "auditErrorCode=ACL_AUDIT_REJECTION_UNAVAILABLE", command.companyId(),
                    command.resourceType(), command.resourceId(), SUBJECT_CROSS_TENANT_ERROR);
        }
        throw new TenantResourceNotFoundException("Resource not found");
    }

    /**
     * First grant whose subject is absent from {@code companyId}, or empty when every subject of the
     * request belongs to it. {@code EVERYONE} is not tenant-scoped by construction, so it is always
     * present.
     *
     * <p>Absence is a normal return value, never an exception: the loop therefore cannot be the
     * origin of a {@code 404} for any reason other than a genuine absence, and it never catches
     * anything - an infrastructure failure of the lookup escapes this method untouched, unaudited,
     * with its own status.</p>
     */
    private Optional<GrantCommand> firstAbsentSubject(UUID companyId, List<GrantCommand> requested) {
        for (GrantCommand grant : requested) {
            SubjectRef subject = grant.subject();
            boolean present = switch (subject.type()) {
                case USER -> companyUserService.findByIdAndCompanyId(subject.companyUserId(), companyId).isPresent();
                case GROUP -> groupService.findByIdAndCompany(subject.groupId(), companyId).isPresent();
                case EVERYONE -> true;
            };
            if (!present) {
                return Optional.of(grant);
            }
        }
        return Optional.empty();
    }

    private AclAuditOperation operation(PermissionReplaceCommand command,
                                        AclAuditOutcome outcome,
                                        boolean confirmPublicExposure,
                                        String idempotencyKey,
                                        String fingerprint,
                                        String payloadHash,
                                        String errorCode) {
        return new AclAuditOperation(UUID.randomUUID(), command.companyId(), command.actorCompanyUserId(),
                command.resourceType(), command.resourceId(), AclOperationAction.GRANT_REPLACE, outcome, now(),
                UUID.randomUUID(), confirmPublicExposure && everyoneRequested(command)
                        && outcome == AclAuditOutcome.SUCCESS, idempotencyKey, fingerprint, payloadHash, errorCode);
    }

    private boolean everyoneRequested(PermissionReplaceCommand command) {
        return command.grants().stream().anyMatch(grant -> grant.subject().type() == SubjectType.EVERYONE);
    }

    /**
     * BE-17 / SEC-02. {@code true} when the payload carries an {@code EVERYONE} subject on the tenant
     * root and the root already holds a system-owned baseline. The baseline occupies the root's
     * public slot by design, so a client may not write it: the authoritative origin is
     * {@code ROOT_BASELINE} (system), and a {@code MANUAL} one would propagate to the whole content.
     * Scoped to a persisted baseline so a legacy root (no baseline) keeps its pre-ADR-024 behaviour
     * until the convergence migration (M2) gives it one.
     */
    private boolean rootEveryoneIsSystemOwned(PermissionReplaceCommand command, List<GrantCommand> requested,
                                              List<NodeGrantEntity> current) {
        if (command.resourceType() != ResourceType.FOLDER || !everyoneRequested(command)) {
            return false;
        }
        boolean hasBaseline = current != null && current.stream().anyMatch(this::isSystemOrigin);
        if (!hasBaseline) {
            return false;
        }
        return rootWriteGuard.isRoot(command.companyId(), command.resourceType(), command.resourceId());
    }

    private boolean isSystemOrigin(NodeGrantEntity grant) {
        // R2: the predicate is owned by the enum (GrantOrigin.isSystemOwned), so a new system origin
        // is classified in one place instead of being re-listed here.
        return grant != null && grant.getGrantOrigin() != null && grant.getGrantOrigin().isSystemOwned();
    }

    private List<AclAuditEvent> successEvents(AclAuditOperation operation,
                                              List<NodeGrantEntity> current,
                                              List<GrantCommand> requested) {
        Map<SubjectKey, NodeGrantEntity> previous = new LinkedHashMap<>();
        for (NodeGrantEntity entity : current) {
            previous.put(SubjectKey.of(entity), entity);
        }
        List<AclAuditEvent> events = new ArrayList<>();
        for (GrantCommand grant : requested) {
            SubjectKey key = SubjectKey.of(grant.subject());
            NodeGrantEntity before = previous.remove(key);
            boolean everyone = key.type() == SubjectType.EVERYONE;
            AclEventAction action = everyone
                    ? AclEventAction.EVERYONE_EXPOSE
                    : before == null ? AclEventAction.GRANT_ADDED : AclEventAction.GRANT_UPDATED;
            events.add(event(operation, action, key,
                    before == null ? null : PermissionLevel.fromValue(before.getLevel()),
                    grant.capabilities().level(), AclAuditOutcome.SUCCESS,
                    before == null ? AclAuditEvent.SubjectMetadata.none()
                            : AclAuditEvent.SubjectMetadata.ofGrant(before.getId(), false)));
        }
        for (Map.Entry<SubjectKey, NodeGrantEntity> entry : previous.entrySet()) {
            AclEventAction action = entry.getKey().type() == SubjectType.EVERYONE
                    ? AclEventAction.EVERYONE_REVOKE
                    : AclEventAction.GRANT_REMOVED;
            events.add(event(operation, action, entry.getKey(),
                    PermissionLevel.fromValue(entry.getValue().getLevel()), null, AclAuditOutcome.SUCCESS,
                    AclAuditEvent.SubjectMetadata.ofGrant(entry.getValue().getId(), false)));
        }
        return events;
    }

    /**
     * Children of a {@code REJECTED} operation.
     *
     * <p><strong>REQUIRES {@code outcome = 'REJECTED'} IN EVERY CONSUMER (B8.1-fix, review Y-3).</strong>
     * An {@code EVERYONE} subject of a denied request is recorded as {@code event_action =
     * 'EVERYONE_EXPOSE'} with {@code outcome = 'REJECTED'}: the row is required by the CHECK
     * {@code chk_acl_audit_event_subject_action} (which admits only {@code EVERYONE_EXPOSE} /
     * {@code EVERYONE_REVOKE} for {@code subject_type = 'EVERYONE'}), and it is reachable through the
     * anti-oracle as well as through the {@code 422} of a missing {@code confirmPublicExposure}. No
     * public exposure happened. A consumer that counts {@code event_action = 'EVERYONE_EXPOSE'}
     * <em>without</em> filtering on {@code outcome} therefore reports an exposure that never
     * occurred - the exposure of a public resource is the single most consequential ACL event, so
     * its metric must be {@code COUNT(*) WHERE event_action = 'EVERYONE_EXPOSE' AND outcome =
     * 'SUCCESS'}.</p>
     */
    private List<AclAuditEvent> rejectedEvents(AclAuditOperation operation, List<GrantCommand> requested) {
        List<AclAuditEvent> events = new ArrayList<>();
        Set<SubjectKey> seen = new HashSet<>();
        for (GrantCommand grant : requested) {
            SubjectKey key = SubjectKey.of(grant.subject());
            if (!seen.add(key)) {
                continue;
            }
            AclEventAction action = key.type() == SubjectType.EVERYONE
                    ? AclEventAction.EVERYONE_EXPOSE
                    : AclEventAction.GRANT_ADDED;
            events.add(event(operation, action, key, null, null, AclAuditOutcome.REJECTED,
                    AclAuditEvent.SubjectMetadata.none()));
        }
        return events;
    }

    private AclAuditEvent event(AclAuditOperation operation,
                                AclEventAction action,
                                SubjectKey subject,
                                PermissionLevel previousLevel,
                                PermissionLevel newLevel,
                                AclAuditOutcome outcome,
                                AclAuditEvent.SubjectMetadata metadata) {
        return AclAuditEvent.of(UUID.randomUUID(), operation.operationId(), operation.companyId(), action,
                auditSubjectOf(subject), previousLevel, newLevel, outcome, operation.occurredAt(), metadata);
    }
    /**
     * {@code node_grant.granted_by} references {@code app_user(id)} (migration
     * {@code V20260912001}), the same provenance written by the root seeder, so the actor
     * {@code company_user} is resolved to its global user inside the transaction. An unresolvable
     * actor is an anti-oracle {@code 404} and mutates nothing.
     */
    private UUID resolveActorUserId(UUID actorCompanyUserId) {
        CompanyUser member = companyUserService.findById(actorCompanyUserId);
        if (member == null || member.getUserId() == null) {
            throw new TenantResourceNotFoundException("Resource not found");
        }
        return member.getUserId();
    }

    private NodeGrantEntity newGrant(PermissionReplaceCommand command, GrantCommand grant, UUID actorUserId) {
        SubjectRef subject = grant.subject();
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setCompanyId(command.companyId());
        entity.setResourceType(command.resourceType());
        entity.setResourceId(command.resourceId());
        entity.setSubjectUserId(subject.companyUserId());
        entity.setSubjectGroupId(subject.groupId());
        entity.setSubjectEveryone(subject.type() == SubjectType.EVERYONE);
        entity.setLevel(grant.capabilities().level().value());
        entity.setGrantedBy(actorUserId);
        entity.setGrantOrigin(GrantOrigin.MANUAL);
        return entity;
    }

    private List<PermissionWarning> warnings(List<GrantCommand> requested) {
        boolean everyone = requested.stream()
                .anyMatch(grant -> grant.subject().type() == SubjectType.EVERYONE);
        return everyone ? List.of(PermissionWarning.everyonePublicExposure()) : List.of();
    }

    private List<CanonicalAclFingerprint.GrantInput> grantInputs(List<GrantCommand> requested) {
        List<CanonicalAclFingerprint.GrantInput> inputs = new ArrayList<>(requested.size());
        for (GrantCommand grant : requested) {
            AclCapabilities capabilities = grant.capabilities();
            inputs.add(new CanonicalAclFingerprint.GrantInput(grant.subject().type().name(),
                    SubjectKey.of(grant.subject()).id(), capabilities.names()));
        }
        return inputs;
    }

    /**
     * Removal event of the single-grant endpoint. {@code EVERYONE} must use
     * {@code EVERYONE_REVOKE}: the closed catalog of {@code acl_audit_event} admits no other action
     * for an {@code EVERYONE} subject, so the normative matrix line that keeps {@code GRANT_REMOVED}
     * for the DELETE endpoint is implemented as {@code EVERYONE_REVOKE} without changing the schema.
     */
    private AclEventAction removalActionOf(SubjectKey subject) {
        return subject.type() == SubjectType.EVERYONE
                ? AclEventAction.EVERYONE_REVOKE
                : AclEventAction.GRANT_REMOVED;
    }

    private AclAuditEvent.Subject auditSubjectOf(SubjectKey subject) {
        return switch (subject.type()) {
            case USER -> AclAuditEvent.Subject.companyUser(subject.id());
            case GROUP -> AclAuditEvent.Subject.organizationGroup(subject.id());
            case EVERYONE -> AclAuditEvent.Subject.everyone();
        };
    }

    private Instant now() {
        // PostgreSQL keeps microseconds: truncating keeps occurred_at + 7 years == retention_until.
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    /** Stable subject identity used to diff the replace-set against the persisted grants. */
    private record SubjectKey(SubjectType type, UUID id) {

        private static SubjectKey of(SubjectRef subject) {
            return new SubjectKey(subject.type(), subject.type() == SubjectType.EVERYONE
                    ? null : subject.type() == SubjectType.USER ? subject.companyUserId() : subject.groupId());
        }

        private static SubjectKey of(NodeGrantEntity entity) {
            if (entity.isSubjectEveryone()) {
                return new SubjectKey(SubjectType.EVERYONE, null);
            }
            return entity.getSubjectGroupId() != null
                    ? new SubjectKey(SubjectType.GROUP, entity.getSubjectGroupId())
                    : new SubjectKey(SubjectType.USER, entity.getSubjectUserId());
        }
    }
}
