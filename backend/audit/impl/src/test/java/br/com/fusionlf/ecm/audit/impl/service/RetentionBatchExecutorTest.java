package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.impl.repository.AuditEventPurgeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit gate for {@link RetentionBatchExecutor} (RT-012, TDD-first): every batch
 * window opens with {@code DISABLE TRIGGER}, calls the guarded function through
 * the gateway and closes with {@code ENABLE TRIGGER} — in that order — inside
 * its own {@code REQUIRES_NEW} tx (SPEC §5.2/§5.5). The caller (purge run or
 * future erasure) holds the session advisory lock on a dedicated connection;
 * the executor never locks by itself. A gateway failure propagates untouched:
 * the tx rollback restores rows AND the trigger (transactional DDL).
 */
@ExtendWith(MockitoExtension.class)
class RetentionBatchExecutorTest {

    private static final UUID COMPANY_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID ACTOR_USER_ID = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    private static final UUID MEMBERSHIP_ID = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");

    private static final String DISABLE_SQL =
            "ALTER TABLE audit_event DISABLE TRIGGER trg_audit_event_append_only";
    private static final String ENABLE_SQL =
            "ALTER TABLE audit_event ENABLE TRIGGER trg_audit_event_append_only";

    @Mock
    private AuditEventPurgeRepository gateway;

    @Mock
    private JdbcTemplate jdbcTemplate;

    private RetentionBatchExecutor executor;

    @BeforeEach
    void setUp() {
        executor = new RetentionBatchExecutor(gateway, jdbcTemplate);
    }

    @Test
    @DisplayName("purgeAuditBatchWindow: DISABLE -> gateway(tenant) -> ENABLE, in order, returns the deleted count")
    void purgeWindowOrderAndCount() {
        when(gateway.purgeAuditEventBatch(500, COMPANY_ID)).thenReturn(7L);

        long deleted = executor.purgeAuditBatchWindow(500, COMPANY_ID);

        assertThat(deleted).isEqualTo(7L);
        InOrder order = inOrder(jdbcTemplate, gateway);
        order.verify(jdbcTemplate).execute(DISABLE_SQL);
        order.verify(gateway).purgeAuditEventBatch(500, COMPANY_ID);
        order.verify(jdbcTemplate).execute(ENABLE_SQL);
    }

    @Test
    @DisplayName("purgeAuditBatchWindow with null company runs the global form (manual-opaque null per SPEC §5.5)")
    void purgeWindowGlobalPassesNullCompany() {
        when(gateway.purgeAuditEventBatch(500, null)).thenReturn(3L);

        long deleted = executor.purgeAuditBatchWindow(500, null);

        assertThat(deleted).isEqualTo(3L);
        verify(gateway).purgeAuditEventBatch(500, null);
    }

    @Test
    @DisplayName("purge window: gateway failure propagates untouched and ENABLE is NOT attempted (rollback restores the trigger)")
    void purgeWindowFailurePropagates() {
        RuntimeException failure = new IllegalStateException("function raised 42501");
        when(gateway.purgeAuditEventBatch(anyInt(), any())).thenThrow(failure);

        assertThatThrownBy(() -> executor.purgeAuditBatchWindow(500, COMPANY_ID))
                .isSameAs(failure);
        verify(jdbcTemplate).execute(DISABLE_SQL);
        verify(jdbcTemplate, never()).execute(ENABLE_SQL);
    }

    @Test
    @DisplayName("eraseAuditIpWindow: DISABLE -> gateway(actor, memberships) -> ENABLE per batch, returns the total erased")
    void eraseWindowBatchesUntilExhaustedAndSumsTotal() {
        UUID[] memberships = {MEMBERSHIP_ID};
        when(gateway.eraseAuditClientIpBatch(eq(ACTOR_USER_ID), eq(memberships), anyInt()))
                .thenReturn(500L, 120L);

        long erased = executor.eraseAuditIpWindow(ACTOR_USER_ID, memberships);

        assertThat(erased).isEqualTo(620L);
        InOrder order = inOrder(jdbcTemplate, gateway);
        order.verify(jdbcTemplate).execute(DISABLE_SQL);
        order.verify(gateway).eraseAuditClientIpBatch(ACTOR_USER_ID, memberships, 500);
        order.verify(jdbcTemplate).execute(ENABLE_SQL);
        order.verify(jdbcTemplate).execute(DISABLE_SQL);
        order.verify(gateway).eraseAuditClientIpBatch(ACTOR_USER_ID, memberships, 500);
        order.verify(jdbcTemplate).execute(ENABLE_SQL);
    }

    @Test
    @DisplayName("eraseAuditIpWindow passes an empty UUID[] memberships array through verbatim (actor-only predicate)")
    void eraseWindowPassesEmptyMembershipArray() {
        UUID[] empty = new UUID[0];
        when(gateway.eraseAuditClientIpBatch(eq(ACTOR_USER_ID), eq(empty), anyInt()))
                .thenReturn(2L, 0L);

        long erased = executor.eraseAuditIpWindow(ACTOR_USER_ID, empty);

        assertThat(erased).isEqualTo(2L);
        verify(gateway).eraseAuditClientIpBatch(ACTOR_USER_ID, empty, 500);
    }

    @Test
    @DisplayName("erase window: a mid-loop gateway failure propagates untouched (earlier batches already committed by the caller's loop design)")
    void eraseWindowFailurePropagates() {
        RuntimeException failure = new IllegalStateException("window closed");
        when(gateway.eraseAuditClientIpBatch(eq(ACTOR_USER_ID), any(UUID[].class), anyInt()))
                .thenReturn(500L)
                .thenThrow(failure);

        assertThatThrownBy(() -> executor.eraseAuditIpWindow(
                        ACTOR_USER_ID, new UUID[]{MEMBERSHIP_ID}))
                .isSameAs(failure);
    }

    @Test
    @DisplayName("ctor rejects batchSize<=0 at bean creation (F6: erase loop would never terminate)")
    void ctorRejectsNonPositiveBatchSize() {
        assertThatThrownBy(() -> new RetentionBatchExecutor(gateway, jdbcTemplate, 0))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RetentionBatchExecutor(gateway, jdbcTemplate, -1))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("both window methods are @Transactional(REQUIRES_NEW) on the executor bean (no self-invocation — separate @Component)")
    void windowMethodsAreRequiresNew() throws Exception {
        assertRequiresNew("purgeAuditBatchWindow", int.class, UUID.class);
        assertRequiresNew("eraseAuditIpWindow", UUID.class, UUID[].class);
    }

    private void assertRequiresNew(String methodName, Class<?>... parameterTypes) throws Exception {
        Method method = RetentionBatchExecutor.class.getMethod(methodName, parameterTypes);
        Transactional transactional = method.getAnnotation(Transactional.class);
        assertThat(transactional).as(methodName).isNotNull();
        assertThat(transactional.propagation()).as(methodName)
                .isEqualTo(Propagation.REQUIRES_NEW);
    }
}
