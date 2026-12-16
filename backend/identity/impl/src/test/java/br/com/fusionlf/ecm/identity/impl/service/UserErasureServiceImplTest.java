package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import br.com.fusionlf.ecm.audit.api.exception.AuditErasureException;
import br.com.fusionlf.ecm.audit.api.service.AuditErasurePort;
import br.com.fusionlf.ecm.audit.api.service.ErasureCounts;
import br.com.fusionlf.ecm.audit.api.service.ErasureLockHandle;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunPort;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunView;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.ErasureHashMismatchException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureIpPartialException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureRunNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureRunInProgressException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureRunTerminalException;
import br.com.fusionlf.ecm.identity.api.exception.SameAdminException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.ErasurePreview;
import br.com.fusionlf.ecm.identity.api.service.ErasureResult;
import br.com.fusionlf.ecm.identity.api.service.UserErasureService;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * LG-003 unit coverage (SPEC §9, TASKS LG-003 scenarios 1–3): the erasure
 * orchestrator is non-transactional, commits the tombstone in its own writer
 * BEFORE the IP window, validates the double confirmation with D-D arithmetic,
 * and never logs original PII nor touches AuditRecorder/AuditAction.
 */
@ExtendWith(MockitoExtension.class)
class UserErasureServiceImplTest {

    private static final UUID SUBJECT = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID ADMIN_A = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID ADMIN_B = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    private static final UUID RUN_ID = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");
    private static final UUID CU_1 = UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee");
    private static final UUID CU_2 = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
    private static final String HASH = UserErasureService.confirmationHash(SUBJECT, 12L, 3L, 10L, 2L);
    private static final String REAL_EMAIL = "maria.real@example.com";
    private static final String REAL_NAME = "Maria Real";

    @Mock
    private UserRepository userRepository;
    @Mock
    private CompanyUserRepository companyUserRepository;
    @Mock
    private AuditErasurePort auditErasurePort;
    @Mock
    private RetentionRunPort retentionRunPort;
    @Mock
    private UserTombstoneWriter userTombstoneWriter;

    @InjectMocks
    private UserErasureServiceImpl service;

    private Logger logger;
    private ListAppender<ILoggingEvent> appender;
    private Level previousLevel;

    @BeforeEach
    void attachLogCapture() {
        logger = (Logger) LoggerFactory.getLogger(UserErasureServiceImpl.class);
        previousLevel = logger.getLevel();
        logger.setLevel(Level.INFO);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        // F1: the service now acquires the advisory lock before any write. Default
        // success for every happy-path test; contention tests override to null.
        lenient().when(auditErasurePort.tryAcquireLock()).thenReturn(new ErasureLockHandle(() -> { }));
    }

    @AfterEach
    void detachLogCapture() {
        logger.detachAppender(appender);
        appender.stop();
        logger.setLevel(previousLevel);
    }

    // ------------------------------------------------------------------
    // requestErasure
    // ------------------------------------------------------------------

