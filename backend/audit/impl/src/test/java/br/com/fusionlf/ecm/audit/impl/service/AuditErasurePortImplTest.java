package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.api.exception.AuditErasureException;
import br.com.fusionlf.ecm.audit.api.service.ErasureCounts;
import br.com.fusionlf.ecm.audit.api.service.ErasureLockHandle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit coverage of the LGPD erasure bridge (SPEC-002 §6.3/§9, TASKS LG-004):
 * the count is a read-only global aggregate (DISTINCT ip_rows, double predicate,
 * empty-membership false-safe); the erase takes the session advisory lock on a
 * dedicated connection and delegates exclusively to the ADR-001 window. This
 * test never issues a write against audit_event.
 */
class AuditErasurePortImplTest {

    private static final UUID SUBJECT = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID MEMBER_1 = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID MEMBER_2 = UUID.fromString("33333333-3333-4333-8333-333333333333");

    private NamedParameterJdbcTemplate namedJdbc;
    private RetentionBatchExecutor executor;
    private DataSource dataSource;
    private Connection lockConnection;
    private PreparedStatement lockStatement;
    private PreparedStatement unlockStatement;
    private ResultSet lockResult;
    private AuditErasurePortImpl port;

    private final ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
    private final ArgumentCaptor<SqlParameterSource> paramsCaptor = ArgumentCaptor.forClass(SqlParameterSource.class);

    @BeforeEach
    void setUp() throws SQLException {
        namedJdbc = mock(NamedParameterJdbcTemplate.class);
        executor = mock(RetentionBatchExecutor.class);
        dataSource = mock(DataSource.class);
        lockConnection = mock(Connection.class);
        lockStatement = mock(PreparedStatement.class);
        unlockStatement = mock(PreparedStatement.class);
        lockResult = mock(ResultSet.class);
        when(dataSource.getConnection()).thenReturn(lockConnection);
        when(lockConnection.prepareStatement(AuditErasurePortImpl.LOCK_SQL)).thenReturn(lockStatement);
        when(lockConnection.prepareStatement(AuditErasurePortImpl.UNLOCK_SQL)).thenReturn(unlockStatement);
        when(lockStatement.executeQuery()).thenReturn(lockResult);
        when(unlockStatement.executeQuery()).thenReturn(mock(ResultSet.class));
        when(lockResult.next()).thenReturn(true);
        when(lockResult.getBoolean(1)).thenReturn(true);
        port = new AuditErasurePortImpl(namedJdbc, executor, dataSource);
    }

