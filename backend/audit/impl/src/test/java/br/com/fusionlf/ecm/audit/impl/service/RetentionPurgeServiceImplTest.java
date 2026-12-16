package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditPurgePort;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditPurgeResult;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import br.com.fusionlf.ecm.audit.api.exception.RetentionPurgeExecutionException;
import br.com.fusionlf.ecm.audit.api.exception.RetentionPurgeRejectedException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeRequest;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunPort;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunView;
import br.com.fusionlf.ecm.audit.impl.repository.AuditEventPurgeRepository;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgePort;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgeResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import org.mockito.junit.jupiter.MockitoSettings;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit gate for {@link RetentionPurgeServiceImpl} (RT-007): canonical-hash
 * vectors, RUNNING-&gt;COMPLETED/FAILED/REJECTED flows, dry parity via the
 * count mirrors, dedicated-connection lock discipline and the tenant-only
 * recorder rule (SPEC section 5.2/5.4/5.5/7.2). All ports are fakes; the
 * {@link TransactionTemplate} executes inline (no Spring tx) so the recorder
 * choreography is observable.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RetentionPurgeServiceImplTest {

    private static final UUID COMPANY_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID OTHER_COMPANY = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID REQUESTER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CONFIRMER = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID RUN_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final OffsetDateTime NOW =
            OffsetDateTime.ofInstant(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC);

    @Mock private RetentionRunPort runPort;
    @Mock private DocumentPurgePort documentPurgePort;
    @Mock private AclAuditPurgePort aclAuditPurgePort;
    @Mock private AuditEventPurgeRepository auditEventPurgeRepository;
    @Mock private RetentionBatchExecutor batchExecutor;
    @Mock private AuditRecorder auditRecorder;
    @Mock private DataSource dataSource;
    @Mock private Connection connection;
    @Mock private PreparedStatement lockStatement;
    @Mock private PreparedStatement unlockStatement;
    @Mock private ResultSet lockResult;
    @Mock private ResultSet unlockResult;

    private RetentionPurgeServiceImpl service;

    @BeforeEach
    void setUp() throws Exception {
        TransactionTemplate inline = inlineTransactions();
        service = new RetentionPurgeServiceImpl(runPort, documentPurgePort, aclAuditPurgePort,
                auditEventPurgeRepository, batchExecutor, auditRecorder, dataSource, inline,
                Clock.fixed(NOW.toInstant(), ZoneOffset.UTC), true, false, 500);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(RetentionPurgeServiceImpl.LOCK_SQL)).thenReturn(lockStatement);
        when(connection.prepareStatement(RetentionPurgeServiceImpl.UNLOCK_SQL)).thenReturn(unlockStatement);
        when(lockStatement.executeQuery()).thenReturn(lockResult);
        when(lockResult.next()).thenReturn(true);
        when(lockResult.getBoolean(1)).thenReturn(true);
        when(unlockStatement.executeQuery()).thenReturn(unlockResult);
    }

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    // ---------------------------------------------------------------
    // canonical hash vectors (SPEC section 5.4 / TASKS RT-007 freeze)
    // ---------------------------------------------------------------

    @Test
    @DisplayName("canonical form is digit-exact and the hash is lowercase-hex SHA-256 of it")
    void canonicalVectorExact() throws Exception {
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("binaries_deleted", 2L);
        counts.put("documents_deleted", 3L);
        counts.put("document_versions_deleted", 5L);
        counts.put("document" + "_locks_deleted", 1L);
        counts.put("contents_deleted", 4L);
        counts.put("acl_audit_events_deleted", 6L);
        counts.put("acl_audit_operations_deleted", 7L);
        counts.put("audit_events_deleted", 8L);

        String canonical = RetentionPurgeServiceImpl.canonical(COMPANY_ID, counts);

        assertThat(canonical).isEqualTo("company=" + COMPANY_ID
                + ";binaries_deleted=2;documents_deleted=3;document_versions_deleted=5"
                + ";document" + "_locks" + "_deleted=1;contents_deleted=4;acl_audit_events_deleted=6"
                + ";acl_audit_operations_deleted=7;audit_events_deleted=8");
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(canonical.getBytes(StandardCharsets.UTF_8));
        StringBuilder expected = new StringBuilder(64);
        for (byte b : digest) {
            expected.append(String.format("%02x", b));
        }
        assertThat(RetentionPurgeServiceImpl.confirmationHash(COMPANY_ID, counts))
                .isEqualTo(expected.toString()).hasSize(64);
    }

    @Test
    @DisplayName("canonical company slot is the literal GLOBAL for a null tenant")
    void canonicalGlobalSlot() {
        assertThat(RetentionPurgeServiceImpl.canonical(null, RetentionPurgeServiceImpl.zeroCounts()))
                .startsWith("company=GLOBAL;");
    }

    // ---------------------------------------------------------------
    // request
    // ---------------------------------------------------------------

    @Test
    @DisplayName("requestManualPurge: dry counts via mirrors only, hash over them, trail before createRun")
    void requestManualPurgeHappyPath() {
        CompanyContext.set(COMPANY_ID, REQUESTER, List.of());
        when(documentPurgePort.countPurgable(eq(NOW), eq(COMPANY_ID))).thenReturn(3L);
        when(aclAuditPurgePort.countExpirable(eq(NOW), eq(COMPANY_ID))).thenReturn(4L);
        when(auditEventPurgeRepository.countEligibleAuditEvents(eq(NOW), eq(COMPANY_ID))).thenReturn(5L);
        when(runPort.createRun(eq(RunKind.PURGE), eq(COMPANY_ID), eq(true), eq(REQUESTER),
                anyString(), any())).thenReturn(RUN_ID);

        UUID runId = service.requestManualPurge(new RetentionPurgeRequest(COMPANY_ID, false));

        assertThat(runId).isEqualTo(RUN_ID);
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> counts = ArgumentCaptor.forClass(Map.class);
        InOrder order = inOrder(auditRecorder, runPort);
        order.verify(auditRecorder).record(any(AuditEventDraft.class));
        order.verify(runPort).createRun(eq(RunKind.PURGE), eq(COMPANY_ID), eq(true), eq(REQUESTER),
                hash.capture(), counts.capture());
        Map<String, Object> expectedDry = RetentionPurgeServiceImpl.zeroCounts();
        expectedDry.put("documents_deleted", 3L);
        expectedDry.put("acl_audit_events_deleted", 4L);
        expectedDry.put("audit_events_deleted", 5L);
        assertThat(hash.getValue()).isEqualTo(
                RetentionPurgeServiceImpl.confirmationHash(COMPANY_ID, expectedDry));
        assertThat(counts.getValue()).doesNotContainKey("confirmed_snapshot");
        ArgumentCaptor<AuditEventDraft> draft = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(draft.capture());
        assertThat(draft.getValue().action()).isEqualTo(AuditAction.RETENTION_PURGE_REQUESTED);
        assertThat(draft.getValue().companyId()).isEqualTo(COMPANY_ID);
        verify(batchExecutor, never()).purgeAuditBatchWindow(anyInt(), any());
        verify(documentPurgePort, never()).purgeDeletedBatch(any(), any(), anyInt());
    }

    @Test
    @DisplayName("requestManualPurge: recorder failure creates nothing and propagates")
    void requestRecorderFailureCreatesNothing() {
        CompanyContext.set(COMPANY_ID, REQUESTER, List.of());
        when(documentPurgePort.countPurgable(any(), any())).thenReturn(0L);
        when(aclAuditPurgePort.countExpirable(any(), any())).thenReturn(0L);
        when(auditEventPurgeRepository.countEligibleAuditEvents(any(), any())).thenReturn(0L);
        doAnswer(inv -> { throw new IllegalStateException("audit down"); })
                .when(auditRecorder).record(any(AuditEventDraft.class));

        assertThatThrownBy(() -> service.requestManualPurge(new RetentionPurgeRequest(COMPANY_ID, false)))
                .isInstanceOf(IllegalStateException.class);
        verify(runPort, never()).createRun(any(), any(), any(Boolean.class), any(), anyString(), any());
    }

    @Test
    @DisplayName("requestManualPurge: foreign tenant by non-platform actor is the constant 404")
    void requestForeignTenant404() {
        CompanyContext.set(COMPANY_ID, REQUESTER, List.of());
        assertThatThrownBy(() -> service.requestManualPurge(new RetentionPurgeRequest(OTHER_COMPANY, false)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.NOT_FOUND));
        verifyNoInteractions(runPort, auditRecorder);
    }

    @Test
    @DisplayName("requestManualPurge: global requires PLATFORM_ADMIN (403 typed) and emits no trail")
    void requestGlobalGate() {
        CompanyContext.set(COMPANY_ID, REQUESTER, List.of());
        assertThatThrownBy(() -> service.requestManualPurge(new RetentionPurgeRequest(null, true)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(
                                RetentionPurgeRejectedException.Reason.GLOBAL_REQUIRES_PLATFORM_ADMIN));
        verifyNoInteractions(runPort, auditRecorder);
    }

    // ---------------------------------------------------------------
    // confirm refusals
    // ---------------------------------------------------------------

    private RetentionRunView pendingRun(UUID company, UUID requestedBy, String hash) {
        Map<String, Object> counts = RetentionPurgeServiceImpl.zeroCounts();
        counts.put("documents_deleted", 3L);
        counts.put("acl_audit_events_deleted", 4L);
        counts.put("audit_events_deleted", 5L);
        return new RetentionRunView(RUN_ID, RunKind.PURGE, RunStatus.RUNNING, true, company,
                hash, counts, requestedBy, null, NOW, null);
    }

    @Test
    @DisplayName("confirm: same admin rejects (SAME_ADMIN 403) with REJECTED trail")
    void confirmSameAdmin() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = pendingRun(COMPANY_ID, CONFIRMER, "a".repeat(64));
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, "a".repeat(64)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.SAME_ADMIN));
        verify(runPort).rejectRun(RUN_ID, "SAME_ADMIN");
        ArgumentCaptor<AuditEventDraft> draft = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(draft.capture());
        assertThat(draft.getValue().action()).isEqualTo(AuditAction.RETENTION_PURGE_REJECTED);
        assertThat(draft.getValue().outcome().name()).isEqualTo("REJECTED");
    }

    @Test
    @DisplayName("confirm: hash mismatch rejects (HASH_MISMATCH 422) with REJECTED trail")
    void confirmHashMismatch() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = pendingRun(COMPANY_ID, REQUESTER, "b".repeat(64));
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, "b".repeat(64)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.HASH_MISMATCH));
        verify(runPort).rejectRun(RUN_ID, "HASH_MISMATCH");
        verify(batchExecutor, never()).purgeAuditBatchWindow(anyInt(), any());
    }

    @Test
    @DisplayName("confirm: cross-tenant run is the constant 404 with zero reject")
    void confirmCrossTenant404() {
        CompanyContext.set(OTHER_COMPANY, CONFIRMER, List.of());
        RetentionRunView run = pendingRun(COMPANY_ID, REQUESTER, "c".repeat(64));
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, "c".repeat(64)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.NOT_FOUND));
        verify(runPort, never()).rejectRun(any(), anyString());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("confirm: terminal run is 409 ALREADY_TERMINAL")
    void confirmTerminal409() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = new RetentionRunView(RUN_ID, RunKind.PURGE, RunStatus.COMPLETED, false,
                COMPANY_ID, "d".repeat(64), RetentionPurgeServiceImpl.zeroCounts(), REQUESTER, CONFIRMER, NOW, NOW);
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, "d".repeat(64)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.ALREADY_TERMINAL));
        verify(runPort, never()).rejectRun(any(), anyString());
    }

    @Test
    @DisplayName("confirm: unknown run is the constant 404")
    void confirmUnknown404() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, "e".repeat(64)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.NOT_FOUND));
    }

    @Test
    @DisplayName("confirm: ERASURE run on the purge endpoint is 422 NOT_PURGE")
    void confirmErasure422() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = new RetentionRunView(RUN_ID, RunKind.ERASURE, RunStatus.RUNNING, false,
                COMPANY_ID, "f".repeat(64), RetentionPurgeServiceImpl.zeroCounts(), REQUESTER, null, NOW, null);
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, "f".repeat(64)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.NOT_PURGE));
    }

    @Test
    @DisplayName("confirm: foreign-tenant ERASURE run is the constant 404 (scope before kind, no oracle)")
    void confirmForeignErasure404BeforeKind() {
        CompanyContext.set(OTHER_COMPANY, CONFIRMER, List.of());
        RetentionRunView run = new RetentionRunView(RUN_ID, RunKind.ERASURE, RunStatus.RUNNING, false,
                COMPANY_ID, "f".repeat(64), RetentionPurgeServiceImpl.zeroCounts(), REQUESTER, null, NOW, null);
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, "f".repeat(64)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.NOT_FOUND));
        verify(runPort, never()).rejectRun(any(), anyString());
    }

    @Test
    @DisplayName("confirm: scheduler-owned run (requestedBy null) is 409 ALREADY_TERMINAL without burning the run")
    void confirmSchedulerOwned409NoBurn() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = new RetentionRunView(RUN_ID, RunKind.PURGE, RunStatus.RUNNING, false,
                COMPANY_ID, null, RetentionPurgeServiceImpl.zeroCounts(), null, null, NOW, null);
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, "g".repeat(64)))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.ALREADY_TERMINAL));
        verify(runPort, never()).rejectRun(any(), anyString());
        verify(documentPurgePort, never()).purgeDeletedBatch(any(), any(), anyInt());
    }

    @Test
    @DisplayName("confirm: race completed under the advisory lock -> 409, zero batch calls, zero completeRun (F3 TOCTOU)")
    void confirmRacingCompletion409UnderLock() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView running = pendingRun(COMPANY_ID, REQUESTER, dryHash());
        RetentionRunView completed = new RetentionRunView(RUN_ID, RunKind.PURGE, RunStatus.COMPLETED, false,
                COMPANY_ID, dryHash(), RetentionPurgeServiceImpl.zeroCounts(), REQUESTER, CONFIRMER, NOW, NOW);
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(running), Optional.of(completed));
        stubConfirmHappyMirrors();

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, dryHash()))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.ALREADY_TERMINAL));
        verify(documentPurgePort, never()).purgeDeletedBatch(any(), any(), anyInt());
        verify(aclAuditPurgePort, never()).purgeExpiredBatch(any(), any(), anyInt());
        verify(batchExecutor, never()).purgeAuditBatchWindow(anyInt(), any());
        verify(runPort, never()).completeRun(any(), any(), any());
        verify(runPort, never()).rejectRun(any(), anyString());
    }

    @Test
    @DisplayName("confirm failure_reason is the exception SIMPLE CLASS NAME only, never the message (F14)")
    void confirmFailureReasonIsSimpleClassName() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = pendingRun(COMPANY_ID, REQUESTER, dryHash());
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));
        stubConfirmHappyMirrors();
        when(documentPurgePort.purgeDeletedBatch(any(), any(), anyInt()))
                .thenThrow(new IllegalStateException("secret-db-detail-must-not-leak"));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, dryHash()))
                .isInstanceOf(RetentionPurgeExecutionException.class);
        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(runPort).failRun(eq(RUN_ID), eq(CONFIRMER), eq("DOCUMENTS"), reason.capture(), any());
        assertThat(reason.getValue()).isEqualTo("IllegalStateException");
    }

    @Test
    @DisplayName("acl loop continues while operations drain even when events hit zero first (F13)")
    void aclLoopContinuesOnOperations() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = pendingRun(COMPANY_ID, REQUESTER, dryHash());
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));
        stubConfirmHappyMirrors();
        when(documentPurgePort.purgeDeletedBatch(any(), any(), anyInt())).thenReturn(DocumentPurgeResult.ZERO);
        when(documentPurgePort.countDanglingBlobs(COMPANY_ID)).thenReturn(0L);
        when(aclAuditPurgePort.purgeExpiredBatch(eq(NOW), eq(COMPANY_ID), eq(500)))
                .thenReturn(new AclAuditPurgeResult(0, 2), new AclAuditPurgeResult(0, 0));
        when(batchExecutor.purgeAuditBatchWindow(eq(500), eq(COMPANY_ID))).thenReturn(0L);
        RetentionRunView closed = new RetentionRunView(RUN_ID, RunKind.PURGE, RunStatus.COMPLETED, false,
                COMPANY_ID, dryHash(), Map.of(), REQUESTER, CONFIRMER, NOW, NOW);
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run), Optional.of(run), Optional.of(closed));

        service.confirmManualPurge(RUN_ID, dryHash());

        verify(aclAuditPurgePort, org.mockito.Mockito.times(2)).purgeExpiredBatch(eq(NOW), eq(COMPANY_ID), eq(500));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> counts = ArgumentCaptor.forClass(Map.class);
        verify(runPort).completeRun(eq(RUN_ID), eq(CONFIRMER), counts.capture());
        assertThat(counts.getValue()).containsEntry("acl_audit_operations_deleted", 2L);
    }

    @Test
    @DisplayName("confirm: lock busy is 409 RUN_IN_PROGRESS and the run stays RUNNING-dry (no reject/fail)")
    void confirmLockBusy409() throws Exception {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        Map<String, Object> dry = RetentionPurgeServiceImpl.zeroCounts();
        dry.put("documents_deleted", 3L);
        dry.put("acl_audit_events_deleted", 4L);
        dry.put("audit_events_deleted", 5L);
        String hash = RetentionPurgeServiceImpl.confirmationHash(COMPANY_ID, dry);
        RetentionRunView run = pendingRun(COMPANY_ID, REQUESTER, hash);
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));
        when(documentPurgePort.countPurgable(eq(NOW), eq(COMPANY_ID))).thenReturn(3L);
        when(aclAuditPurgePort.countExpirable(eq(NOW), eq(COMPANY_ID))).thenReturn(4L);
        when(auditEventPurgeRepository.countEligibleAuditEvents(eq(NOW), eq(COMPANY_ID))).thenReturn(5L);
        when(lockResult.getBoolean(1)).thenReturn(false);

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, hash))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(RetentionPurgeRejectedException.Reason.RUN_IN_PROGRESS));
        verify(runPort, never()).rejectRun(any(), anyString());
        verify(runPort, never()).failRun(any(), any(), anyString(), anyString(), any());
        verify(runPort, never()).completeRun(any(), any(), any());
        verify(connection).close();
    }

    // ---------------------------------------------------------------
    // confirm happy path + failure mapping
    // ---------------------------------------------------------------

    private void stubConfirmHappyMirrors() {
        when(documentPurgePort.countPurgable(eq(NOW), eq(COMPANY_ID))).thenReturn(3L);
        when(aclAuditPurgePort.countExpirable(eq(NOW), eq(COMPANY_ID))).thenReturn(4L);
        when(auditEventPurgeRepository.countEligibleAuditEvents(eq(NOW), eq(COMPANY_ID))).thenReturn(5L);
    }

    private String dryHash() {
        Map<String, Object> dry = RetentionPurgeServiceImpl.zeroCounts();
        dry.put("documents_deleted", 3L);
        dry.put("acl_audit_events_deleted", 4L);
        dry.put("audit_events_deleted", 5L);
        return RetentionPurgeServiceImpl.confirmationHash(COMPANY_ID, dry);
    }

    @Test
    @DisplayName("confirm happy path: order documents->acl->audit, real counts overwrite dry, snapshot preserved, CONFIRMED trail")
    void confirmHappyPath() throws Exception {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = pendingRun(COMPANY_ID, REQUESTER, dryHash());
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));
        stubConfirmHappyMirrors();
        when(documentPurgePort.purgeDeletedBatch(eq(NOW), eq(COMPANY_ID), eq(500)))
                .thenReturn(new DocumentPurgeResult(2, 3, 1, 4, 2), DocumentPurgeResult.ZERO);
        when(documentPurgePort.countDanglingBlobs(COMPANY_ID)).thenReturn(0L);
        when(aclAuditPurgePort.purgeExpiredBatch(eq(NOW), eq(COMPANY_ID), eq(500)))
                .thenReturn(new AclAuditPurgeResult(2, 1), new AclAuditPurgeResult(0, 0));
        when(batchExecutor.purgeAuditBatchWindow(eq(500), eq(COMPANY_ID))).thenReturn(2L, 0L);
        RetentionRunView closed = new RetentionRunView(RUN_ID, RunKind.PURGE, RunStatus.COMPLETED, false,
                COMPANY_ID, dryHash(), Map.of(), REQUESTER, CONFIRMER, NOW, NOW);
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run), Optional.of(run), Optional.of(closed));

        var view = service.confirmManualPurge(RUN_ID, dryHash());

        assertThat(view.status()).isEqualTo(RunStatus.COMPLETED);
        InOrder order = inOrder(documentPurgePort, aclAuditPurgePort, batchExecutor);
        order.verify(documentPurgePort, atLeastOnce()).purgeDeletedBatch(eq(NOW), eq(COMPANY_ID), eq(500));
        order.verify(aclAuditPurgePort, atLeastOnce()).purgeExpiredBatch(eq(NOW), eq(COMPANY_ID), eq(500));
        order.verify(batchExecutor, atLeastOnce()).purgeAuditBatchWindow(eq(500), eq(COMPANY_ID));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> counts = ArgumentCaptor.forClass(Map.class);
        verify(runPort).completeRun(eq(RUN_ID), eq(CONFIRMER), counts.capture());
        Map<String, Object> finalCounts = counts.getValue();
        assertThat(finalCounts)
                .containsEntry("documents_deleted", 2L)
                .containsEntry("document_versions_deleted", 3L)
                .containsEntry("document" + "_locks_deleted", 1L)
                .containsEntry("contents_deleted", 4L)
                .containsEntry("binaries_deleted", 2L)
                .containsEntry("acl_audit_events_deleted", 2L)
                .containsEntry("acl_audit_operations_deleted", 1L)
                .containsEntry("audit_events_deleted", 2L)
                .containsEntry("dangling_pending", 0L)
                .containsEntry("client_ip_erased", 0L)
                .containsEntry("run_kind", "PURGE");
        Object snapshot = finalCounts.get("confirmed_snapshot");
        assertThat(snapshot).isInstanceOf(Map.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> snapshotMap = (Map<String, Object>) snapshot;
        assertThat(snapshotMap).containsEntry("documents_deleted", 3L);
        ArgumentCaptor<AuditEventDraft> draft = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(draft.capture());
        assertThat(draft.getValue().action()).isEqualTo(AuditAction.RETENTION_PURGE_CONFIRMED);
        assertThat(draft.getValue().outcome().name()).isEqualTo("SUCCESS");
        verify(connection).prepareStatement(RetentionPurgeServiceImpl.UNLOCK_SQL);
        verify(connection).close();
    }

    @Test
    @DisplayName("confirm: mid-window failure closes FAILED with the mapped step + progress, typed execution exception")
    void confirmBatchFailureMapsStep() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = pendingRun(COMPANY_ID, REQUESTER, dryHash());
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));
        stubConfirmHappyMirrors();
        when(documentPurgePort.purgeDeletedBatch(any(), any(), anyInt()))
                .thenReturn(new DocumentPurgeResult(1, 0, 0, 0, 0))
                .thenThrow(new IllegalStateException("documents boom"));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, dryHash()))
                .isInstanceOf(RetentionPurgeExecutionException.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> counts = ArgumentCaptor.forClass(Map.class);
        verify(runPort).failRun(eq(RUN_ID), eq(CONFIRMER), eq("DOCUMENTS"), anyString(), counts.capture());
        assertThat(counts.getValue()).containsEntry("documents_deleted", 1L);
        verify(runPort, never()).completeRun(any(), any(), any());
    }

    @Test
    @DisplayName("confirm: audit-window failure maps to AUDIT_EVENT step")
    void confirmAuditFailureMapsStep() {
        CompanyContext.set(COMPANY_ID, CONFIRMER, List.of());
        RetentionRunView run = pendingRun(COMPANY_ID, REQUESTER, dryHash());
        when(runPort.findRun(RUN_ID)).thenReturn(Optional.of(run));
        stubConfirmHappyMirrors();
        when(documentPurgePort.purgeDeletedBatch(any(), any(), anyInt())).thenReturn(DocumentPurgeResult.ZERO);
        when(documentPurgePort.countDanglingBlobs(COMPANY_ID)).thenReturn(0L);
        when(aclAuditPurgePort.purgeExpiredBatch(any(), any(), anyInt()))
                .thenReturn(new AclAuditPurgeResult(0, 0));
        when(batchExecutor.purgeAuditBatchWindow(anyInt(), any()))
                .thenThrow(new IllegalStateException("window boom"));

        assertThatThrownBy(() -> service.confirmManualPurge(RUN_ID, dryHash()))
                .isInstanceOf(RetentionPurgeExecutionException.class);
        verify(runPort).failRun(eq(RUN_ID), eq(CONFIRMER), eq("AUDIT_EVENT"), anyString(), any());
    }

    // ---------------------------------------------------------------
    // scheduler path
    // ---------------------------------------------------------------


    /** Runs the callback inline (no Spring tx) so recorder choreography is observable in unit tests. */
    private static TransactionTemplate inlineTransactions() {
        PlatformTransactionManager manager = new PlatformTransactionManager() {
            @Override public TransactionStatus getTransaction(TransactionDefinition definition) {
                return mock(TransactionStatus.class);
            }
            @Override public void commit(TransactionStatus status) { }
            @Override public void rollback(TransactionStatus status) { }
        };
        TransactionTemplate template = new TransactionTemplate(manager);
        template.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private RetentionPurgeServiceImpl scheduledService(boolean enabled, boolean dry) {
        TransactionTemplate inline = inlineTransactions();
        return new RetentionPurgeServiceImpl(runPort, documentPurgePort, aclAuditPurgePort,
                auditEventPurgeRepository, batchExecutor, auditRecorder, dataSource, inline,
                Clock.fixed(NOW.toInstant(), ZoneOffset.UTC), enabled, dry, 500);
    }

    @Test
    @DisplayName("scheduled disabled is a pure no-op (zero interactions, never throws)")
    void scheduledDisabledNoOp() {
        scheduledService(false, false).runScheduledOnce();
        verifyNoInteractions(runPort, documentPurgePort, aclAuditPurgePort,
                auditEventPurgeRepository, batchExecutor, auditRecorder, dataSource);
    }

    @Test
    @DisplayName("scheduled dry-run counts via mirrors only: zero purge calls, completeRun closes, zero recorder literals")
    void scheduledDryCountsOnly() {
        when(documentPurgePort.countPurgable(eq(NOW), eq(null))).thenReturn(2L);
        when(aclAuditPurgePort.countExpirable(eq(NOW), eq(null))).thenReturn(3L);
        when(auditEventPurgeRepository.countEligibleAuditEvents(eq(NOW), eq(null))).thenReturn(4L);
        when(documentPurgePort.countDanglingBlobs(null)).thenReturn(0L);
        when(runPort.createRun(eq(RunKind.PURGE), eq(null), eq(true), eq(null), eq(null), any()))
                .thenReturn(RUN_ID);

        scheduledService(true, true).runScheduledOnce();

        verify(documentPurgePort, never()).purgeDeletedBatch(any(), any(), anyInt());
        verify(aclAuditPurgePort, never()).purgeExpiredBatch(any(), any(), anyInt());
        verify(batchExecutor, never()).purgeAuditBatchWindow(anyInt(), any());
        verifyNoInteractions(auditRecorder);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> counts = ArgumentCaptor.forClass(Map.class);
        verify(runPort).completeRun(eq(RUN_ID), eq(null), counts.capture());
        assertThat(counts.getValue())
                .containsEntry("documents_deleted", 2L)
                .containsEntry("acl_audit_events_deleted", 3L)
                .containsEntry("audit_events_deleted", 4L)
                .containsEntry("dangling_pending", 0L);
    }

    @Test
    @DisplayName("scheduled real run: run row first (committed), frozen order, totals accumulated, lock released in finally")
    void scheduledRealLoopOrder() throws Exception {
        when(runPort.createRun(eq(RunKind.PURGE), eq(null), eq(false), eq(null), eq(null), any()))
                .thenReturn(RUN_ID);
        when(documentPurgePort.purgeDeletedBatch(eq(NOW), eq(null), eq(500)))
                .thenReturn(new DocumentPurgeResult(1, 1, 0, 1, 1), DocumentPurgeResult.ZERO);
        when(documentPurgePort.countDanglingBlobs(null)).thenReturn(0L);
        when(aclAuditPurgePort.purgeExpiredBatch(eq(NOW), eq(null), eq(500)))
                .thenReturn(new AclAuditPurgeResult(1, 1), new AclAuditPurgeResult(0, 0));
        when(batchExecutor.purgeAuditBatchWindow(eq(500), eq(null))).thenReturn(1L, 0L);

        scheduledService(true, false).runScheduledOnce();

        InOrder order = inOrder(runPort, documentPurgePort, aclAuditPurgePort, batchExecutor);
        order.verify(runPort).createRun(eq(RunKind.PURGE), eq(null), eq(false), eq(null), eq(null), any());
        order.verify(documentPurgePort, atLeastOnce()).purgeDeletedBatch(eq(NOW), eq(null), eq(500));
        order.verify(aclAuditPurgePort, atLeastOnce()).purgeExpiredBatch(eq(NOW), eq(null), eq(500));
        order.verify(batchExecutor, atLeastOnce()).purgeAuditBatchWindow(eq(500), eq(null));
        order.verify(runPort).completeRun(eq(RUN_ID), eq(null), any());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> counts = ArgumentCaptor.forClass(Map.class);
        verify(runPort).completeRun(eq(RUN_ID), eq(null), counts.capture());
        assertThat(counts.getValue())
                .containsEntry("documents_deleted", 1L)
                .containsEntry("acl_audit_events_deleted", 1L)
                .containsEntry("audit_events_deleted", 1L)
                .containsEntry("batches_completed", 6L);
        verifyNoInteractions(auditRecorder);
        verify(connection).close();
    }

    @Test
    @DisplayName("scheduled lock busy is a no-op without a run row")
    void scheduledLockBusyNoRun() throws Exception {
        when(lockResult.getBoolean(1)).thenReturn(false);
        scheduledService(true, false).runScheduledOnce();
        verify(runPort, never()).createRun(any(), any(), any(Boolean.class), any(), anyString(), any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("scheduled failure closes FAILED and is swallowed (never throws to the scheduler)")
    void scheduledFailureSwallowed() {
        when(runPort.createRun(eq(RunKind.PURGE), eq(null), eq(false), eq(null), eq(null), any()))
                .thenReturn(RUN_ID);
        when(documentPurgePort.purgeDeletedBatch(any(), any(), anyInt()))
                .thenThrow(new IllegalStateException("boom"));

        scheduledService(true, false).runScheduledOnce(); // must not throw

        verify(runPort).failRun(eq(RUN_ID), eq(null), eq("DOCUMENTS"), anyString(), any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("no @Transactional on the orchestrator (SPEC section 5.2: no ambient tx swallows REQUIRES_NEW)")
    void orchestratorHasNoAmbientTx() throws Exception {
        assertThat(RetentionPurgeServiceImpl.class.isAnnotationPresent(
                org.springframework.transaction.annotation.Transactional.class)).isFalse();
        for (var method : RetentionPurgeServiceImpl.class.getDeclaredMethods()) {
            assertThat(method.isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class))
                    .as(method.getName()).isFalse();
        }
    }

}
