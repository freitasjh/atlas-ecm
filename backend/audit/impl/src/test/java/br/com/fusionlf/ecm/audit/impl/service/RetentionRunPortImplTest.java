package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import br.com.fusionlf.ecm.audit.api.exception.RetentionRunClaimException;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunView;
import br.com.fusionlf.ecm.audit.impl.entity.RetentionPurgeRunEntity;
import br.com.fusionlf.ecm.audit.impl.repository.RetentionPurgeRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit gate for {@link RetentionRunPortImpl} (RT-012, TDD-first): the run-row
 * lifecycle of SPEC §5.5 — create commits RUNNING with {@code counts.run_kind}
 * injected by the port, complete/fail flip {@code dry_run=false} in the closing
 * tx, reject preserves {counts} and never flips, {@code findRun} derives
 * {@code runKind} from {@code counts.run_kind}. The repository is a Mockito mock
 * (house stack, precedent {@code AuditRecorderImplTest}).
 */
@ExtendWith(MockitoExtension.class)
class RetentionRunPortImplTest {

    private static final UUID RUN_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID COMPANY_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID REQUESTED_BY = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    private static final UUID APPROVED_BY = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");
    private static final UUID SUBJECT_ID = UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee");
    private static final String HASH = "a".repeat(64);
    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-18T10:00:00Z");
    private static final OffsetDateTime FIXED_NOW =
            OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock
    private RetentionPurgeRunRepository repository;

