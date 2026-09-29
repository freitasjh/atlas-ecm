package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditEvent;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOperation;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOutcome;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclEventAction;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclOperationAction;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditEventEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditOperationEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclAuditEventRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclAuditOperationRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AclAuditServiceImplTest {

    private static final UUID COMPANY_ID = UUID.fromString("d0000000-0000-4000-8000-000000000001");
    private static final UUID ACTOR_ID = UUID.fromString("d0000000-0000-4000-8000-000000000002");
    private static final UUID RESOURCE_ID = UUID.fromString("d0000000-0000-4000-8000-000000000003");
    private static final UUID SUBJECT_ID = UUID.fromString("d0000000-0000-4000-8000-000000000004");
    private static final Instant OCCURRED_AT = Instant.parse("2026-09-24T10:00:00Z");
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);

    @Mock
    private AclAuditOperationRepository operationRepository;

    @Mock
    private AclAuditEventRepository eventRepository;

    @InjectMocks
    private AclAuditServiceImpl service;

    @Test
    @DisplayName("whenSuccessRecordedWithMutation_thenOperationAndEventsFlushBeforeCommitBoundary")
    void whenSuccessRecordedWithMutation_thenOperationAndEventsFlushBeforeCommitBoundary() {
        AclAuditOperation operation = operation(AclAuditOutcome.SUCCESS, "key-success", HASH_A, null);
        AclAuditEvent event = event(operation, AclAuditOutcome.SUCCESS);
        Runnable mutation = () -> { };

        service.recordWithMutation(operation, List.of(event), mutation);

        verify(operationRepository).save(any(AclAuditOperationEntity.class));
        verify(eventRepository).save(any(AclAuditEventEntity.class));
        verify(operationRepository).flush();
    }

    @Test
    @DisplayName("whenRejectedRecorded_thenNoGrantMutationIsRun")
    void whenRejectedRecorded_thenNoGrantMutationIsRun() {
        AclAuditOperation operation = operation(AclAuditOutcome.REJECTED, "key-rejected", HASH_A,
                "ACL_LEVEL_NOT_CUMULATIVE");
        AclAuditEvent event = event(operation, AclAuditOutcome.REJECTED);
        Runnable mutation = () -> { };

        service.recordWithMutation(operation, List.of(event), mutation);

        verify(operationRepository).save(any(AclAuditOperationEntity.class));
        verify(eventRepository).save(any(AclAuditEventEntity.class));
        verify(operationRepository).flush();
    }

    @Test
    @DisplayName("whenOperationFails_thenReturnServiceUnavailableAndDoNotAuthorize")
    void whenOperationFails_thenReturnServiceUnavailableAndDoNotAuthorize() {
        AclAuditOperation operation = operation(AclAuditOutcome.SUCCESS, "key-operation-failure", HASH_A, null);
        AclAuditEvent event = event(operation, AclAuditOutcome.SUCCESS);
        doThrow(new IllegalStateException("operation storage unavailable"))
                .when(operationRepository).flush();

        assertThatThrownBy(() -> service.recordWithMutation(operation, List.of(event), () -> { }))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(503));
    }

    @Test
    @DisplayName("whenChildFails_thenReturnServiceUnavailable")
    void whenChildFails_thenReturnServiceUnavailable() {
        AclAuditOperation operation = operation(AclAuditOutcome.SUCCESS, "key-child-failure", HASH_A, null);
        AclAuditEvent event = event(operation, AclAuditOutcome.SUCCESS);
        doThrow(new IllegalStateException("child storage unavailable"))
                .when(eventRepository).save(any(AclAuditEventEntity.class));

        assertThatThrownBy(() -> service.recordWithMutation(operation, List.of(event), () -> { }))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(503));
    }

    @Test
    @DisplayName("whenSameKeyAndFingerprintReplayed_thenReturnWithoutRowsOrMutation")
    void whenSameKeyAndFingerprintReplayed_thenReturnWithoutRowsOrMutation() {
        AclAuditOperation operation = operation(AclAuditOutcome.SUCCESS, "key-replay", HASH_A, null);
        AclAuditOperationEntity existing = new AclAuditOperationEntity();
        existing.setRequestFingerprint(HASH_A);
        existing.setOutcome(AclAuditOutcome.SUCCESS);
        when(operationRepository.findByCompanyIdAndIdempotencyKey(COMPANY_ID, "key-replay"))
                .thenReturn(Optional.of(existing));

        service.recordWithMutation(operation, List.of(event(operation, AclAuditOutcome.SUCCESS)), () -> {
            throw new AssertionError("replay must not mutate grants");
        });

        verify(operationRepository, never()).save(any(AclAuditOperationEntity.class));
        verify(eventRepository, never()).save(any(AclAuditEventEntity.class));
    }

    @Test
    @DisplayName("whenSameKeyHasDifferentFingerprint_thenReturnConflictWithoutMutation")
    void whenSameKeyHasDifferentFingerprint_thenReturnConflictWithoutMutation() {
        AclAuditOperation operation = operation(AclAuditOutcome.SUCCESS, "key-conflict", HASH_B, null);
        AclAuditOperationEntity existing = new AclAuditOperationEntity();
        existing.setRequestFingerprint(HASH_A);
        existing.setOutcome(AclAuditOutcome.SUCCESS);
        when(operationRepository.findByCompanyIdAndIdempotencyKey(COMPANY_ID, "key-conflict"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.recordWithMutation(operation,
                List.of(event(operation, AclAuditOutcome.SUCCESS)), () -> { }))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(409));
        verify(operationRepository, never()).save(any(AclAuditOperationEntity.class));
    }

    @Test
    @DisplayName("whenRejectedKeyIsReusedByValidRequest_thenReturnConflict")
    void whenRejectedKeyIsReusedByValidRequest_thenReturnConflict() {
        AclAuditOperation operation = operation(AclAuditOutcome.SUCCESS, "key-rejected-reuse", HASH_A, null);
        AclAuditOperationEntity existing = new AclAuditOperationEntity();
        existing.setRequestFingerprint(HASH_A);
        existing.setOutcome(AclAuditOutcome.REJECTED);
        when(operationRepository.findByCompanyIdAndIdempotencyKey(COMPANY_ID, "key-rejected-reuse"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.recordWithMutation(operation,
                List.of(event(operation, AclAuditOutcome.SUCCESS)), () -> { }))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(409));
    }

    @Test
    @DisplayName("whenDeleteOrInheritanceActionUsesChildCatalog_thenRecordCanonicalEvent")
    void whenDeleteOrInheritanceActionUsesChildCatalog_thenRecordCanonicalEvent() {
        AclAuditOperation delete = operation(AclAuditOutcome.SUCCESS, "key-delete", HASH_A, null,
                AclOperationAction.GRANT_DELETE);
        AclAuditEvent removed = AclAuditEvent.of(
                UUID.randomUUID(), delete.operationId(), COMPANY_ID, AclEventAction.GRANT_REMOVED,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), PermissionLevel.READ, null,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none());

        service.record(delete, List.of(removed));

        verify(operationRepository).save(any(AclAuditOperationEntity.class));
        verify(eventRepository).save(any(AclAuditEventEntity.class));
    }

    @Test
    @DisplayName("whenInheritanceRevocationAndMoveActionsUseNormativeChildren_thenPersistAll")
    void whenInheritanceRevocationAndMoveActionsUseNormativeChildren_thenPersistAll() {
        AclAuditOperation inheritance = operation(AclAuditOutcome.SUCCESS, "key-inheritance", HASH_A, null,
                AclOperationAction.GRANT_INHERITANCE);
        AclAuditOperation revocation = operation(AclAuditOutcome.SUCCESS, "key-revocation", HASH_A, null,
                AclOperationAction.REVOCATION);
        AclAuditOperation move = operation(AclAuditOutcome.SUCCESS, "key-move", HASH_A, null,
                AclOperationAction.MOVE_RESET);
        AclAuditEvent updated = AclAuditEvent.of(
                UUID.randomUUID(), inheritance.operationId(), COMPANY_ID, AclEventAction.GRANT_UPDATED,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), PermissionLevel.READ, PermissionLevel.WRITE,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none());
        AclAuditEvent revoked = AclAuditEvent.of(
                UUID.randomUUID(), revocation.operationId(), COMPANY_ID, AclEventAction.GRANT_REMOVED,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), PermissionLevel.READ, null,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none());
        AclAuditEvent moved = AclAuditEvent.of(
                UUID.randomUUID(), move.operationId(), COMPANY_ID, AclEventAction.GRANT_REMOVED,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), PermissionLevel.READ, null,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none());

        service.record(inheritance, List.of(updated));
        service.record(revocation, List.of(revoked));
        service.record(move, List.of(moved));

        verify(operationRepository, times(3)).save(any(AclAuditOperationEntity.class));
        verify(eventRepository, times(3)).save(any(AclAuditEventEntity.class));
    }

    @Test
    @DisplayName("whenFailedOutcomeReachesAdapter_thenNoLocalRowsAnd503")
    void whenFailedOutcomeReachesAdapter_thenNoLocalRowsAnd503() {
        AclAuditOperation operation = operation(AclAuditOutcome.FAILED, "key-failed", HASH_A, "ACL_AUDIT_FAILED");
        AclAuditEvent event = event(operation, AclAuditOutcome.FAILED);

        assertThatThrownBy(() -> service.record(operation, List.of(event)))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(503));
        verify(operationRepository, never()).save(any(AclAuditOperationEntity.class));
        verify(eventRepository, never()).save(any(AclAuditEventEntity.class));
    }

    private AclAuditOperation operation(AclAuditOutcome outcome, String key, String fingerprint, String errorCode) {
        return operation(outcome, key, fingerprint, errorCode, AclOperationAction.GRANT_REPLACE);
    }

    private AclAuditOperation operation(AclAuditOutcome outcome, String key, String fingerprint, String errorCode,
                                        AclOperationAction action) {
        return new AclAuditOperation(
                UUID.randomUUID(), COMPANY_ID, ACTOR_ID, ResourceType.DOCUMENT, RESOURCE_ID, action, outcome,
                OCCURRED_AT, UUID.randomUUID(), false, key, fingerprint, HASH_A, errorCode);
    }

    private AclAuditEvent event(AclAuditOperation operation, AclAuditOutcome outcome) {
        AclEventAction action = operation.action() == AclOperationAction.GRANT_DELETE
                ? AclEventAction.GRANT_REMOVED : AclEventAction.GRANT_UPDATED;
        return AclAuditEvent.of(
                UUID.randomUUID(), operation.operationId(), COMPANY_ID, action,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), outcome == AclAuditOutcome.SUCCESS
                ? PermissionLevel.READ : null, outcome == AclAuditOutcome.SUCCESS
                ? PermissionLevel.WRITE : null, outcome, OCCURRED_AT,
                AclAuditEvent.SubjectMetadata.none());
    }
}