    @Test
    @DisplayName("countForTitular: double predicate + DISTINCT ip_rows; informational counts may overlap")
    void countUsesDoublePredicateAndDistinctIpRows() {
        when(namedJdbc.queryForObject(any(String.class), any(SqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(new ErasureCounts(12L, 3L, 10L));

        ErasureCounts counts = port.countForTitular(SUBJECT, List.of(MEMBER_1, MEMBER_2));

        assertThat(counts).isEqualTo(new ErasureCounts(12L, 3L, 10L));
        verify(namedJdbc).queryForObject(sqlCaptor.capture(), paramsCaptor.capture(), any(RowMapper.class));
        String sql = sqlCaptor.getValue();
        assertThat(sql).startsWith("SELECT").contains("FROM audit_event");
        assertThat(sql).contains("actor_user_id = :actorUserId");
        assertThat(sql).contains("actor_company_user_id IN (:memberships)");
        assertThat(sql).contains("COUNT(DISTINCT event_id)");
        assertThat(sql).contains("client_ip IS NOT NULL");
        assertThat(sql).doesNotContain("DELETE", "UPDATE", "INSERT");
        MapSqlParameterSource params = (MapSqlParameterSource) paramsCaptor.getValue();
        assertThat(params.getValue("actorUserId")).isEqualTo(SUBJECT);
        assertThat(params.getValue("memberships")).isEqualTo(List.of(MEMBER_1, MEMBER_2));
        verifyNoInteractions(executor, dataSource);
    }

    @Test
    @DisplayName("countForTitular with empty memberships: actor-only predicate, no membership match")
    void countWithEmptyMembershipsIsActorOnly() {
        when(namedJdbc.queryForObject(any(String.class), any(SqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(new ErasureCounts(4L, 0L, 2L));

        ErasureCounts counts = port.countForTitular(SUBJECT, List.of());

        assertThat(counts.clientIpRows()).isEqualTo(2L);
        verify(namedJdbc).queryForObject(sqlCaptor.capture(), paramsCaptor.capture(), any(RowMapper.class));
        String sql = sqlCaptor.getValue();
        assertThat(sql).contains("actor_user_id = :actorUserId").doesNotContain("IN (:memberships)");
        MapSqlParameterSource params = (MapSqlParameterSource) paramsCaptor.getValue();
        assertThat(params.getValue("actorUserId")).isEqualTo(SUBJECT);
        assertThat(params.hasValue("memberships")).isFalse();
        verifyNoInteractions(executor, dataSource);
    }

    @Test
    @DisplayName("eraseClientIp: dedicated lock acquired, delegates to window with UUID[], unlock+close in finally")
    void eraseDelegatesToWindowWithUuidArray() throws Exception {
        when(executor.eraseAuditIpWindow(eq(SUBJECT), any(UUID[].class))).thenReturn(7L);

        long erased = port.eraseClientIp(SUBJECT, List.of(MEMBER_1, MEMBER_2));

        assertThat(erased).isEqualTo(7L);
        ArgumentCaptor<UUID[]> arrayCaptor = ArgumentCaptor.forClass(UUID[].class);
        verify(executor).eraseAuditIpWindow(eq(SUBJECT), arrayCaptor.capture());
        assertThat(arrayCaptor.getValue()).containsExactly(MEMBER_1, MEMBER_2);
        verify(lockStatement).executeQuery();
        verify(unlockStatement).executeQuery();
        verify(lockConnection).close();
        verify(namedJdbc, never()).queryForObject(
                any(String.class), any(SqlParameterSource.class), any(RowMapper.class));
    }

    @Test
    @DisplayName("eraseClientIp with empty memberships: empty UUID[] (false-safe actor-only branch)")
    void eraseWithEmptyMembershipsPassesEmptyArray() throws Exception {
        when(executor.eraseAuditIpWindow(eq(SUBJECT), any(UUID[].class))).thenReturn(0L);

        assertThat(port.eraseClientIp(SUBJECT, List.of())).isZero();

        ArgumentCaptor<UUID[]> arrayCaptor = ArgumentCaptor.forClass(UUID[].class);
        verify(executor).eraseAuditIpWindow(eq(SUBJECT), arrayCaptor.capture());
        assertThat(arrayCaptor.getValue()).isEmpty();
        verify(unlockStatement).executeQuery();
        verify(lockConnection).close();
    }

    @Test
    @DisplayName("eraseClientIp wraps a window failure with erasedSoFar=0 and still releases the lock")
    void eraseWrapsWindowFailure() throws Exception {
        IllegalStateException raw = new IllegalStateException("window refused");
        when(executor.eraseAuditIpWindow(eq(SUBJECT), any(UUID[].class))).thenThrow(raw);

        assertThatThrownBy(() -> port.eraseClientIp(SUBJECT, List.of(MEMBER_1)))
                .isInstanceOf(AuditErasureException.class)
                .hasCause(raw)
                .satisfies(failure -> assertThat(((AuditErasureException) failure).getErasedSoFar()).isZero());
        verify(unlockStatement).executeQuery();
        verify(lockConnection).close();
    }

    @Test
    @DisplayName("eraseClientIp fails closed with 503 when the advisory lock is held elsewhere")
    void eraseFailsClosedWhenLockUnavailable() throws Exception {
        when(lockResult.next()).thenReturn(false);

        assertThatThrownBy(() -> port.eraseClientIp(SUBJECT, List.of(MEMBER_1)))
                .isInstanceOf(AuditErasureException.class)
                .satisfies(failure -> {
                    assertThat(((AuditErasureException) failure).getErasedSoFar()).isZero();
                    assertThat(((AuditErasureException) failure).getHttpStatus())
                            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                });
        verifyNoInteractions(executor);
        verify(lockConnection).close();
        verify(lockConnection, never()).prepareStatement(AuditErasurePortImpl.UNLOCK_SQL);
    }

    @Test
    @DisplayName("eraseClientIp fails closed with 503 when the dedicated connection cannot be obtained")
    void eraseFailsClosedWhenDataSourceFails() throws Exception {
        SQLException raw = new SQLException("pool exhausted");
        when(dataSource.getConnection()).thenThrow(raw);

        assertThatThrownBy(() -> port.eraseClientIp(SUBJECT, List.of(MEMBER_1)))
                .isInstanceOf(AuditErasureException.class)
                .hasCause(raw)
                .satisfies(failure -> assertThat(((AuditErasureException) failure).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verifyNoInteractions(executor);
    }

    @Test
    @DisplayName("ports reject null titular/memberships before any JDBC, lock or window call")
    void rejectsNullInputs() {
        assertThatThrownBy(() -> port.countForTitular(null, List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> port.countForTitular(SUBJECT, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> port.eraseClientIp(null, List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> port.eraseClientIp(SUBJECT, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> port.eraseClientIpLocked(null, List.of(), new ErasureLockHandle(() -> { })))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> port.eraseClientIpLocked(SUBJECT, List.of(), null))
                .isInstanceOf(NullPointerException.class);
        verifyNoInteractions(namedJdbc, executor);
    }

    // ------------------------------------------------------------------
    // F1: explicit lock ownership (tryAcquireLock / eraseClientIpLocked)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("tryAcquireLock: fresh handle holds the dedicated connection; close unlocks and closes it")
    void tryAcquireLockReturnsHandleOwningConnection() throws Exception {
        ErasureLockHandle handle = port.tryAcquireLock();

        assertThat(handle).isNotNull();
        verify(lockStatement).executeQuery();
        verify(dataSource).getConnection();
        verify(unlockStatement, never()).executeQuery();
        verify(lockConnection, never()).close();

        handle.close();

        verify(unlockStatement).executeQuery();
        verify(lockConnection).close();
    }

    @Test
    @DisplayName("tryAcquireLock: null when held elsewhere (no window, no unlock)")
    void tryAcquireLockReturnsNullWhenContended() throws Exception {
        when(lockResult.next()).thenReturn(false);

        assertThat(port.tryAcquireLock()).isNull();

        verify(lockConnection).close();
        verify(lockConnection, never()).prepareStatement(AuditErasurePortImpl.UNLOCK_SQL);
        verifyNoInteractions(executor);
    }

    @Test
    @DisplayName("tryAcquireLock: dedicated connection failure fails closed with 503")
    void tryAcquireLockFailsClosedOnDataSourceFailure() throws Exception {
        SQLException raw = new SQLException("pool exhausted");
        when(dataSource.getConnection()).thenThrow(raw);

        assertThatThrownBy(() -> port.tryAcquireLock())
                .isInstanceOf(AuditErasureException.class)
                .hasCause(raw)
                .satisfies(failure -> assertThat(((AuditErasureException) failure).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verifyNoInteractions(executor);
    }

    @Test
    @DisplayName("eraseClientIpLocked: skips acquisition; the caller's handle is released only on handle.close()")
    void eraseClientIpLockedSkipsAcquisition() throws Exception {
        when(executor.eraseAuditIpWindow(eq(SUBJECT), any(UUID[].class))).thenReturn(5L);
        ErasureLockHandle handle = port.tryAcquireLock();

        assertThat(port.eraseClientIpLocked(SUBJECT, List.of(MEMBER_1), handle)).isEqualTo(5L);

        verify(dataSource, org.mockito.Mockito.times(1)).getConnection();
        verify(unlockStatement, never()).executeQuery();
        verify(lockConnection, never()).close();
        ArgumentCaptor<UUID[]> arrayCaptor = ArgumentCaptor.forClass(UUID[].class);
        verify(executor).eraseAuditIpWindow(eq(SUBJECT), arrayCaptor.capture());
        assertThat(arrayCaptor.getValue()).containsExactly(MEMBER_1);

        handle.close();
        verify(unlockStatement).executeQuery();
        verify(lockConnection).close();
    }

    @Test
    @DisplayName("eraseClientIpLocked: window failure is wrapped with erasedSoFar=0, lock release stays with caller")
    void eraseClientIpLockedWrapsWindowFailure() throws Exception {
        IllegalStateException raw = new IllegalStateException("window refused");
        when(executor.eraseAuditIpWindow(eq(SUBJECT), any(UUID[].class))).thenThrow(raw);
        ErasureLockHandle handle = port.tryAcquireLock();

        assertThatThrownBy(() -> port.eraseClientIpLocked(SUBJECT, List.of(MEMBER_1), handle))
                .isInstanceOf(AuditErasureException.class)
                .hasCause(raw)
                .satisfies(failure -> assertThat(((AuditErasureException) failure).getErasedSoFar()).isZero());
        verify(unlockStatement, never()).executeQuery();
        handle.close();
        verify(unlockStatement).executeQuery();
    }
}