    private RetentionRunPortImpl port;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
        port = new RetentionRunPortImpl(repository, clock);
        // F1(d) CAS: default claim succeeds; tests that simulate a lost race override to 0.
        lenient().when(repository.claimStatus(any(UUID.class), any(RunStatus.class), any()))
                .thenReturn(1);
    }

    private static Map<String, Object> counts(Object... pairs) {
        Map<String, Object> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private RetentionPurgeRunEntity existingRun(RunStatus status, boolean dryRun,
                                                Map<String, Object> storedCounts) {
        RetentionPurgeRunEntity entity = new RetentionPurgeRunEntity();
        entity.setRunId(RUN_ID);
        entity.setCompanyId(COMPANY_ID);
        entity.setDryRun(dryRun);
        entity.setStatus(status);
        entity.setRequestedBy(REQUESTED_BY);
        entity.setConfirmationHash(HASH);
        entity.setCounts(storedCounts);
        entity.setStartedAt(FIXED_NOW.minusHours(1));
        return entity;
    }

    // ---- createRun ----------------------------------------------------------

    @Test
    @DisplayName("createRun: RUNNING committed row, generated id, run_kind injected from the RunKind param (SPEC §5.5)")
    void createRunInjectsRunKindAndStartsRunning() {
        Map<String, Object> dryCounts = counts("binaries_deleted", 3L, "audit_events_deleted", 5L);
        when(repository.save(any(RetentionPurgeRunEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UUID runId = port.createRun(RunKind.PURGE, COMPANY_ID, true, REQUESTED_BY, HASH, dryCounts);

        assertThat(runId).isNotNull();
        ArgumentCaptor<RetentionPurgeRunEntity> captor =
                ArgumentCaptor.forClass(RetentionPurgeRunEntity.class);
        verify(repository).save(captor.capture());
        RetentionPurgeRunEntity saved = captor.getValue();
        assertThat(saved.getRunId()).isEqualTo(runId);
        assertThat(saved.getStatus()).isEqualTo(RunStatus.RUNNING);
        assertThat(saved.isDryRun()).isTrue();
        assertThat(saved.getCompanyId()).isEqualTo(COMPANY_ID);
        assertThat(saved.getRequestedBy()).isEqualTo(REQUESTED_BY);
        assertThat(saved.getApprovedBy()).isNull();
        assertThat(saved.getConfirmationHash()).isEqualTo(HASH);
        assertThat(saved.getStartedAt()).isEqualTo(FIXED_NOW);
        assertThat(saved.getFinishedAt()).isNull();
        assertThat(saved.getCounts())
                .containsEntry("run_kind", "PURGE")
                .containsEntry("binaries_deleted", 3L)
                .containsEntry("audit_events_deleted", 5L);
    }

    @Test
    @DisplayName("createRun ERASURE: company NULL + subject_user_id preserved + run_kind=ERASURE overwrites a stale value")
    void createRunErasureKeepsSubjectAndOverwritesRunKind() {
        Map<String, Object> erasureCounts = counts(
                "run_kind", "PURGE",
                "subject_user_id", SUBJECT_ID.toString(),
                "client_ip_erased", 0L,
                "ip_rows", 10L);
        when(repository.save(any(RetentionPurgeRunEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        port.createRun(RunKind.ERASURE, null, false, REQUESTED_BY, HASH, erasureCounts);

        ArgumentCaptor<RetentionPurgeRunEntity> captor =
                ArgumentCaptor.forClass(RetentionPurgeRunEntity.class);
        verify(repository).save(captor.capture());
        RetentionPurgeRunEntity saved = captor.getValue();
        assertThat(saved.getCompanyId()).isNull();
        assertThat(saved.isDryRun()).isFalse();
        assertThat(saved.getCounts())
                .containsEntry("run_kind", "ERASURE")
                .containsEntry("subject_user_id", SUBJECT_ID.toString())
                .containsEntry("client_ip_erased", 0L);
    }

    @Test
    @DisplayName("createRun does not mutate the caller's counts map")
    void createRunDoesNotMutateCallerCounts() {
        Map<String, Object> dryCounts = counts("binaries_deleted", 1L);
        when(repository.save(any(RetentionPurgeRunEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        port.createRun(RunKind.PURGE, COMPANY_ID, true, REQUESTED_BY, HASH, dryCounts);

        assertThat(dryCounts).doesNotContainKey("run_kind");
    }

    // ---- completeRun --------------------------------------------------------

    @Test
    @DisplayName("completeRun: COMPLETED + approvedBy + final counts + finishedAt + dry_run=false flip in the closing tx (SPEC §5.4/D-A)")
    void completeRunFlipsDryRunAndStampsClosure() {
        RetentionPurgeRunEntity running = existingRun(RunStatus.RUNNING, true,
                counts("run_kind", "PURGE", "binaries_deleted", 3L));
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(running));
        Map<String, Object> finalCounts = counts(
                "run_kind", "PURGE", "binaries_deleted", 3L, "audit_events_deleted", 7L);

        port.completeRun(RUN_ID, APPROVED_BY, finalCounts);

        assertThat(running.getStatus()).isEqualTo(RunStatus.COMPLETED);
        assertThat(running.getApprovedBy()).isEqualTo(APPROVED_BY);
        assertThat(running.isDryRun()).isFalse();
        assertThat(running.getFinishedAt()).isEqualTo(FIXED_NOW);
        assertThat(running.getCounts()).isEqualTo(finalCounts);
        verify(repository, never()).save(any(RetentionPurgeRunEntity.class));
    }

    @Test
    @DisplayName("completeRun on a missing run fails loudly (IllegalArgumentException) and writes nothing")
    void completeRunMissingRunFailsLoudly() {
        when(repository.findById(RUN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> port.completeRun(RUN_ID, APPROVED_BY, Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(RUN_ID.toString());
        verify(repository, never()).save(any(RetentionPurgeRunEntity.class));
    }

    // ---- failRun ------------------------------------------------------------

    @Test
    @DisplayName("failRun CLIENT_IP: FAILED + failed_step + failure_reason + progress counts merged + flip (SPEC-002 §6.4)")
    void failRunPersistsClientIpProgress() {
        Map<String, Object> stored = counts(
                "run_kind", "ERASURE",
                "subject_user_id", SUBJECT_ID.toString(),
                "client_ip_erased", 0L,
                "ip_rows", 10L,
                "confirmed_snapshot", false);
        RetentionPurgeRunEntity running = existingRun(RunStatus.RUNNING, true, stored);
        running.setCompanyId(null);
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(running));

        port.failRun(RUN_ID, APPROVED_BY, "CLIENT_IP", "window unavailable",
                counts("client_ip_erased", 4L, "confirmed_snapshot", true));

        assertThat(running.getStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(running.getApprovedBy()).isEqualTo(APPROVED_BY);
        assertThat(running.isDryRun()).isFalse();
        assertThat(running.getFinishedAt()).isEqualTo(FIXED_NOW);
        assertThat(running.getCounts())
                .containsEntry("run_kind", "ERASURE")
                .containsEntry("subject_user_id", SUBJECT_ID.toString())
                .containsEntry("failed_step", "CLIENT_IP")
                .containsEntry("failure_reason", "window unavailable")
                .containsEntry("client_ip_erased", 4L)
                .containsEntry("confirmed_snapshot", true)
                .containsEntry("ip_rows", 10L);
    }

    @Test
    @DisplayName("failRun keeps the run_kind of the stored counts even when the progress map carries another one")
    void failRunNeverRewritesRunKind() {
        RetentionPurgeRunEntity running = existingRun(RunStatus.RUNNING, true,
                counts("run_kind", "PURGE", "binaries_deleted", 2L));
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(running));

        port.failRun(RUN_ID, null, "AUDIT_EVENT", "function raised 42501",
                counts("run_kind", "ERASURE", "audit_events_deleted", 1L));

        assertThat(running.getCounts())
                .containsEntry("run_kind", "PURGE")
                .containsEntry("failed_step", "AUDIT_EVENT")
                .containsEntry("failure_reason", "function raised 42501")
                .containsEntry("audit_events_deleted", 1L);
    }

    // ---- rejectRun ----------------------------------------------------------

    @Test
    @DisplayName("rejectRun: REJECTED + rejection_reason in-place, counts preserved, dry_run NOT flipped (SPEC §5.4/D-A)")
    void rejectRunPreservesCountsWithoutFlip() {
        Map<String, Object> stored = counts(
                "run_kind", "PURGE", "binaries_deleted", 3L, "audit_events_deleted", 5L);
        RetentionPurgeRunEntity running = existingRun(RunStatus.RUNNING, true, stored);
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(running));

        port.rejectRun(RUN_ID, "SAME_ADMIN");

        assertThat(running.getStatus()).isEqualTo(RunStatus.REJECTED);
        assertThat(running.isDryRun()).isTrue();
        assertThat(running.getFinishedAt()).isEqualTo(FIXED_NOW);
        assertThat(running.getApprovedBy()).isNull();
        assertThat(running.getCounts())
                .containsEntry("run_kind", "PURGE")
                .containsEntry("binaries_deleted", 3L)
                .containsEntry("audit_events_deleted", 5L)
                .containsEntry("rejection_reason", "SAME_ADMIN");
    }

    @Test
    @DisplayName("rejectRun on a missing run fails loudly and writes nothing")
    void rejectRunMissingRunFailsLoudly() {
        when(repository.findById(RUN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> port.rejectRun(RUN_ID, "HASH_MISMATCH"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repository, never()).save(any(RetentionPurgeRunEntity.class));
    }

    // ---- findRun ------------------------------------------------------------

    @Test
    @DisplayName("findRun of a missing id is Optional.empty (the caller decides 404/422 — SPEC §5.5)")
    void findRunMissingIsEmpty() {
        when(repository.findById(RUN_ID)).thenReturn(Optional.empty());

        assertThat(port.findRun(RUN_ID)).isEmpty();
    }

    @Test
    @DisplayName("findRun maps the row and derives runKind from counts.run_kind (Integer/Long JSON numbers pass through raw)")
    void findRunDerivesRunKind() {
        Map<String, Object> stored = counts(
                "run_kind", "ERASURE", "client_ip_erased", 4, "ip_rows", 10L);
        RetentionPurgeRunEntity entity = existingRun(RunStatus.FAILED, false, stored);
        entity.setCompanyId(null);
        entity.setApprovedBy(APPROVED_BY);
        entity.setFinishedAt(FIXED_NOW);
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(entity));

        Optional<RetentionRunView> view = port.findRun(RUN_ID);

        assertThat(view).isPresent();
        RetentionRunView found = view.get();
        assertThat(found.runId()).isEqualTo(RUN_ID);
        assertThat(found.runKind()).isEqualTo(RunKind.ERASURE);
        assertThat(found.status()).isEqualTo(RunStatus.FAILED);
        assertThat(found.dryRun()).isFalse();
        assertThat(found.companyId()).isNull();
        assertThat(found.confirmationHash()).isEqualTo(HASH);
        assertThat(found.requestedBy()).isEqualTo(REQUESTED_BY);
        assertThat(found.approvedBy()).isEqualTo(APPROVED_BY);
        assertThat(found.startedAt()).isEqualTo(FIXED_NOW.minusHours(1));
        assertThat(found.finishedAt()).isEqualTo(FIXED_NOW);
        assertThat(found.counts()).containsEntry("client_ip_erased", 4);
    }

    @Test
    @DisplayName("findRun with missing/unknown counts.run_kind is an integrity error (SPEC §5.4: run_kind ausente ⇒ erro de integridade)")
    void findRunWithoutRunKindIsIntegrityError() {
        RetentionPurgeRunEntity entity = existingRun(RunStatus.RUNNING, true,
                counts("binaries_deleted", 1L));
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(entity));

        assertThatThrownBy(() -> port.findRun(RUN_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("run_kind");
    }

    @Test
    @DisplayName("findRun with an unknown run_kind literal is an integrity error, never a silent default")
    void findRunWithUnknownRunKindIsIntegrityError() {
        RetentionPurgeRunEntity entity = existingRun(RunStatus.RUNNING, true,
                counts("run_kind", "SOMETHING_ELSE"));
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(entity));

        assertThatThrownBy(() -> port.findRun(RUN_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("run_kind");
    }

    // ---- transactional posture (reflection, precedent AuditRecorderImplTest) --

    @Test
    @DisplayName("F1(d): completeRun claims only from RUNNING/FAILED; losing the CAS => 409 and no write")
    void completeRunLostClaimThrowsConflict() {
        RetentionPurgeRunEntity running = existingRun(RunStatus.RUNNING, true,
                counts("run_kind", "PURGE", "binaries_deleted", 3L));
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(running));
        when(repository.claimStatus(RUN_ID, RunStatus.COMPLETED, java.util.List.of(RunStatus.RUNNING, RunStatus.FAILED)))
                .thenReturn(0);

        assertThatThrownBy(() -> port.completeRun(RUN_ID, APPROVED_BY, Map.of("run_kind", "PURGE")))
                .isInstanceOf(RetentionRunClaimException.class);
        assertThat(running.getStatus()).isEqualTo(RunStatus.RUNNING);
        assertThat(running.getApprovedBy()).isNull();
        verify(repository, never()).save(any(RetentionPurgeRunEntity.class));
    }

    @Test
    @DisplayName("F1(d): rejectRun claims only from RUNNING — a FAILED run cannot be erased by a stale reject")
    void rejectRunGuardsRunningOnly() {
        RetentionPurgeRunEntity failed = existingRun(RunStatus.FAILED, false,
                counts("run_kind", "ERASURE", "client_ip_erased", 2L));
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(failed));
        when(repository.claimStatus(RUN_ID, RunStatus.REJECTED, java.util.List.of(RunStatus.RUNNING)))
                .thenReturn(0);

        assertThatThrownBy(() -> port.rejectRun(RUN_ID, "HASH_MISMATCH"))
                .isInstanceOf(RetentionRunClaimException.class);
        assertThat(failed.getStatus()).isEqualTo(RunStatus.FAILED);
    }

    @Test
    @DisplayName("F1(d): failRun/resume claim allows the non-terminal FAILED status")
    void failRunClaimAllowsFailedResume() {
        RetentionPurgeRunEntity failed = existingRun(RunStatus.FAILED, false,
                counts("run_kind", "ERASURE", "client_ip_erased", 2L));
        when(repository.findById(RUN_ID)).thenReturn(Optional.of(failed));

        port.failRun(RUN_ID, APPROVED_BY, "CLIENT_IP", "window failed",
                counts("client_ip_erased", 4L));

        verify(repository).claimStatus(RUN_ID, RunStatus.FAILED,
                java.util.List.of(RunStatus.RUNNING, RunStatus.FAILED));
        assertThat(failed.getStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(failed.getCounts()).containsEntry("client_ip_erased", 4L);
    }

    @Test
    @DisplayName("createRun/completeRun/failRun/rejectRun are @Transactional(REQUIRES_NEW) — own committed tx per SPEC §5.2")
    void writeMethodsAreRequiresNew() throws Exception {
        assertRequiresNew("createRun", RunKind.class, UUID.class, boolean.class, UUID.class,
                String.class, Map.class);
        assertRequiresNew("completeRun", UUID.class, UUID.class, Map.class);
        assertRequiresNew("failRun", UUID.class, UUID.class, String.class, String.class, Map.class);
        assertRequiresNew("rejectRun", UUID.class, String.class);
    }

    @Test
    @DisplayName("findRun is a plain read: no @Transactional write tx on the method or the class")
    void findRunHasNoWriteTransaction() throws Exception {
        Method findRun = RetentionRunPortImpl.class.getMethod("findRun", UUID.class);
        assertThat(findRun.getAnnotation(Transactional.class)).isNull();
        assertThat(RetentionRunPortImpl.class.getAnnotation(Transactional.class)).isNull();
    }

    private void assertRequiresNew(String methodName, Class<?>... parameterTypes) throws Exception {
        Method method = RetentionRunPortImpl.class.getMethod(methodName, parameterTypes);
        Transactional transactional = method.getAnnotation(Transactional.class);
        assertThat(transactional).as(methodName).isNotNull();
        assertThat(transactional.propagation()).as(methodName)
                .isEqualTo(Propagation.REQUIRES_NEW);
    }
}