    @Test
    @DisplayName("request creates dry RUNNING run with frozen D-A counts + canonical hash")
    @SuppressWarnings("unchecked")
    void whenRequesting_thenDryRunCreatedWithFrozenCounts() {
        stubUser(UserStatus.ACTIVE);
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 10L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));
        doReturn(RUN_ID).when(retentionRunPort).createRun(any(), any(), anyBoolean(), any(), any(), any());

        ErasurePreview preview = service.requestErasure(SUBJECT, ADMIN_A);

        ArgumentCaptor<Map<String, Object>> counts = ArgumentCaptor.forClass(Map.class);
        verify(retentionRunPort).createRun(eq(RunKind.ERASURE), isNull(), eq(true), eq(ADMIN_A), eq(HASH), counts.capture());
        assertThat(counts.getValue())
                .containsEntry("run_kind", "ERASURE")
                .containsEntry("subject_user_id", SUBJECT)
                .containsEntry("by_actor_user_id", 12L)
                .containsEntry("by_actor_company_user_id", 3L)
                .containsEntry("ip_rows", 10L)
                .containsEntry("memberships", 2L)
                .containsEntry("client_ip_erased", 0L)
                .containsEntry("confirmed_snapshot", false);
        assertThat(preview).isEqualTo(new ErasurePreview(SUBJECT, RUN_ID, 12L, 3L, 10L, 2L, HASH, false));
        // dry run: no app_user write, no IP erase
        verify(userRepository, never()).update(any());
        verify(userRepository, never()).save(any());
        verify(auditErasurePort, never()).eraseClientIp(any(), any());
        verify(auditErasurePort, never()).eraseClientIpLocked(any(), any(), any());
        verify(auditErasurePort, never()).tryAcquireLock();
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("request on already ERASED subject still reads counts and marks alreadyErased")
    void whenRequestingErasedSubject_thenPreviewMarksAlreadyErased() {
        stubUser(UserStatus.ERASED);
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 10L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));
        doReturn(RUN_ID).when(retentionRunPort).createRun(any(), any(), anyBoolean(), any(), any(), any());

        ErasurePreview preview = service.requestErasure(SUBJECT, ADMIN_A);

        assertThat(preview.alreadyErased()).isTrue();
        assertThat(preview.clientIpRowsToNull()).isEqualTo(10L);
        verify(retentionRunPort).createRun(any(), any(), anyBoolean(), any(), any(), any());
    }

    @Test
    @DisplayName("request on unknown subject throws 404 and writes no run")
    void whenRequestingUnknownSubject_thenNotFoundAndNoRun() {
        doReturn(Optional.empty()).when(userRepository).findById(SUBJECT);

        assertThatThrownBy(() -> service.requestErasure(SUBJECT, ADMIN_A))
                .isInstanceOf(UserNotFoundException.class);
        verifyNoInteractions(retentionRunPort, auditErasurePort);
    }

    // ------------------------------------------------------------------
    // execute — happy path + ordering
    // ------------------------------------------------------------------

    @Test
    @DisplayName("fresh run: tombstone commits before window, then run completes with final counts")
    @SuppressWarnings("unchecked")
    void whenFreshRun_thenTombstoneThenWindowThenComplete() {
        stubRun(RunStatus.RUNNING, 12L, 3L, 10L, 2L, 0L, false, HASH);
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 10L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));
        doReturn(true).when(userTombstoneWriter).tombstone(SUBJECT);
        doReturn(10L).when(auditErasurePort).eraseClientIpLocked(eq(SUBJECT), eq(List.of(CU_1, CU_2)), any());

        ErasureResult result = service.execute(RUN_ID, ADMIN_B);

        assertThat(result).isEqualTo(new ErasureResult(SUBJECT, RUN_ID, 10L, false, "COMPLETED"));
        ArgumentCaptor<Map<String, Object>> finalCounts = ArgumentCaptor.forClass(Map.class);
        verify(retentionRunPort).completeRun(eq(RUN_ID), eq(ADMIN_B), finalCounts.capture());
        assertThat(finalCounts.getValue())
                .containsEntry("client_ip_erased", 10L)
                .containsEntry("confirmed_snapshot", true)
                .containsEntry("ip_rows", 10L)
                .containsEntry("subject_user_id", SUBJECT);
        InOrder order = inOrder(userTombstoneWriter, auditErasurePort, retentionRunPort);
        order.verify(userTombstoneWriter).tombstone(SUBJECT);
        order.verify(auditErasurePort).eraseClientIpLocked(eq(SUBJECT), eq(List.of(CU_1, CU_2)), any());
        order.verify(retentionRunPort).completeRun(eq(RUN_ID), eq(ADMIN_B), any());
        verify(retentionRunPort, never()).failRun(any(), any(), any(), any(), any());
        assertNoPiiInLogs();
    }

    // ------------------------------------------------------------------
    // execute — partial failure + D-D resume
    // ------------------------------------------------------------------

    @Test
    @DisplayName("partial window failure: failRun(CLIENT_IP) with accumulated progress, then 502")
    @SuppressWarnings("unchecked")
    void whenWindowFailsPartially_thenFailRunWithProgressAndPartialException() {
        stubRun(RunStatus.RUNNING, 12L, 3L, 10L, 2L, 0L, false, HASH);
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 10L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));
        doReturn(true).when(userTombstoneWriter).tombstone(SUBJECT);
        doThrow(new AuditErasureException("window failed", 4L))
                .when(auditErasurePort).eraseClientIpLocked(eq(SUBJECT), eq(List.of(CU_1, CU_2)), any());

        ErasureIpPartialException thrown = catchThrowableOfType(
                () -> service.execute(RUN_ID, ADMIN_B), ErasureIpPartialException.class);

        assertThat(thrown).isNotNull();
        assertThat(thrown.getErasedSoFar()).isEqualTo(4L);
        ArgumentCaptor<Map<String, Object>> failCounts = ArgumentCaptor.forClass(Map.class);
        verify(retentionRunPort).failRun(eq(RUN_ID), eq(ADMIN_B), eq("CLIENT_IP"), anyString(), failCounts.capture());
        assertThat(failCounts.getValue())
                .containsEntry("client_ip_erased", 4L)
                .containsEntry("confirmed_snapshot", true)
                .containsEntry("ip_rows", 10L);
        verify(retentionRunPort, never()).completeRun(any(), any(), any());
        InOrder order = inOrder(userTombstoneWriter, auditErasurePort, retentionRunPort);
        order.verify(userTombstoneWriter).tombstone(SUBJECT);
        order.verify(auditErasurePort).eraseClientIpLocked(eq(SUBJECT), eq(List.of(CU_1, CU_2)), any());
        order.verify(retentionRunPort).failRun(eq(RUN_ID), eq(ADMIN_B), eq("CLIENT_IP"), anyString(), any());
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("resume after FAILED/CLIENT_IP: D-D accepts progress, skips tombstone, completes")
    void whenResumingAfterPartial_thenSkipTombstoneAndComplete() {
        // preview ip_rows=10, persisted progress=4, remaining=6 -> 10-6=4 == progress
        stubRun(RunStatus.FAILED, 12L, 3L, 10L, 2L, 4L, true, HASH);
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 6L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));
        doReturn(false).when(userTombstoneWriter).tombstone(SUBJECT);
        doReturn(6L).when(auditErasurePort).eraseClientIpLocked(eq(SUBJECT), eq(List.of(CU_1, CU_2)), any());

        ErasureResult result = service.execute(RUN_ID, ADMIN_B);

        assertThat(result).isEqualTo(new ErasureResult(SUBJECT, RUN_ID, 6L, true, "COMPLETED"));
        verify(userTombstoneWriter).tombstone(SUBJECT);
        verify(retentionRunPort).completeRun(eq(RUN_ID), eq(ADMIN_B), org.mockito.ArgumentMatchers.argThat(
                counts -> Long.valueOf(10L).equals(counts.get("client_ip_erased"))
                        && Boolean.TRUE.equals(counts.get("confirmed_snapshot"))));
        verify(retentionRunPort, never()).rejectRun(any(), any());
        assertNoPiiInLogs();
    }

    // ------------------------------------------------------------------
    // execute — refusals
    // ------------------------------------------------------------------

    @Test
    @DisplayName("same admin: rejectRun(SAME_ADMIN) + 403, zero writes")
    void whenSameAdmin_thenRejectBeforeAnyWrite() {
        stubRun(RunStatus.RUNNING, 12L, 3L, 10L, 2L, 0L, false, HASH);

        assertThatThrownBy(() -> service.execute(RUN_ID, ADMIN_A))
                .isInstanceOf(SameAdminException.class);
        verify(retentionRunPort).rejectRun(RUN_ID, "SAME_ADMIN");
        verifyNoInteractions(auditErasurePort);
        verify(auditErasurePort, never()).tryAcquireLock();
        verifyNoInteractions(userTombstoneWriter);
        verify(retentionRunPort, never()).completeRun(any(), any(), any());
        verify(retentionRunPort, never()).failRun(any(), any(), any(), any(), any());
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("D-D refusal: progress drift (remaining drop not backed by stored progress) => HASH_MISMATCH")
    void whenProgressDrifts_thenRejectRunAndThrowHashMismatch() {
        // remaining=9, stored progress=0 -> 10-9=1 != 0 -> refuse
        stubRun(RunStatus.RUNNING, 12L, 3L, 10L, 2L, 0L, false, HASH);
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 9L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));

        assertThatThrownBy(() -> service.execute(RUN_ID, ADMIN_B))
                .isInstanceOf(ErasureHashMismatchException.class);
        verify(retentionRunPort).rejectRun(RUN_ID, "HASH_MISMATCH");
        verifyNoInteractions(userTombstoneWriter);
        verify(auditErasurePort, never()).eraseClientIpLocked(any(), any(), any());
        verify(auditErasurePort, never()).tryAcquireLock();
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("count drift: byActor changed => HASH_MISMATCH")
    void whenCountDrifts_thenRejectRunAndThrowHashMismatch() {
        stubRun(RunStatus.RUNNING, 12L, 3L, 10L, 2L, 0L, false, HASH);
        stubMemberships();
        doReturn(new ErasureCounts(13L, 3L, 10L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));

        assertThatThrownBy(() -> service.execute(RUN_ID, ADMIN_B))
                .isInstanceOf(ErasureHashMismatchException.class);
        verify(retentionRunPort).rejectRun(RUN_ID, "HASH_MISMATCH");
        verifyNoInteractions(userTombstoneWriter);
        verify(auditErasurePort, never()).tryAcquireLock();
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("unknown run: 404 with NO rejectRun and zero writes")
    void whenRunUnknown_thenNotFoundWithoutReject() {
        doReturn(Optional.empty()).when(retentionRunPort).findRun(RUN_ID);

        assertThatThrownBy(() -> service.execute(RUN_ID, ADMIN_B))
                .isInstanceOf(ErasureRunNotFoundException.class);
        verify(retentionRunPort, never()).rejectRun(any(), any());
        verifyNoInteractions(auditErasurePort, userTombstoneWriter);
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("non-ERASURE run: anti-oracle 404 with NO rejectRun and zero writes")
    void whenRunIsNotErasure_thenNotFoundWithoutReject() {
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("run_kind", "PURGE");
        counts.put("subject_user_id", SUBJECT);
        RetentionRunView purgeRun = new RetentionRunView(RUN_ID, RunKind.PURGE, RunStatus.RUNNING,
                true, null, HASH, counts, ADMIN_A, null, null, null);
        doReturn(Optional.of(purgeRun)).when(retentionRunPort).findRun(RUN_ID);

        assertThatThrownBy(() -> service.execute(RUN_ID, ADMIN_B, HASH))
                .isInstanceOf(ErasureRunNotFoundException.class);
        verify(retentionRunPort, never()).rejectRun(any(), any());
        verify(auditErasurePort, never()).tryAcquireLock();
        verifyNoInteractions(auditErasurePort, userTombstoneWriter);
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("terminal run: 409 with zero writes and no re-rejection")
    void whenRunTerminal_thenConflictWithoutWrite() {
        stubRun(RunStatus.COMPLETED, 12L, 3L, 10L, 2L, 10L, true, HASH);

        assertThatThrownBy(() -> service.execute(RUN_ID, ADMIN_B))
                .isInstanceOf(ErasureRunTerminalException.class);
        verify(retentionRunPort, never()).rejectRun(any(), any());
        verify(retentionRunPort, never()).completeRun(any(), any(), any());
        verify(retentionRunPort, never()).failRun(any(), any(), any(), any(), any());
        verifyNoInteractions(auditErasurePort, userTombstoneWriter);
        verify(auditErasurePort, never()).tryAcquireLock();
        assertNoPiiInLogs();
    }

    // ------------------------------------------------------------------
    // structural gates
    // ------------------------------------------------------------------

    @Test
    @DisplayName("F2: submitted hash mismatch => rejectRun(HASH_MISMATCH) + 422 BEFORE any write or lock")
    void whenSubmittedHashMismatch_thenRejectBeforeAnyWrite() {
        stubRun(RunStatus.RUNNING, 12L, 3L, 10L, 2L, 0L, false, HASH);
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 10L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));

        assertThatThrownBy(() -> service.execute(RUN_ID, ADMIN_B, "0".repeat(64)))
                .isInstanceOf(ErasureHashMismatchException.class);
        verify(retentionRunPort).rejectRun(RUN_ID, "HASH_MISMATCH");
        verify(auditErasurePort, never()).tryAcquireLock();
        verifyNoInteractions(userTombstoneWriter);
        verify(auditErasurePort, never()).eraseClientIpLocked(any(), any(), any());
        verify(retentionRunPort, never()).completeRun(any(), any(), any());
        verify(retentionRunPort, never()).failRun(any(), any(), any(), any(), any());
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("F1: lock contention => 409 with ZERO run mutation (no failRun/reject/tombstone/window)")
    void whenLockContended_thenConflictWithoutMutation() {
        stubRun(RunStatus.RUNNING, 12L, 3L, 10L, 2L, 0L, false, HASH);
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 10L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));
        doReturn(null).when(auditErasurePort).tryAcquireLock();

        assertThatThrownBy(() -> service.execute(RUN_ID, ADMIN_B, HASH))
                .isInstanceOf(ErasureRunInProgressException.class);
        verify(auditErasurePort).tryAcquireLock();
        verify(retentionRunPort, never()).rejectRun(any(), any());
        verify(retentionRunPort, never()).failRun(any(), any(), any(), any(), any());
        verify(retentionRunPort, never()).completeRun(any(), any(), any());
        verifyNoInteractions(userTombstoneWriter);
        verify(auditErasurePort, never()).eraseClientIpLocked(any(), any(), any());
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("F1: lock acquired before writes, run re-read under lock, handle closed last")
    void whenExecuting_thenLockFirstReReadUnderLockAndClosedLast() throws Exception {
        stubRun(RunStatus.RUNNING, 12L, 3L, 10L, 2L, 0L, false, HASH);
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 10L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));
        doReturn(true).when(userTombstoneWriter).tombstone(SUBJECT);
        doReturn(10L).when(auditErasurePort).eraseClientIpLocked(eq(SUBJECT), eq(List.of(CU_1, CU_2)), any());
        AutoCloseable closer = mock(AutoCloseable.class);
        ErasureLockHandle handle = new ErasureLockHandle(closer);
        when(auditErasurePort.tryAcquireLock()).thenReturn(handle);
        // two distinct reads: fast-fail before lock, authoritative re-read under lock
        when(retentionRunPort.findRun(RUN_ID)).thenReturn(
                Optional.of(runView(RunStatus.RUNNING)), Optional.of(runView(RunStatus.RUNNING)));

        ErasureResult result = service.execute(RUN_ID, ADMIN_B, HASH);

        assertThat(result.status()).isEqualTo("COMPLETED");
        InOrder order = inOrder(auditErasurePort, retentionRunPort, userTombstoneWriter, closer);
        order.verify(auditErasurePort).tryAcquireLock();
        order.verify(retentionRunPort).findRun(RUN_ID); // authoritative re-read under the lock
        order.verify(userTombstoneWriter).tombstone(SUBJECT);
        order.verify(auditErasurePort).eraseClientIpLocked(eq(SUBJECT), eq(List.of(CU_1, CU_2)), eq(handle));
        order.verify(retentionRunPort).completeRun(eq(RUN_ID), eq(ADMIN_B), any());
        order.verify(closer).close();
        verify(retentionRunPort, times(2)).findRun(RUN_ID); // fast-fail + under-lock re-read
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("F1: racer completes between the pre-lock read and lock acquisition => 409 under lock, zero writes")
    void whenRacerCompletesBeforeLock_thenTerminalConflictUnderLock() {
        stubMemberships();
        doReturn(new ErasureCounts(12L, 3L, 10L)).when(auditErasurePort).countForTitular(SUBJECT, List.of(CU_1, CU_2));
        when(retentionRunPort.findRun(RUN_ID)).thenReturn(
                Optional.of(runView(RunStatus.RUNNING)), Optional.of(runView(RunStatus.COMPLETED)));

        assertThatThrownBy(() -> service.execute(RUN_ID, ADMIN_B, HASH))
                .isInstanceOf(ErasureRunTerminalException.class);
        verify(auditErasurePort).tryAcquireLock();
        verifyNoInteractions(userTombstoneWriter);
        verify(auditErasurePort, never()).eraseClientIpLocked(any(), any(), any());
        verify(retentionRunPort, never()).completeRun(any(), any(), any());
        verify(retentionRunPort, never()).failRun(any(), any(), any(), any(), any());
        assertNoPiiInLogs();
    }

    @Test
    @DisplayName("orchestrator has no @Transactional and no AuditRecorder/AuditAction reference")
    void whenOrchestratorInspected_thenNonTransactionalAndNoRecorder() throws Exception {
        assertThat(UserErasureServiceImpl.class.getAnnotation(org.springframework.transaction.annotation.Transactional.class))
                .isNull();
        for (java.lang.reflect.Method method : UserErasureServiceImpl.class.getDeclaredMethods()) {
            assertThat(method.getAnnotation(org.springframework.transaction.annotation.Transactional.class)).isNull();
        }
        String source = Files.readString(Path.of(
                "src/main/java/br/com/fusionlf/ecm/identity/impl/service/UserErasureServiceImpl.java"));
        assertThat(source).doesNotContain("AuditRecorder", "AuditAction");
        assertThat(source).doesNotContain("erase_audit" + "_client_ip_batch", "purge_audit" + "_event_batch");
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private void stubUser(UserStatus status) {
        UserEntity user = new UserEntity();
        user.setId(SUBJECT);
        user.setEmail(REAL_EMAIL);
        user.setName(REAL_NAME);
        user.setUsername("mreal");
        user.setPasswordHash("$2a$10$realhash");
        user.setGlobalStatus(status);
        doReturn(Optional.of(user)).when(userRepository).findById(SUBJECT);
    }

    private void stubMemberships() {
        CompanyUserEntity first = new CompanyUserEntity();
        first.setId(CU_1);
        first.setUserId(SUBJECT);
        CompanyUserEntity second = new CompanyUserEntity();
        second.setId(CU_2);
        second.setUserId(SUBJECT);
        doReturn(List.of(first, second)).when(companyUserRepository).findByUserId(SUBJECT);
    }

    private void stubRun(RunStatus status, long byActor, long byMembership, long ipRows, long memberships,
                         long erasedSoFar, boolean confirmed, String hash) {
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("run_kind", "ERASURE");
        counts.put("subject_user_id", SUBJECT);
        counts.put("by_actor_user_id", byActor);
        counts.put("by_actor_company_user_id", byMembership);
        counts.put("ip_rows", ipRows);
        counts.put("memberships", memberships);
        counts.put("client_ip_erased", erasedSoFar);
        counts.put("confirmed_snapshot", confirmed);
        RetentionRunView view = new RetentionRunView(RUN_ID, RunKind.ERASURE, status, true, null,
                hash, counts, ADMIN_A, null, null, null);
        doReturn(Optional.of(view)).when(retentionRunPort).findRun(RUN_ID);
    }

    private static RetentionRunView runView(RunStatus status) {
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("run_kind", "ERASURE");
        counts.put("subject_user_id", SUBJECT);
        counts.put("by_actor_user_id", 12L);
        counts.put("by_actor_company_user_id", 3L);
        counts.put("ip_rows", 10L);
        counts.put("memberships", 2L);
        counts.put("client_ip_erased", 0L);
        counts.put("confirmed_snapshot", false);
        return new RetentionRunView(RUN_ID, RunKind.ERASURE, status, true, null,
                HASH, counts, ADMIN_A, null, null, null);
    }

    private void assertNoPiiInLogs() {
        assertThat(appender.list)
                .noneMatch(event -> event.getFormattedMessage().contains(REAL_EMAIL)
                        || event.getFormattedMessage().contains(REAL_NAME)
                        || event.getFormattedMessage().contains("mreal")
                        || event.getFormattedMessage().contains("$2a$10$realhash"));
    }
}
