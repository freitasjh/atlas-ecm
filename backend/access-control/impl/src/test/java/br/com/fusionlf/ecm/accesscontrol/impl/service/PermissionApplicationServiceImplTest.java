package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;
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
import br.com.fusionlf.ecm.accesscontrol.api.exception.NodeAccessDeniedException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.RootBaselineRequiredException;
import br.com.fusionlf.ecm.accesscontrol.api.service.GrantRevisionAdvancer;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditOperationEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclAuditOperationRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class PermissionApplicationServiceImplTest {

    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final UUID RESOURCE_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID ACTOR_USER_ID = UUID.randomUUID();
    private static final UUID SUBJECT_ID = UUID.randomUUID();
    private static final String KEY = "b6c1f0a0-0000-4000-8000-000000000001";

    @Mock
    private NodeGrantRepository grantRepository;
    @Mock
    private AclAuditOperationRepository auditOperationRepository;
    @Mock
    private AclAuditServiceImpl auditService;
    @Mock
    private AclRejectionAuditRecorder rejectionRecorder;
    @Mock
    private AclManageGuard manageGuard;
    @Mock
    private AclGrantViewFactory viewFactory;
    @Mock
    private NodeInheritanceReader inheritanceReader;
    @Mock
    private CompanyUserService companyUserService;
    @Mock
    private GroupService groupService;
    @Mock
    private GrantRevisionAdvancer revisionAdvancer;
    @Mock
    private RootWriteGuard rootWriteGuard;
    @Mock
    private br.com.fusionlf.ecm.accesscontrol.api.service.PersonalNodeAwareness personalNodeAwareness;
    @Mock
    private AuditRecorder auditRecorder;

    @InjectMocks
    private PermissionApplicationServiceImpl service;

    @Nested
    @DisplayName("canonical capabilities and precedence")
    class CanonicalCapabilities {

        @Test
        @DisplayName("whenCanonicalCapabilities_thenPersistsDerivedLevelWithAuditAndManualOrigin")
        void whenCanonicalCapabilities_thenPersistsDerivedLevelWithAuditAndManualOrigin() {
            stubSubject();
            stubCurrentGrants();
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            runMutation();

            PermissionReplaceResult result = service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.WRITE))));

            ArgumentCaptor<NodeGrantEntity> saved = ArgumentCaptor.forClass(NodeGrantEntity.class);
            verify(grantRepository).save(saved.capture());
            assertThat(saved.getValue().getLevel()).isEqualTo(PermissionLevel.WRITE.value());
            assertThat(saved.getValue().getGrantedBy()).isEqualTo(ACTOR_USER_ID);
            assertThat(saved.getValue().getGrantOrigin()).isEqualTo(GrantOrigin.MANUAL);
            assertThat(result.replayed()).isFalse();
            assertThat(result.warnings()).isEmpty();

            AclAuditOperation operation = capturedOperation();
            assertThat(operation.action()).isEqualTo(AclOperationAction.GRANT_REPLACE);
            assertThat(operation.outcome()).isEqualTo(AclAuditOutcome.SUCCESS);
            assertThat(operation.idempotencyKey()).isEqualTo(KEY);
            assertThat(operation.confirmPublicExposure()).isFalse();
            assertThat(capturedEvents()).singleElement().satisfies(event -> {
                assertThat(event.eventAction()).isEqualTo(AclEventAction.GRANT_ADDED);
                assertThat(event.previousLevel()).isNull();
                assertThat(event.newLevel()).isEqualTo(PermissionLevel.WRITE);
                assertThat(event.subject().id()).isEqualTo(SUBJECT_ID);
            });
        }

        @Test
        @DisplayName("whenCapabilitiesWithoutRead_thenRejectionAuditOnlyAndZeroGrant")
        void whenCapabilitiesWithoutRead_thenRejectionAuditOnlyAndZeroGrant() {
            stubSubject();
            stubCurrentGrants();
            stubMembership();
            stubFreeKey();

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID),
                            AclCapabilities.of(List.of(PermissionLevel.WRITE))))))
                    .isInstanceOf(AclSemanticException.class)
                    .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                            .isEqualTo(AclSemanticException.LEVEL_NOT_CUMULATIVE))
                    .satisfies(error -> assertThat(((AclSemanticException) error).getHttpStatus().value())
                            .isEqualTo(422));

            AclAuditOperation rejected = capturedRejection();
            assertThat(rejected.outcome()).isEqualTo(AclAuditOutcome.REJECTED);
            assertThat(rejected.errorCode()).isEqualTo(AclSemanticException.LEVEL_NOT_CUMULATIVE);
            assertThat(rejected.confirmPublicExposure()).isFalse();
            assertThat(capturedRejectionEvents()).singleElement().satisfies(event -> {
                assertThat(event.outcome()).isEqualTo(AclAuditOutcome.REJECTED);
                assertThat(event.previousLevel()).isNull();
                assertThat(event.newLevel()).isNull();
            });
            verify(auditService, never()).recordWithMutation(any(), anyList(), any());
            verify(grantRepository, never()).save(any());
            verify(grantRepository, never()).deleteByResource(any(), any(), any());
            verify(revisionAdvancer, never()).advance(any());
        }

        @Test
        @DisplayName("whenMissingCapabilityInTheMiddle_thenRejectionWithoutMutation")
        void whenMissingCapabilityInTheMiddle_thenRejectionWithoutMutation() {
            stubSubject();
            stubCurrentGrants();
            stubMembership();
            stubFreeKey();

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID),
                            AclCapabilities.of(List.of(PermissionLevel.READ, PermissionLevel.DELETE))))))
                    .isInstanceOf(AclSemanticException.class);

            verify(grantRepository, never()).save(any());
        }

        @Test
        @DisplayName("whenGrantWithoutCapabilities_then400WithoutFingerprintKeyOrAudit")
        void whenGrantWithoutCapabilities_then400WithoutFingerprintKeyOrAudit() {
            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    new GrantCommand(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.none()))))
                    .isInstanceOf(AclPayloadException.class)
                    .satisfies(error -> assertThat(((AclPayloadException) error).getHttpStatus().value())
                            .isEqualTo(400));

            verifyNoInteractions(grantRepository, auditOperationRepository, auditService, rejectionRecorder);
        }

        @Test
        @DisplayName("whenNonCanonicalShape_then422RejectedAuditOnlyAfterRequireManageAndZeroGrant")
        void whenNonCanonicalShape_then422RejectedAuditOnlyAfterRequireManageAndZeroGrant() {
            stubSubject();
            stubCurrentGrants();
            stubFreeKey();

            assertThatThrownBy(() -> service.replaceAll(nonCanonical(KEY)))
                    .isInstanceOf(AclSemanticException.class)
                    .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                            .isEqualTo(AclSemanticException.NON_CANONICAL_PAYLOAD))
                    .satisfies(error -> assertThat(((AclSemanticException) error).getHttpStatus().value())
                            .isEqualTo(422));

            AclAuditOperation rejected = capturedRejection();
            assertThat(rejected.outcome()).isEqualTo(AclAuditOutcome.REJECTED);
            assertThat(rejected.errorCode()).isEqualTo(AclSemanticException.NON_CANONICAL_PAYLOAD);
            verify(grantRepository, never()).save(any());
            verify(grantRepository, never()).deleteByResource(any(), any(), any());
            verify(auditService, never()).recordWithMutation(any(), anyList(), any());
            verify(revisionAdvancer, never()).advance(any());
        }

        @Test
        @DisplayName("whenNonCanonicalShapeAndNoManage_then403DominatesThe422")
        void whenNonCanonicalShapeAndNoManage_then403DominatesThe422() {
            stubSubject();
            doThrow(new NodeAccessDeniedException()).when(manageGuard)
                    .requireManage(any(), any(ResourceType.class), any());

            assertThatThrownBy(() -> service.replaceAll(nonCanonical(KEY)))
                    .isInstanceOf(NodeAccessDeniedException.class)
                    .satisfies(error -> assertThat(((NodeAccessDeniedException) error).getHttpStatus().value())
                            .isEqualTo(403));

            verifyNoInteractions(auditOperationRepository, rejectionRecorder, auditService);
        }

        @Test
        @DisplayName("whenNonCanonicalShapeAndNoResource_then404DominatesThe422")
        void whenNonCanonicalShapeAndNoResource_then404DominatesThe422() {
            stubSubject();
            doThrow(new TenantResourceNotFoundException("Resource not found")).when(manageGuard)
                    .requireManage(any(), any(ResourceType.class), any());

            assertThatThrownBy(() -> service.replaceAll(nonCanonical(KEY)))
                    .isInstanceOf(TenantResourceNotFoundException.class)
                    .satisfies(error -> assertThat(((TenantResourceNotFoundException) error).getHttpStatus().value())
                            .isEqualTo(404));

            verifyNoInteractions(auditOperationRepository, rejectionRecorder, auditService);
        }

        @Test
        @DisplayName("whenNonCanonicalShapeDominatesEveryOtherSemanticRule")
        void whenNonCanonicalShapeDominatesEveryOtherSemanticRule() {
            stubSubject();
            stubCurrentGrants();
            stubFreeKey();

            // Isolated WRITE (not cumulative) + EVERYONE without confirmation + duplicated subject:
            // the non-canonical shape is the answer, and it is the only one recorded.
            assertThatThrownBy(() -> service.replaceAll(new PermissionReplaceCommand(COMPANY_ID,
                    ResourceType.FOLDER, RESOURCE_ID, ACTOR_ID, KEY, AclPayloadContract.CANONICAL, null,
                    List.of(GrantCommand.of(SubjectRef.everyone(), AclCapabilities.of(List.of(PermissionLevel.WRITE))),
                            GrantCommand.of(SubjectRef.everyone(), AclCapabilities.none())), true)))
                    .isInstanceOf(AclSemanticException.class)
                    .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                            .isEqualTo(AclSemanticException.NON_CANONICAL_PAYLOAD));

            assertThat(capturedRejection().errorCode())
                    .isEqualTo(AclSemanticException.NON_CANONICAL_PAYLOAD);
            verify(grantRepository, never()).save(any());
        }

        @Test
        @DisplayName("whenCanonicalWithoutIdempotencyKey_then400")
        void whenCanonicalWithoutIdempotencyKey_then400() {
            assertThatThrownBy(() -> service.replaceAll(canonical(null,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.MANAGE)))))
                    .isInstanceOf(AclPayloadException.class)
                    .satisfies(error -> assertThat(((AclPayloadException) error).getCode())
                            .isEqualTo(AclPayloadException.IDEMPOTENCY_KEY_REQUIRED));

            verifyNoInteractions(auditOperationRepository, auditService, rejectionRecorder, grantRepository);
        }

        @Test
        @DisplayName("whenActorWithoutManage_then403BeforeAnySemanticDecision")
        void whenActorWithoutManage_then403BeforeAnySemanticDecision() {
            stubSubject();
            doThrow(new NodeAccessDeniedException()).when(manageGuard)
                    .requireManage(any(), any(ResourceType.class), any());

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.READ)))))
                    .isInstanceOf(NodeAccessDeniedException.class)
                    .satisfies(error -> assertThat(((NodeAccessDeniedException) error).getHttpStatus().value()).isEqualTo(403));

            verify(grantRepository).acquireWriteLock(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            verifyNoInteractions(auditOperationRepository, rejectionRecorder, auditService);
        }

        /**
         * BUG-ACL-01 (fixed in B8.1-fix), mechanism replaced in B8.1-fix etapa 3 (Y-1): the literal of
         * the origin module is no longer <em>normalized</em> here - it is never produced. The origin
         * is not asked "does this id exist?" (whose answer is {@code "CompanyUser not found: <id>"}
         * from {@code CompanyUserServiceImpl#checkTenantAccess} and whose {@code 404} the caller
         * cannot be allowed to distinguish), it is asked "is this id a member of <caller tenant>?",
         * scoped by the company of the command. An absence of that scoped lookup is the anti-oracle,
         * and {@code findById} - the only origin that could raise a tenant-scoped literal - is never
         * called from the subject path.
         */
        @Test
        @DisplayName("whenTheSubjectIsNotAMemberOfTheCallerTenant_thenTheOriginIsNeverAskedByIdAlone")
        void whenTheSubjectIsNotAMemberOfTheCallerTenant_thenTheOriginIsNeverAskedByIdAlone() {
            stubSubject();
            stubCurrentGrants();
            doReturn(Optional.empty()).when(companyUserService).findByIdAndCompanyId(SUBJECT_ID, COMPANY_ID);

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.READ)))))
                    .isInstanceOf(TenantResourceNotFoundException.class)
                    .satisfies(error -> assertThat(error.getMessage()).isEqualTo("Resource not found"))
                    .satisfies(error -> assertThat(((TenantResourceNotFoundException) error).getHttpStatus().value())
                            .isEqualTo(404));

            verify(companyUserService).findByIdAndCompanyId(SUBJECT_ID, COMPANY_ID);
            verify(companyUserService, never()).findById(any());
        }

        /**
         * BUG-ACL-03 (fixed in B8.1-fix): the anti-oracle denial is a security event (OWASP A09), so
         * it is recorded as {@code REJECTED} in an independent transaction, with a server-generated
         * key so the caller's key is never reserved, and without touching the grants.
         */
        @Test
        @DisplayName("whenSubjectOfAnotherTenant_then404AuditedAsRejectedWithServerKey")
        void whenSubjectOfAnotherTenant_then404BeforeAnySemanticDecision() {
            stubSubject();
            stubCurrentGrants();
            // The company of the command is part of the query, so a subject of another tenant is
            // simply not in the result: "of another tenant" and "does not exist" are the same empty.
            doReturn(Optional.empty()).when(companyUserService).findByIdAndCompanyId(SUBJECT_ID, COMPANY_ID);

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.READ)))))
                    .isInstanceOf(TenantResourceNotFoundException.class)
                    .satisfies(error -> assertThat(error.getMessage()).isEqualTo("Resource not found"))
                    .satisfies(error -> assertThat(((TenantResourceNotFoundException) error).getHttpStatus().value()).isEqualTo(404));

            AclAuditOperation rejection = capturedRejection();
            assertThat(rejection.outcome()).isEqualTo(AclAuditOutcome.REJECTED);
            assertThat(rejection.errorCode()).isEqualTo("ACL_SUBJECT_CROSS_TENANT");
            assertThat(rejection.idempotencyKey())
                    .as("the audit must not reserve the key chosen by the caller")
                    .isNotEqualTo(KEY)
                    .startsWith("anti-oracle-rejection:");
            assertThat(rejection.confirmPublicExposure()).isFalse();

            ArgumentCaptor<List<AclAuditEvent>> events = ArgumentCaptor.forClass(List.class);
            verify(rejectionRecorder).record(any(), events.capture());
            assertThat(events.getValue()).hasSize(1);
            assertThat(events.getValue().get(0).outcome()).isEqualTo(AclAuditOutcome.REJECTED);

            verifyNoInteractions(auditService);
            verify(grantRepository, never()).deleteByResource(any(), any(), any());
            verify(grantRepository, never()).save(any());
        }

        /** Same anti-oracle for a GROUP subject, including the A09 audit of the denial. */
        @Test
        @DisplayName("whenGroupSubjectOfAnotherTenant_then404")
        void whenGroupSubjectOfAnotherTenant_then404() {
            stubSubject();
            stubCurrentGrants();
            UUID groupId = UUID.randomUUID();
            doReturn(Optional.empty()).when(groupService).findByIdAndCompany(groupId, COMPANY_ID);

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofGroup(groupId), AclCapabilities.upTo(PermissionLevel.MANAGE)))))
                    .isInstanceOf(TenantResourceNotFoundException.class)
                    .satisfies(error -> assertThat(error.getMessage()).isEqualTo("Resource not found"));

            assertThat(capturedRejection().errorCode()).isEqualTo("ACL_SUBJECT_CROSS_TENANT");
            verify(grantRepository, never()).save(any());
        }

        @Nested
        @DisplayName("subject absence: anti-oracle by absence, never by exception normalization")
        class SubjectAbsence {

            /**
             * B8.1-fix etapa 3 (Y-1, OBRIGATÓRIO): the anti-oracle used to be produced by
             * {@code catch (BaseException e) { throw new TenantResourceNotFoundException(...) }}, i.e.
             * by <em>normalizing every exception the origin module could raise</em>. That silently
             * converted an infrastructure failure into the anti-oracle {@code 404}: the 5xx alert
             * disappeared and - worse - a {@code REJECTED} / {@code ACL_SUBJECT_CROSS_TENANT} audit
             * row was written for a denial that never happened. A status may only become the
             * anti-oracle {@code 404} when the subject is genuinely absent from the caller's tenant,
             * and a security event may only be written when the denial is real.
             */
            @Test
            @DisplayName("whenTheSubjectLookupFailsWithAnInfrastructureError_thenTheStatusIsPreservedAndNothingIsAudited")
            void whenTheSubjectLookupFailsWithAnInfrastructureError_thenTheStatusIsPreservedAndNothingIsAudited() {
                stubSubject();
                stubCurrentGrants();
                // The literal and the status the origin would have produced on its own: a
                // BaseException without an explicit httpStatus, which GlobalExceptionHandler
                // #resolveStatus maps to 500. The point is that it arrives unchanged.
                BaseException infraFailure = new BaseException("Error finding group",
                        new IllegalStateException("connection reset"));
                doThrow(infraFailure).when(companyUserService).findByIdAndCompanyId(SUBJECT_ID, COMPANY_ID);

                assertThatThrownBy(() -> service.replaceAll(canonical(KEY, manageUserGrant())))
                        .as("an infrastructure failure must never be normalized into the anti-oracle 404")
                        .isSameAs(infraFailure)
                        .isNotInstanceOf(TenantResourceNotFoundException.class);

                verifyNoInteractions(rejectionRecorder, auditService);
                verify(grantRepository, never()).save(any());
            }

            /** Same for the GROUP origin, which wraps an infrastructure failure in a bare {@code BaseException}. */
            @Test
            @DisplayName("whenTheGroupLookupFailsWithAnInfrastructureError_thenTheStatusIsPreservedAndNothingIsAudited")
            void whenTheGroupLookupFailsWithAnInfrastructureError_thenTheStatusIsPreservedAndNothingIsAudited() {
                stubSubject();
                stubCurrentGrants();
                UUID groupId = UUID.randomUUID();
                BaseException infraFailure = new BaseException("Error finding group",
                        new IllegalStateException("connection reset"));
                doThrow(infraFailure).when(groupService).findByIdAndCompany(groupId, COMPANY_ID);

                assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                        GrantCommand.of(SubjectRef.ofGroup(groupId), AclCapabilities.upTo(PermissionLevel.MANAGE)))))
                        .as("an infrastructure failure must never be normalized into the anti-oracle 404")
                        .isSameAs(infraFailure)
                        .isNotInstanceOf(TenantResourceNotFoundException.class);

                verifyNoInteractions(rejectionRecorder, auditService);
                verify(grantRepository, never()).save(any());
            }

            /**
             * B8.1-fix etapa 3 (Y-1, OBRIGATÓRIO): the origin of the subject is a module that also
             * answers {@code 300 TenantRequiredException} / {@code DomainException("companyId is
             * required")} when the caller has no tenant context, and {@code CompanyUserNotFoundException}
             * (whose literal carries the probed id) when the id is unknown. All of those literals are
             * tenant-scoped knowledge, and normalizing them is what made the anti-oracle
             * over-broad. The lookup is therefore scoped by the caller's own company id: the origin
             * is never asked "does this id exist?", only "is this id a member of &lt;caller tenant&gt;?",
             * so there is nothing left to normalize - and an ambient tenant context is never consulted,
             * so a caller without one cannot even reach the {@code 300} branch from here.
             */
            @Test
            @DisplayName("whenTheSubjectLookupIsScopedByTheCommandCompany_thenTheSameTenantMemberIsAccepted")
            void whenTheSubjectLookupIsScopedByTheCommandCompany_thenTheSameTenantMemberIsAccepted() {
                stubSubject();
                stubCurrentGrants();
                stubInherits();
                stubMembership();
                stubActor();
                stubFreeKey();
                runMutation();

                PermissionReplaceResult result = service.replaceAll(canonical(KEY, manageUserGrant()));

                assertThat(result.replayed()).isFalse();
                verify(companyUserService).findByIdAndCompanyId(SUBJECT_ID, COMPANY_ID);
                verify(companyUserService, never()).findById(SUBJECT_ID);
            }

            /**
             * B8.1-fix etapa 3 (Y-2, OBRIGATÓRIO): the denial is fail-<strong>open</strong> with
             * respect to its own audit. If the audit table is unavailable, the anti-oracle {@code 404}
             * must still be the answer - the javadoc promises "the audit never answers the caller",
             * and a {@code 503} would be a second, distinguishable answer for the very same denial,
             * i.e. an oracle on the health of the audit subsystem. The mutation path keeps the
             * opposite policy (fail-closed {@code 503}), which is correct there: a mutation whose
             * audit is missing must not happen.
             */
            @Test
            @DisplayName("whenTheRejectionAuditIsUnavailable_thenTheDenialRemainsTheAntiOracle404")
            void whenTheRejectionAuditIsUnavailable_thenTheDenialRemainsTheAntiOracle404() {
                stubSubject();
                stubCurrentGrants();
                doThrow(new AclAuditServiceImpl.AuditUnavailableException("ACL audit transaction failed"))
                        .when(rejectionRecorder).record(any(), anyList());

                assertThatThrownBy(() -> service.replaceAll(canonical(KEY, manageUserGrant())))
                        .as("the audit must not answer the caller: an unavailable audit is not a 503 here")
                        .isInstanceOf(TenantResourceNotFoundException.class)
                        .satisfies(error -> assertThat(error.getMessage()).isEqualTo("Resource not found"))
                        .satisfies(error -> assertThat(((TenantResourceNotFoundException) error).getHttpStatus())
                                .isEqualTo(HttpStatus.NOT_FOUND));

                verify(grantRepository, never()).save(any());
            }

            /**
             * The idempotency-key race of the rejection audit is unreachable in practice (the key of
             * an anti-oracle rejection is server-generated), but the branch is kept and covered
             * rather than deleted: it documents that <em>any</em> failure of the audit of a denial
             * degrades to the same {@code 404}, never to a different answer.
             */
            @Test
            @DisplayName("whenTheRejectionAuditConflicts_thenTheDenialRemainsTheAntiOracle404")
            void whenTheRejectionAuditConflicts_thenTheDenialRemainsTheAntiOracle404() {
                stubSubject();
                stubCurrentGrants();
                doThrow(new AclAuditServiceImpl.AuditConflictException("IDEMPOTENCY_KEY_REUSED"))
                        .when(rejectionRecorder).record(any(), anyList());

                assertThatThrownBy(() -> service.replaceAll(canonical(KEY, manageUserGrant())))
                        .isInstanceOf(TenantResourceNotFoundException.class)
                        .satisfies(error -> assertThat(error.getMessage()).isEqualTo("Resource not found"));
            }
        }

        @Test
        @DisplayName("whenDuplicateSubject_then422WithoutMutation")
        void whenDuplicateSubject_then422WithoutMutation() {
            stubSubject();
            stubCurrentGrants();
            stubMembership();
            stubFreeKey();

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.READ)),
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.WRITE)))))
                    .isInstanceOf(AclSemanticException.class)
                    .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                            .isEqualTo(AclSemanticException.DUPLICATE_SUBJECT));

            verify(grantRepository, never()).save(any());
        }

        @Test
        @DisplayName("whenOversizedReplace_then422WithOneChildPerDistinctSubject")
        void whenOversizedReplace_then422WithOneChildPerDistinctSubject() {
            stubSubject();
            stubCurrentGrants();
            stubFreeKey();
            List<GrantCommand> grants = new ArrayList<>();
            for (int i = 0; i < 201; i++) {
                grants.add(GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.READ)));
            }

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY, grants.toArray(new GrantCommand[0]))))
                    .isInstanceOf(AclSemanticException.class)
                    .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                            .isEqualTo(AclSemanticException.TOO_MANY_GRANTS));

            assertThat(capturedRejectionEvents()).hasSize(1);
            verify(grantRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("EVERYONE opt-in")
    class EveryoneOptIn {

        @Test
        @DisplayName("whenEveryoneConfirmed_thenSuccessWithWarningActorAndManualOrigin")
        void whenEveryoneConfirmed_thenSuccessWithWarningActorAndManualOrigin() {
            stubSubject();
            stubCurrentGrants();
            stubInherits();
            stubActor();
            stubFreeKey();
            runMutation();

            PermissionReplaceResult result = service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.READ))));

            assertThat(result.warnings()).containsExactly(PermissionWarning.everyonePublicExposure());
            ArgumentCaptor<NodeGrantEntity> saved = ArgumentCaptor.forClass(NodeGrantEntity.class);
            verify(grantRepository).save(saved.capture());
            assertThat(saved.getValue().isSubjectEveryone()).isTrue();
            assertThat(saved.getValue().getSubjectUserId()).isNull();
            assertThat(saved.getValue().getSubjectGroupId()).isNull();
            assertThat(saved.getValue().getGrantedBy()).isEqualTo(ACTOR_USER_ID);
            assertThat(saved.getValue().getGrantOrigin()).isEqualTo(GrantOrigin.MANUAL);
            assertThat(capturedOperation().confirmPublicExposure()).isTrue();
            assertThat(capturedEvents()).singleElement().satisfies(event ->
                    assertThat(event.eventAction()).isEqualTo(AclEventAction.EVERYONE_EXPOSE));
        }

        @Test
        @DisplayName("whenEveryoneWithoutConfirmation_then422RejectedAuditOnlyAndZeroGrant")
        void whenEveryoneWithoutConfirmation_then422RejectedAuditOnlyAndZeroGrant() {
            stubSubject();
            stubCurrentGrants();
            stubFreeKey();

            assertThatThrownBy(() -> service.replaceAll(new PermissionReplaceCommand(COMPANY_ID,
                    ResourceType.FOLDER, RESOURCE_ID, ACTOR_ID, KEY, AclPayloadContract.CANONICAL, null,
                    List.of(GrantCommand.of(SubjectRef.everyone(),
                            AclCapabilities.upTo(PermissionLevel.READ))))))
                    .isInstanceOf(AclSemanticException.class)
                    .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                            .isEqualTo(AclSemanticException.EVERYONE_CONFIRMATION_REQUIRED));

            AclAuditOperation rejected = capturedRejection();
            assertThat(rejected.outcome()).isEqualTo(AclAuditOutcome.REJECTED);
            assertThat(rejected.confirmPublicExposure()).isFalse();
            assertThat(rejected.errorCode()).isEqualTo(AclSemanticException.EVERYONE_CONFIRMATION_REQUIRED);
            assertThat(capturedRejectionEvents()).singleElement().satisfies(event -> {
                assertThat(event.eventAction()).isEqualTo(AclEventAction.EVERYONE_EXPOSE);
                assertThat(event.subject().type()).isEqualTo("EVERYONE");
                assertThat(event.subject().id()).isNull();
                assertThat(event.previousLevel()).isNull();
                assertThat(event.newLevel()).isNull();
                assertThat(event.outcome()).isEqualTo(AclAuditOutcome.REJECTED);
            });
            verify(grantRepository, never()).save(any());
            verify(revisionAdvancer, never()).advance(any());
        }

        @Test
        @DisplayName("whenConfirmationIsFalseOrNull_thenSameRejectionCode")
        void whenConfirmationIsFalseOrNull_thenSameRejectionCode() {
            for (Boolean flag : new Boolean[]{Boolean.FALSE, null}) {
                stubSubject();
                stubCurrentGrants();
                doReturn(Optional.empty()).when(auditOperationRepository)
                        .findByCompanyIdAndIdempotencyKey(COMPANY_ID, KEY);

                assertThatThrownBy(() -> service.replaceAll(new PermissionReplaceCommand(COMPANY_ID,
                        ResourceType.FOLDER, RESOURCE_ID, ACTOR_ID, KEY, AclPayloadContract.CANONICAL, flag,
                        List.of(GrantCommand.of(SubjectRef.everyone(),
                                AclCapabilities.upTo(PermissionLevel.READ))))))
                        .isInstanceOf(AclSemanticException.class)
                        .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                                .isEqualTo(AclSemanticException.EVERYONE_CONFIRMATION_REQUIRED));
            }
        }

        @Test
        @DisplayName("whenLegacyDtoEveryoneWithoutConfirmation_thenSuccessAuditedWithoutConfirmation")
        void whenLegacyDtoEveryoneWithoutConfirmation_thenSuccessAuditedWithoutConfirmation() {
            stubSubject();
            stubCurrentGrants();
            stubInherits();
            stubActor();
            stubFreeKey();
            runMutation();

            PermissionReplaceResult result = service.replaceAll(legacy(
                    GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.READ))));

            assertThat(result.warnings()).containsExactly(PermissionWarning.everyonePublicExposure());
            AclAuditOperation operation = capturedOperation();
            assertThat(operation.outcome()).isEqualTo(AclAuditOutcome.SUCCESS);
            assertThat(operation.confirmPublicExposure()).isFalse();
            assertThat(operation.idempotencyKey()).startsWith("legacy-replace:");
            assertThat(capturedEvents()).singleElement().satisfies(event ->
                    assertThat(event.eventAction()).isEqualTo(AclEventAction.EVERYONE_EXPOSE));
        }

        @Test
        @DisplayName("whenEveryoneRemovedByReplace_thenEveryoneRevokeChild")
        void whenEveryoneRemovedByReplace_thenEveryoneRevokeChild() {
            stubSubject();
            doReturn(List.of(everyoneGrant(PermissionLevel.READ.value()))).when(grantRepository)
                    .findByResource(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            runMutation();

            service.replaceAll(legacy(GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID),
                    AclCapabilities.upTo(PermissionLevel.MANAGE))));

            assertThat(capturedEvents()).hasSize(2);
            assertThat(capturedEvents()).anySatisfy(event -> {
                assertThat(event.eventAction()).isEqualTo(AclEventAction.EVERYONE_REVOKE);
                assertThat(event.subject().type()).isEqualTo("EVERYONE");
                assertThat(event.previousLevel()).isEqualTo(PermissionLevel.READ);
                assertThat(event.newLevel()).isNull();
            });
            assertThat(capturedEvents()).anySatisfy(event -> {
                assertThat(event.eventAction()).isEqualTo(AclEventAction.GRANT_ADDED);
                assertThat(event.newLevel()).isEqualTo(PermissionLevel.MANAGE);
            });
        }
    }

    @Nested
    @DisplayName("ADR-024 root system baseline (BE-04b / BE-17)")
    class RootSystemBaseline {

        @Test
        @DisplayName("BE-17: a client EVERYONE on a root that holds the baseline is 422 ROOT_EVERYONE_IS_SYSTEM_OWNED")
        void whenRootHasBaselineAndPayloadHasEveryone_then422() {
            stubSubject();
            doReturn(List.of(baselineGrant())).when(grantRepository)
                    .findByResource(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            doReturn(true).when(rootWriteGuard).isRoot(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            stubFreeKey();

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY, everyoneManageGrant())))
                    .isInstanceOf(AclSemanticException.class)
                    .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                            .isEqualTo(AclSemanticException.ROOT_EVERYONE_IS_SYSTEM_OWNED))
                    .satisfies(error -> assertThat(((br.com.fusionlf.ecm.commons.api.exceptions.BaseException) error).getHttpStatus().value()).isEqualTo(422));

            assertThat(capturedRejection().errorCode())
                    .isEqualTo(AclSemanticException.ROOT_EVERYONE_IS_SYSTEM_OWNED);
            verify(grantRepository, never()).save(any());
            verify(grantRepository, never()).deleteByResource(any(), any(), any());
            verify(grantRepository, never()).deleteByResourceExcludingSystemOrigin(any(), any(), any());
        }

        @Test
        @DisplayName("BE-04b: a root replace preserves the system baseline and excludes it from the audit diff")
        void whenRootReplace_thenBaselinePreservedAndNotRevoked() {
            stubSubject();
            doReturn(List.of(baselineGrant())).when(grantRepository)
                    .findByResource(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            runMutation();

            service.replaceAll(canonical(KEY, manageUserGrant()));

            verify(grantRepository, never()).deleteByResource(any(), any(), any());
            verify(grantRepository).deleteByResourceExcludingSystemOrigin(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            assertThat(capturedEvents())
                    .as("the preserved baseline must never appear as an EVERYONE_REVOKE child")
                    .singleElement()
                    .satisfies(event -> {
                        assertThat(event.eventAction()).isEqualTo(AclEventAction.GRANT_ADDED);
                        assertThat(event.subject().type()).isEqualTo("COMPANY_USER");
                    });
        }

        @Test
        @DisplayName("BE-04b: deleting the baseline grant is refused with 409 ROOT_BASELINE_REQUIRED")
        void whenDeleteBaselineGrant_then409() {
            stubSubject();
            UUID grantId = UUID.randomUUID();
            NodeGrantEntity baseline = baselineGrant();
            baseline.setId(grantId);
            doReturn(Optional.of(baseline)).when(grantRepository).findByIdAndCompany(COMPANY_ID, grantId);
            doThrow(new RootBaselineRequiredException()).when(rootWriteGuard)
                    .requireBaselineNotRemoved(any(), any());

            assertThatThrownBy(() -> service.deleteGrant(deleteCommand(grantId)))
                    .isInstanceOf(RootBaselineRequiredException.class)
                    .satisfies(error -> assertThat(((br.com.fusionlf.ecm.commons.api.exceptions.BaseException) error).getHttpStatus().value()).isEqualTo(409));

            verify(rootWriteGuard).requireBaselineNotRemoved(any(), any());
            verify(grantRepository, never()).deleteById(any());
        }
    }

    @Nested
    @DisplayName("ADR-022 rev.3 personal-area sharing veto (BE-09)")
    class PersonalAreaVeto {

        @Test
        @DisplayName("whenOwnerGrantsToAnotherSubject_then403PERSONAL_FOLDER_NOT_SHAREABLE")
        void whenOwnerGrantsToAnotherSubject_then403() {
            stubSubject();
            stubCurrentGrants();
            // the node is inside a personal area owned by the ACTOR; the payload grants a different
            // subject -> the owner is trying to share, which is refused
            doReturn(Optional.of(ACTOR_ID)).when(personalNodeAwareness)
                    .ownerOf(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            stubMembership();

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY, manageUserGrant())))
                    .isInstanceOf(br.com.fusionlf.ecm.accesscontrol.api.exception.PersonalFolderNotShareableException.class)
                    .satisfies(error -> assertThat(((br.com.fusionlf.ecm.commons.api.exceptions.BaseException) error)
                            .getHttpStatus().value()).isEqualTo(403));

            assertThat(capturedRejection().errorCode())
                    .isEqualTo(br.com.fusionlf.ecm.accesscontrol.api.exception.PersonalFolderNotShareableException.CODE);
            verify(grantRepository, never()).save(any());
            verify(grantRepository, never()).deleteByResource(any(), any(), any());
        }

        @Test
        @DisplayName("whenNodeIsNotPersonal_thenVetoDoesNotRunAndTheReplaceProceeds")
        void whenNodeIsNotPersonal_thenReplaceProceeds() {
            stubSubject();
            stubCurrentGrants();
            doReturn(Optional.empty()).when(personalNodeAwareness)
                    .ownerOf(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            runMutation();

            service.replaceAll(canonical(KEY, manageUserGrant()));

            verify(grantRepository).save(any());
            verify(personalNodeAwareness, org.mockito.Mockito.atLeastOnce())
                    .ownerOf(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
        }

        @Test
        @DisplayName("whenOwnerGrantsToSelf_thenAllowed")
        void whenOwnerGrantsToSelf_thenAllowed() {
            stubSubject();
            stubCurrentGrants();
            doReturn(Optional.of(SUBJECT_ID)).when(personalNodeAwareness)
                    .ownerOf(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            runMutation();

            service.replaceAll(canonical(KEY, manageUserGrant()));

            verify(grantRepository).save(any());
        }
    }

    @Nested
    @DisplayName("serialization and idempotency")
    class SerializationAndIdempotency {

        @Test
        @DisplayName("whenReplace_thenAdvisoryLockIsTakenBeforeReadingAndMutating")
        void whenReplace_thenAdvisoryLockIsTakenBeforeReadingAndMutating() {
            stubSubject();
            stubCurrentGrants();
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            runMutation();

            service.replaceAll(legacy(GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID),
                    AclCapabilities.upTo(PermissionLevel.MANAGE))));

            InOrder order = inOrder(grantRepository);
            order.verify(grantRepository).acquireWriteLock(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            order.verify(grantRepository).findByResource(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            order.verify(grantRepository).deleteByResource(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            order.verify(grantRepository).save(any(NodeGrantEntity.class));
        }

        @Test
        @DisplayName("whenClosedNodeWithoutManage_then409InsideTheLockAndNoAudit")
        void whenClosedNodeWithoutManage_then409InsideTheLockAndNoAudit() {
            stubSubject();
            stubCurrentGrants();
            doReturn(false).when(inheritanceReader)
                    .inheritPermissions(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            stubFreeKey();

            assertThatThrownBy(() -> service.replaceAll(legacy(GrantCommand.of(SubjectRef.everyone(),
                    AclCapabilities.upTo(PermissionLevel.READ)))))
                    .isInstanceOf(LastManageRequiredException.class)
                    .satisfies(error -> assertThat(((br.com.fusionlf.ecm.commons.api.exceptions.BaseException) error).getHttpStatus().value()).isEqualTo(409));

            verify(grantRepository).acquireWriteLock(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            verifyNoInteractions(auditService, rejectionRecorder);
            verify(grantRepository, never()).deleteByResource(any(), any(), any());
        }

        @Test
        @DisplayName("whenSameKeyAndSameFingerprint_thenReplaysWithoutMutationOrNewAudit")
        void whenSameKeyAndSameFingerprint_thenReplaysWithoutMutationOrNewAudit() {
            stubSubject();
            stubCurrentGrants();
            stubMembership();
            stubExistingOperation(canonicalFingerprintOf(manageUserGrant()), AclAuditOutcome.SUCCESS);
            doReturn(List.of(new GrantView(UUID.randomUUID(), SubjectType.USER, SUBJECT_ID, null, "label",
                    PermissionLevel.MANAGE, ACTOR_ID, null))).when(viewFactory).toViews(anyList());

            PermissionReplaceResult result = service.replaceAll(canonical(KEY, manageUserGrant()));

            assertThat(result.replayed()).isTrue();
            assertThat(result.grants()).hasSize(1);
            verifyNoInteractions(auditService, rejectionRecorder);
            verify(grantRepository, never()).deleteByResource(any(), any(), any());
            verify(grantRepository, never()).save(any());
            verify(revisionAdvancer, never()).advance(any());
        }

        @Test
        @DisplayName("whenSameKeyAndDifferentFingerprint_then409WithoutNewAuditOrMutation")
        void whenSameKeyAndDifferentFingerprint_then409WithoutNewAuditOrMutation() {
            stubSubject();
            stubCurrentGrants();
            stubMembership();
            stubExistingOperation("0".repeat(64), AclAuditOutcome.SUCCESS);

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY, manageUserGrant())))
                    .isInstanceOf(IdempotencyKeyReusedException.class)
                    .satisfies(error -> assertThat(((br.com.fusionlf.ecm.commons.api.exceptions.BaseException) error).getHttpStatus().value()).isEqualTo(409));

            verifyNoInteractions(auditService, rejectionRecorder);
            verify(grantRepository, never()).deleteByResource(any(), any(), any());
        }

        @Test
        @DisplayName("whenKeyOccupiedByRejection_thenValidRequestIs409")
        void whenKeyOccupiedByRejection_thenValidRequestIs409() {
            stubSubject();
            stubCurrentGrants();
            stubMembership();
            stubExistingOperation(canonicalFingerprintOf(manageUserGrant()), AclAuditOutcome.REJECTED);

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY, manageUserGrant())))
                    .isInstanceOf(IdempotencyKeyReusedException.class);

            verifyNoInteractions(auditService, rejectionRecorder);
        }

        @Test
        @DisplayName("whenSemanticRejectionReusesOccupiedKey_then422WithoutNewRows")
        void whenSemanticRejectionReusesOccupiedKey_then422WithoutNewRows() {
            stubSubject();
            stubCurrentGrants();
            stubMembership();
            stubExistingOperation("1".repeat(64), AclAuditOutcome.SUCCESS);

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID),
                            AclCapabilities.of(List.of(PermissionLevel.WRITE))))))
                    .isInstanceOf(AclSemanticException.class);

            verifyNoInteractions(rejectionRecorder, auditService);
        }

        @Test
        @DisplayName("whenRejectionRaceLosesTheKey_thenStill422")
        void whenRejectionRaceLosesTheKey_thenStill422() {
            stubSubject();
            stubCurrentGrants();
            stubMembership();
            stubFreeKey();
            doThrow(new AclAuditServiceImpl.AuditConflictException("IDEMPOTENCY_KEY_REUSED"))
                    .when(rejectionRecorder).record(any(), anyList());

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID),
                            AclCapabilities.of(List.of(PermissionLevel.WRITE))))))
                    .isInstanceOf(AclSemanticException.class)
                    .satisfies(error -> assertThat(((AclSemanticException) error).getHttpStatus().value()).isEqualTo(422));
        }
    }

    @Nested
    @DisplayName("transactional audit")
    class TransactionalAudit {

        @Test
        @DisplayName("whenSuccess_thenOperationEventsGrantsAndRevisionShareOneAuditTransaction")
        void whenSuccess_thenOperationEventsGrantsAndRevisionShareOneAuditTransaction() {
            stubSubject();
            stubCurrentGrants();
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            runMutation();

            service.replaceAll(legacy(manageUserGrant()));

            InOrder order = inOrder(auditService, revisionAdvancer);
            order.verify(auditService).recordWithMutation(any(AclAuditOperation.class), anyList(),
                    any(Runnable.class));
            order.verify(revisionAdvancer).advance(COMPANY_ID);
        }

        @Test
        @DisplayName("whenGrantMutationFails_then503PropagatesAndNoLocalRowIsKept")
        void whenGrantMutationFails_then503PropagatesAndNoLocalRowIsKept() {
            stubSubject();
            stubCurrentGrants();
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            runMutation();
            doThrow(new DataIntegrityViolationException("uq_node_grant")).when(grantRepository)
                    .save(any(NodeGrantEntity.class));

            assertThatThrownBy(() -> service.replaceAll(legacy(manageUserGrant())))
                    .isInstanceOf(AclAuditServiceImpl.AuditUnavailableException.class)
                    .satisfies(error -> assertThat(((AclAuditServiceImpl.AuditUnavailableException) error).getHttpStatus().value()).isEqualTo(503));

            verify(revisionAdvancer, never()).advance(any());
        }

        @Test
        @DisplayName("whenAuditServiceIsUnavailable_then503WithoutMutation")
        void whenAuditServiceIsUnavailable_then503WithoutMutation() {
            stubSubject();
            stubCurrentGrants();
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            doThrow(new AclAuditServiceImpl.AuditUnavailableException("ACL audit transaction failed"))
                    .when(auditService).recordWithMutation(any(), anyList(), any(Runnable.class));

            assertThatThrownBy(() -> service.replaceAll(legacy(manageUserGrant())))
                    .isInstanceOf(AclAuditServiceImpl.AuditUnavailableException.class)
                    .satisfies(error -> assertThat(((AclAuditServiceImpl.AuditUnavailableException) error).getHttpStatus().value()).isEqualTo(503));

            verify(grantRepository, never()).deleteByResource(any(), any(), any());
        }

        @Test
        @DisplayName("whenExistingGrantChangesLevel_thenGrantUpdatedChildCarriesPreviousLevel")
        void whenExistingGrantChangesLevel_thenGrantUpdatedChildCarriesPreviousLevel() {
            stubSubject();
            doReturn(List.of(userGrant(SUBJECT_ID, PermissionLevel.READ))).when(grantRepository)
                    .findByResource(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            stubInherits();
            stubMembership();
            stubActor();
            stubFreeKey();
            runMutation();

            service.replaceAll(legacy(GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID),
                    AclCapabilities.upTo(PermissionLevel.WRITE))));

            assertThat(capturedEvents()).singleElement().satisfies(event -> {
                assertThat(event.eventAction()).isEqualTo(AclEventAction.GRANT_UPDATED);
                assertThat(event.previousLevel()).isEqualTo(PermissionLevel.READ);
                assertThat(event.newLevel()).isEqualTo(PermissionLevel.WRITE);
            });
        }
    }

    @Nested
    @DisplayName("single grant deletion")
    class SingleGrantDeletion {

        @Test
        @DisplayName("whenDelete_thenAuditedRemovalInsideTheTransaction")
        void whenDelete_thenAuditedRemovalInsideTheTransaction() {
            stubSubject();
            UUID grantId = UUID.randomUUID();
            NodeGrantEntity target = userGrant(SUBJECT_ID, PermissionLevel.READ);
            target.setId(grantId);
            doReturn(Optional.of(target)).when(grantRepository).findByIdAndCompany(COMPANY_ID, grantId);
            doReturn(Optional.empty()).when(auditOperationRepository)
                    .findByCompanyIdAndIdempotencyKey(COMPANY_ID, deleteKeyOf(grantId));
            runMutation();

            service.deleteGrant(deleteCommand(grantId));

            AclAuditOperation operation = capturedOperation();
            assertThat(operation.action()).isEqualTo(AclOperationAction.GRANT_DELETE);
            assertThat(operation.outcome()).isEqualTo(AclAuditOutcome.SUCCESS);
            assertThat(operation.idempotencyKey()).isEqualTo(deleteKeyOf(grantId));
            assertThat(capturedEvents()).singleElement().satisfies(event -> {
                assertThat(event.eventAction()).isEqualTo(AclEventAction.GRANT_REMOVED);
                assertThat(event.previousLevel()).isEqualTo(PermissionLevel.READ);
                assertThat(event.newLevel()).isNull();
            });
            verify(grantRepository).deleteById(grantId);
            // B7.2: a removal changes the effective permission state, so the deletion and the
            // revision bump share the audit transaction — both happen or neither does.
            InOrder order = inOrder(grantRepository, revisionAdvancer);
            order.verify(grantRepository).deleteById(grantId);
            order.verify(revisionAdvancer).advance(COMPANY_ID);
        }

        @Test
        @DisplayName("whenDeleteEveryoneGrant_thenEveryoneRevokeChild")
        void whenDeleteEveryoneGrant_thenEveryoneRevokeChild() {
            stubSubject();
            UUID grantId = UUID.randomUUID();
            NodeGrantEntity target = everyoneGrant(PermissionLevel.READ.value());
            target.setId(grantId);
            doReturn(Optional.of(target)).when(grantRepository).findByIdAndCompany(COMPANY_ID, grantId);
            doReturn(Optional.empty()).when(auditOperationRepository)
                    .findByCompanyIdAndIdempotencyKey(COMPANY_ID, deleteKeyOf(grantId));
            runMutation();

            service.deleteGrant(deleteCommand(grantId));

            assertThat(capturedEvents()).singleElement()
                    .satisfies(event -> assertThat(event.eventAction()).isEqualTo(AclEventAction.EVERYONE_REVOKE));
        }

        @Test
        @DisplayName("whenDeleteLastManageOnClosedNode_then409WithoutAudit")
        void whenDeleteLastManageOnClosedNode_then409WithoutAudit() {
            stubSubject();
            UUID grantId = UUID.randomUUID();
            NodeGrantEntity target = userGrant(SUBJECT_ID, PermissionLevel.MANAGE);
            target.setId(grantId);
            doReturn(Optional.of(target)).when(grantRepository).findByIdAndCompany(COMPANY_ID, grantId);
            doReturn(false).when(inheritanceReader)
                    .inheritPermissions(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            doReturn(List.of(target)).when(grantRepository)
                    .findByResource(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);

            assertThatThrownBy(() -> service.deleteGrant(deleteCommand(grantId)))
                    .isInstanceOf(LastManageRequiredException.class);

            verifyNoInteractions(auditService, rejectionRecorder);
            verify(grantRepository, never()).deleteById(any());
        }

        @Test
        @DisplayName("whenDeleteGrantOfAnotherNode_then404")
        void whenDeleteGrantOfAnotherNode_then404() {
            stubSubject();
            UUID grantId = UUID.randomUUID();
            NodeGrantEntity other = userGrant(SUBJECT_ID, PermissionLevel.READ);
            other.setId(grantId);
            other.setResourceId(UUID.randomUUID());
            doReturn(Optional.of(other)).when(grantRepository).findByIdAndCompany(COMPANY_ID, grantId);

            assertThatThrownBy(() -> service.deleteGrant(deleteCommand(grantId)))
                    .isInstanceOf(GrantNotFoundException.class);

            verifyNoInteractions(auditService, rejectionRecorder);
        }

        @Test
        @DisplayName("whenDeleteIsReplayed_thenNoMutationAndNoNewAudit")
        void whenDeleteIsReplayed_thenNoMutationAndNoNewAudit() {
            stubSubject();
            UUID grantId = UUID.randomUUID();
            stubExistingOperation(deleteFingerprint(), AclAuditOutcome.SUCCESS, deleteKeyOf(grantId));

            service.deleteGrant(deleteCommand(grantId));

            verifyNoInteractions(auditService, rejectionRecorder);
            verify(grantRepository, never()).deleteById(any());
            verify(grantRepository, never()).findByIdAndCompany(any(), any());
        }
    }

    /**
     * BE-01 wiring ({@code acl-root-everyone-permissao-perdida}, ADR-023).
     *
     * <p>The root guard has to be the FIRST instruction of {@code requireLastManage}, before the
     * {@code if (inherit) return;} early exit. The test pins that position by stubbing the node as
     * <b>inheriting</b>: with the guard placed next to {@code keepsManage} the early exit would
     * swallow it and the replace would succeed, so this test would go green on the defect.</p>
     */
    @Nested
    @DisplayName("BE-01: the tenant-root write guard runs before the inheritance early exit")
    class RootWriteGuardWiring {

        @Test
        @DisplayName("whenTheRootGuardRefuses_then409EvenOnAnInheritingNodeAndWithZeroMutation")
        void whenTheRootGuardRefuses_then409EvenOnAnInheritingNode() {
            stubSubject();
            stubCurrentGrants();
            stubFreeKey();
            // The node INHERITS: without the guard running FIRST this replace would hit the
            // `if (inherit) return;` early exit below and succeed - which is exactly the second
            // half of the inheritance vector. The stub is deliberately lenient: its whole job is to
            // be present and then NOT be asked, and Mockito would otherwise report the absence of
            // the call as a defect instead of as the proof it is.
            lenient().doReturn(true).when(inheritanceReader)
                    .inheritPermissions(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
            doThrow(new LastManageRequiredException()).when(rootWriteGuard)
                    .requireRootKeepsIdentifiableManage(any(), anyList());

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY, everyoneManageGrant())))
                    .isInstanceOf(LastManageRequiredException.class)
                    .satisfies(error -> assertThat(((LastManageRequiredException) error).getHttpStatus().value())
                            .isEqualTo(409));

            verify(rootWriteGuard).requireRootKeepsIdentifiableManage(any(), anyList());
            verify(grantRepository, never()).deleteByResource(any(), any(), any());
            verify(grantRepository, never()).save(any());
            verify(auditService, never()).recordWithMutation(any(), anyList(), any());
        }

        @Test
        @DisplayName("whenTheRootGuardPasses_thenTheReplaceFollowsTheOrdinaryPipeline")
        void whenTheRootGuardPasses_thenTheReplaceGoesThrough() {
            stubSubject();
            stubCurrentGrants();
            stubFreeKey();
            stubInherits();
            stubActor();
            runMutation();

            assertThat(service.replaceAll(canonical(KEY, everyoneManageGrant())).replayed()).isFalse();

            verify(rootWriteGuard).requireRootKeepsIdentifiableManage(any(), anyList());
            verify(grantRepository).save(any(NodeGrantEntity.class));
        }

        @Test
        @DisplayName("whenTheReplaceIsRefusedEarlier_thenTheRootGuardIsNeverAsked")
        void whenTheReplaceIsRefusedEarlier_thenTheRootGuardIsNeverAsked() {
            // 403 dominates: a caller without MANAGE learns nothing about the root rule, and the
            // root's own state is not disclosed to a caller that could not have changed it.
            stubSubject();
            doThrow(new NodeAccessDeniedException()).when(manageGuard)
                    .requireManage(any(), any(ResourceType.class), any());

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY, everyoneManageGrant())))
                    .isInstanceOf(NodeAccessDeniedException.class);

            verifyNoInteractions(rootWriteGuard);
        }
    }

    @Nested
    @DisplayName("P4: the tenant-root write guard also runs on the removal pipeline, before the row count")
    class RootWriteGuardOnRemoval {

        @Test
        @DisplayName("whenTheRootGuardRefusesTheRemoval_then409WithoutAnyMutation")
        void whenTheRootGuardRefusesTheRemoval_then409WithoutAnyMutation() {
            stubSubject();
            UUID grantId = UUID.randomUUID();
            NodeGrantEntity target = userGrant(SUBJECT_ID, PermissionLevel.MANAGE);
            target.setId(grantId);
            doReturn(Optional.of(target)).when(grantRepository).findByIdAndCompany(COMPANY_ID, grantId);
            doReturn(Optional.empty()).when(auditOperationRepository)
                    .findByCompanyIdAndIdempotencyKey(COMPANY_ID, deleteKeyOf(grantId));
            // No sibling set is stubbed on purpose: the guard is a mock that refuses without reading
            // anything, so the stub would be dead weight. The state that makes the defect real -
            // EVERYONE MANAGE beside the target, which the row count below would have accepted - is
            // a DATABASE fact and is proved end to end by
            // `RootEveryoneLockoutIT.whenRootDeleteLeavesEveryoneAsOnlyManage_then409...`.
            doThrow(new LastManageRequiredException()).when(rootWriteGuard)
                    .requireRootKeepsIdentifiableManageAfterRemoval(any(), any(), any());

            assertThatThrownBy(() -> service.deleteGrant(deleteCommand(grantId)))
                    .isInstanceOf(LastManageRequiredException.class)
                    .satisfies(error -> assertThat(((LastManageRequiredException) error).getHttpStatus().value())
                            .isEqualTo(409));

            verify(rootWriteGuard).requireRootKeepsIdentifiableManageAfterRemoval(any(), eq(target), any());
            verify(grantRepository, never()).deleteById(any());
            verifyNoInteractions(auditService, rejectionRecorder);
            // The ORDER, not just the presence: the root rule is asked before the closed-node count,
            // and the count is not even reached - `inheritPermissions` is what decides whether the
            // count runs, so its absence from the interactions IS the proof the refusal came first.
            verify(inheritanceReader, never()).inheritPermissions(any(), any(ResourceType.class), any());
        }

        @Test
        @DisplayName("whenTheRootGuardPasses_thenTheOrdinaryRemovalPipelineRuns")
        void whenTheRootGuardPasses_thenTheOrdinaryRemovalPipelineRuns() {
            stubSubject();
            UUID grantId = UUID.randomUUID();
            NodeGrantEntity target = everyoneGrant(PermissionLevel.READ.value());
            target.setId(grantId);
            doReturn(Optional.of(target)).when(grantRepository).findByIdAndCompany(COMPANY_ID, grantId);
            doReturn(Optional.empty()).when(auditOperationRepository)
                    .findByCompanyIdAndIdempotencyKey(COMPANY_ID, deleteKeyOf(grantId));
            runMutation();

            service.deleteGrant(deleteCommand(grantId));

            verify(rootWriteGuard).requireRootKeepsIdentifiableManageAfterRemoval(any(), eq(target), any());
            verify(grantRepository).deleteById(grantId);
        }

        @Test
        @DisplayName("whenTheRemovalIsRefusedEarlier_thenTheRootGuardIsNeverAsked")
        void whenTheRemovalIsRefusedEarlier_thenTheRootGuardIsNeverAsked() {
            // 403 dominates: a caller without MANAGE learns nothing about the root's rule.
            stubSubject();
            doThrow(new NodeAccessDeniedException()).when(manageGuard)
                    .requireManage(any(), any(ResourceType.class), any());

            assertThatThrownBy(() -> service.deleteGrant(deleteCommand(UUID.randomUUID())))
                    .isInstanceOf(NodeAccessDeniedException.class);

            verifyNoInteractions(rootWriteGuard);
        }
    }

    private void stubSubject() {
        doReturn(new NodeSubject(COMPANY_ID, ACTOR_ID, List.of())).when(manageGuard)
                .subjectOf(COMPANY_ID, ACTOR_ID);
    }

    private void stubCurrentGrants() {
        doReturn(List.of()).when(grantRepository).findByResource(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
    }

    private void stubInherits() {
        doReturn(true).when(inheritanceReader).inheritPermissions(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);
    }

    private void stubActor() {
        CompanyUser actor = new CompanyUser();
        actor.setId(ACTOR_ID);
        actor.setCompanyId(COMPANY_ID);
        actor.setUserId(ACTOR_USER_ID);
        doReturn(actor).when(companyUserService).findById(ACTOR_ID);
    }

    private void stubMembership() {
        CompanyUser member = new CompanyUser();
        member.setId(SUBJECT_ID);
        member.setCompanyId(COMPANY_ID);
        doReturn(Optional.of(member)).when(companyUserService).findByIdAndCompanyId(SUBJECT_ID, COMPANY_ID);
    }

    private void stubFreeKey() {
        doReturn(Optional.empty()).when(auditOperationRepository)
                .findByCompanyIdAndIdempotencyKey(any(), anyString());
    }

    private void stubExistingOperation(String fingerprint, AclAuditOutcome outcome) {
        stubExistingOperation(fingerprint, outcome, KEY);
    }

    private void stubExistingOperation(String fingerprint, AclAuditOutcome outcome, String key) {
        AclAuditOperationEntity entity = new AclAuditOperationEntity();
        entity.setOperationId(UUID.randomUUID());
        entity.setCompanyId(COMPANY_ID);
        entity.setIdempotencyKey(key);
        entity.setRequestFingerprint(fingerprint);
        entity.setOutcome(outcome);
        doReturn(Optional.of(entity)).when(auditOperationRepository)
                .findByCompanyIdAndIdempotencyKey(COMPANY_ID, key);
    }

    private void runMutation() {
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(2)).run();
            return null;
        }).when(auditService).recordWithMutation(any(), anyList(), any(Runnable.class));
    }

    private AclAuditOperation capturedOperation() {
        ArgumentCaptor<AclAuditOperation> operation = ArgumentCaptor.forClass(AclAuditOperation.class);
        verify(auditService).recordWithMutation(operation.capture(), anyList(), any(Runnable.class));
        return operation.getValue();
    }

    @SuppressWarnings("unchecked")
    private List<AclAuditEvent> capturedEvents() {
        ArgumentCaptor<List<AclAuditEvent>> events = ArgumentCaptor.forClass(List.class);
        verify(auditService).recordWithMutation(any(), events.capture(), any(Runnable.class));
        return events.getValue();
    }

    private AclAuditOperation capturedRejection() {
        ArgumentCaptor<AclAuditOperation> operation = ArgumentCaptor.forClass(AclAuditOperation.class);
        verify(rejectionRecorder).record(operation.capture(), anyList());
        return operation.getValue();
    }

    @SuppressWarnings("unchecked")
    private List<AclAuditEvent> capturedRejectionEvents() {
        ArgumentCaptor<List<AclAuditEvent>> events = ArgumentCaptor.forClass(List.class);
        verify(rejectionRecorder).record(any(), events.capture());
        return events.getValue();
    }

    private NodeGrantEntity userGrant(UUID subjectId, PermissionLevel level) {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(COMPANY_ID);
        entity.setResourceType(ResourceType.FOLDER);
        entity.setResourceId(RESOURCE_ID);
        entity.setSubjectUserId(subjectId);
        entity.setLevel(level.value());
        return entity;
    }

    private NodeGrantEntity everyoneGrant(int level) {
        NodeGrantEntity entity = new NodeGrantEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(COMPANY_ID);
        entity.setResourceType(ResourceType.FOLDER);
        entity.setResourceId(RESOURCE_ID);
        entity.setSubjectEveryone(true);
        entity.setLevel(level);
        return entity;
    }

    private NodeGrantEntity baselineGrant() {
        NodeGrantEntity entity = everyoneGrant(PermissionLevel.WRITE.value());
        entity.setGrantOrigin(GrantOrigin.ROOT_BASELINE);
        return entity;
    }

    private GrantCommand everyoneManageGrant() {
        return GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.MANAGE));
    }

    private GrantCommand manageUserGrant() {
        return GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.MANAGE));
    }

    private String canonicalFingerprintOf(GrantCommand... grants) {
        return fingerprintOf(true, grants);
    }

    private String fingerprintOf(boolean confirmed, GrantCommand... grants) {
        return CanonicalAclFingerprint.fingerprintForRejectedRequest(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_REPLACE,
                java.util.Arrays.stream(grants)
                        .map(grant -> new CanonicalAclFingerprint.GrantInput(grant.subject().type().name(),
                                grant.subject().type() == SubjectType.EVERYONE ? null
                                        : grant.subject().type() == SubjectType.USER
                                                ? grant.subject().companyUserId() : grant.subject().groupId(),
                                grant.capabilities().names()))
                        .toList(),
                confirmed);
    }

    private String deleteFingerprint() {
        return CanonicalAclFingerprint.fingerprintForRejectedRequest(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_DELETE, List.of(), false);
    }

    private String deleteKeyOf(UUID grantId) {
        return "legacy-delete:" + deleteFingerprint() + ":" + grantId;
    }

    private PermissionDeleteCommand deleteCommand(UUID grantId) {
        return new PermissionDeleteCommand(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID, grantId, ACTOR_ID, null,
                AclPayloadContract.LEGACY_INTERNAL_DTO);
    }

    private PermissionReplaceCommand canonical(String idempotencyKey, GrantCommand... grants) {
        return new PermissionReplaceCommand(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID, ACTOR_ID, idempotencyKey,
                AclPayloadContract.CANONICAL, Boolean.TRUE, List.of(grants));
    }

    private PermissionReplaceCommand legacy(GrantCommand... grants) {
        return new PermissionReplaceCommand(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID, ACTOR_ID, null,
                AclPayloadContract.LEGACY_INTERNAL_DTO, null, List.of(grants));
    }

    /** Canonical contract whose payload arrived through the legacy {@code level} shape. */
    private PermissionReplaceCommand nonCanonical(String idempotencyKey) {
        return new PermissionReplaceCommand(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID, ACTOR_ID, idempotencyKey,
                AclPayloadContract.CANONICAL, Boolean.TRUE,
                List.of(GrantCommand.of(SubjectRef.everyone(), AclCapabilities.none())), true);
    }

    // COV-007: generic global audit at the single post-persistence choke-point;
    // the acl_audit_* trail is untouched (recordWithMutation still owns it).

    @Nested
    @DisplayName("COV-007 generic global audit")
    class GlobalAuditCoverage {

        private AuditEventDraft capturedGlobalDraft() {
            ArgumentCaptor<AuditEventDraft> captor = ArgumentCaptor.forClass(AuditEventDraft.class);
            verify(auditRecorder).record(captor.capture());
            return captor.getValue();
        }

        @Test
        @DisplayName("replace (no prior) records PERMISSION_GRANTED once")
        void whenReplaceNewGrant_thenGlobalGrantedOnce() {
            stubSubject(); stubCurrentGrants(); stubInherits(); stubMembership(); stubActor(); stubFreeKey(); runMutation();

            service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.WRITE))));

            AuditEventDraft draft = capturedGlobalDraft();
            assertThat(draft.action()).isEqualTo(AuditAction.PERMISSION_GRANTED);
            assertThat(draft.resourceType()).isEqualTo("FOLDER");
            assertThat(draft.resourceId()).isEqualTo(RESOURCE_ID);
            assertThat(draft.details()).contains("\"grants\":1");
            // ACL trail intact: the operation still went through recordWithMutation.
            verify(auditService).recordWithMutation(any(), anyList(), any(Runnable.class));
        }

        @Test
        @DisplayName("replace (prior managed) records PERMISSION_REPLACED once")
        void whenReplacePriorGrant_thenGlobalReplacedOnce() {
            stubSubject(); stubInherits(); stubMembership(); stubActor(); stubFreeKey(); runMutation();
            doReturn(List.of(userGrant(SUBJECT_ID, PermissionLevel.READ))).when(grantRepository)
                    .findByResource(COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID);

            service.replaceAll(legacy(GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID),
                    AclCapabilities.upTo(PermissionLevel.WRITE))));

            assertThat(capturedGlobalDraft().action()).isEqualTo(AuditAction.PERMISSION_REPLACED);
        }

        @Test
        @DisplayName("delete records PERMISSION_REVOKED once")
        void whenDelete_thenGlobalRevokedOnce() {
            stubSubject();
            UUID grantId = UUID.randomUUID();
            NodeGrantEntity target = userGrant(SUBJECT_ID, PermissionLevel.READ);
            target.setId(grantId);
            doReturn(Optional.of(target)).when(grantRepository).findByIdAndCompany(COMPANY_ID, grantId);
            doReturn(Optional.empty()).when(auditOperationRepository)
                    .findByCompanyIdAndIdempotencyKey(COMPANY_ID, deleteKeyOf(grantId));
            runMutation();

            service.deleteGrant(deleteCommand(grantId));

            AuditEventDraft draft = capturedGlobalDraft();
            assertThat(draft.action()).isEqualTo(AuditAction.PERMISSION_REVOKED);
            assertThat(draft.details()).contains(grantId.toString());
            verify(auditService).recordWithMutation(any(), anyList(), any(Runnable.class));
        }

        @Test
        @DisplayName("global recorder failure on replace propagates 503")
        void whenGlobalRecorderFails_thenReplacePropagates() {
            stubSubject(); stubCurrentGrants(); stubInherits(); stubMembership(); stubActor(); stubFreeKey(); runMutation();
            doThrow(new AuditUnavailableException("audit unavailable"))
                    .when(auditRecorder).record(any(AuditEventDraft.class));

            assertThatThrownBy(() -> service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.WRITE)))))
                    .isInstanceOf(AuditUnavailableException.class);
        }

        @Test
        @DisplayName("replayed replace records nothing")
        void whenReplaceReplayed_thenGlobalRecordsNothing() {
            stubSubject(); stubCurrentGrants(); stubMembership();
            stubExistingOperation(canonicalFingerprintOf(
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.WRITE))),
                    AclAuditOutcome.SUCCESS);

            PermissionReplaceResult result = service.replaceAll(canonical(KEY,
                    GrantCommand.of(SubjectRef.ofUser(SUBJECT_ID), AclCapabilities.upTo(PermissionLevel.WRITE))));

            assertThat(result.replayed()).isTrue();
            verify(auditRecorder, never()).record(any(AuditEventDraft.class));
        }
    }

}
