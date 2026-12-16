package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.impl.repository.AuditEventPurgeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Array;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit gate for {@link AuditEventPurgeRepository} (RT-012): the purpose-built
 * JdbcTemplate gateway over the frozen SQL functions of migration
 * {@code V20261218001}. The literal SQL is frozen here so a rename in the
 * migration breaks this test instead of silently purging nothing.
 */
@ExtendWith(MockitoExtension.class)
class AuditEventPurgeRepositoryTest {

    private static final UUID COMPANY_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID ACTOR_USER_ID = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    private static final UUID MEMBERSHIP_ID = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private Connection connection;

    @Mock
    private Array sqlArray;

    private AuditEventPurgeRepository gateway;

    @BeforeEach
    void setUp() {
        gateway = new AuditEventPurgeRepository(jdbcTemplate);
    }

    @Test
    @DisplayName("purgeAuditEventBatch calls SELECT purge_audit_event_batch(?, ?) with limit and company")
    void purgeBatchQuery() {
        when(jdbcTemplate.queryForObject(
                eq("SELECT purge_audit_event_batch(?, ?)"), eq(Long.class),
                eq(500), eq(COMPANY_ID)))
                .thenReturn(7L);

        long deleted = gateway.purgeAuditEventBatch(500, COMPANY_ID);

        assertThat(deleted).isEqualTo(7L);
    }

    @Test
    @DisplayName("purgeAuditEventBatch with null company passes SQL NULL in the uuid slot (global run)")
    void purgeBatchGlobalQuery() {
        when(jdbcTemplate.queryForObject(
                eq("SELECT purge_audit_event_batch(?, ?)"), eq(Long.class),
                eq(500), eq(null)))
                .thenReturn(0L);

        long deleted = gateway.purgeAuditEventBatch(500, null);

        assertThat(deleted).isEqualTo(0L);
    }

    @Test
    @DisplayName("purgeAuditEventBatch(int) 1-arg frozen overload delegates to the global form")
    void purgeBatchOneArgOverload() {
        when(jdbcTemplate.queryForObject(
                eq("SELECT purge_audit_event_batch(?, ?)"), eq(Long.class),
                eq(500), eq(null)))
                .thenReturn(3L);

        assertThat(gateway.purgeAuditEventBatch(500)).isEqualTo(3L);
    }

    @Test
    @DisplayName("countEligibleAuditEvents mirrors the purge predicate: retention_until + resolved interval + company scope + no active hold (SPEC §5.5)")
    void countEligibleMirrorsPredicate() {
        java.time.OffsetDateTime now = java.time.OffsetDateTime.parse("2026-12-18T10:00:00Z");
        when(jdbcTemplate.queryForObject(
                eq(AuditEventPurgeRepository.COUNT_ELIGIBLE_SQL), eq(Long.class),
                eq(now), eq(now), eq(COMPANY_ID), eq(COMPANY_ID), eq(now)))
                .thenReturn(11L);

        assertThat(gateway.countEligibleAuditEvents(now, COMPANY_ID)).isEqualTo(11L);
        String sql = AuditEventPurgeRepository.COUNT_ELIGIBLE_SQL;
        assertThat(sql)
                .contains("FROM audit_event e")
                .contains("e.retention_until <= ?")
                .contains("INTERVAL '7 years'")
                .contains("p.scope = 'TENANT' AND p.company_id = e.company_id")
                .contains("p.scope = 'GLOBAL' AND p.company_id IS NULL")
                // Typed CAST: an untyped null company bind fails Postgres type
                // inference ($3) on the global path (RT-010 IT (i) caught it).
                .contains("CAST(? AS uuid) IS NULL OR e.company_id = ?")
                .contains("NOT EXISTS (SELECT 1 FROM legal_hold h")
                .contains("h.resource_type = 'AUDIT_EVENT' AND h.resource_id = e.event_id")
                .contains("h.document_type_id IS NULL AND h.resource_type IS NULL AND h.resource_id IS NULL");
    }

    @Test
    @DisplayName("countEligibleAuditEvents with null company counts globally")
    void countEligibleGlobal() {
        java.time.OffsetDateTime now = java.time.OffsetDateTime.parse("2026-12-18T10:00:00Z");
        when(jdbcTemplate.queryForObject(
                eq(AuditEventPurgeRepository.COUNT_ELIGIBLE_SQL), eq(Long.class),
                eq(now), eq(now), eq(null), eq(null), eq(now)))
                .thenReturn(0L);

        assertThat(gateway.countEligibleAuditEvents(now, null)).isZero();
    }

    @Test
    @DisplayName("eraseAuditClientIpBatch builds a uuid[] via createArrayOf and calls SELECT erase_audit_client_ip_batch(?, ?, ?)")
    void eraseBatchQuery() throws SQLException {
        UUID[] memberships = {MEMBERSHIP_ID};
        when(jdbcTemplate.execute(any(org.springframework.jdbc.core.ConnectionCallback.class)))
                .thenAnswer(invocation -> {
                    org.springframework.jdbc.core.ConnectionCallback<?> callback =
                            invocation.getArgument(0);
                    return callback.doInConnection(connection);
                });
        when(connection.createArrayOf(eq("uuid"), any(Object[].class))).thenReturn(sqlArray);
        when(jdbcTemplate.queryForObject(
                eq("SELECT erase_audit_client_ip_batch(?, ?, ?)"), eq(Long.class),
                eq(ACTOR_USER_ID), eq(sqlArray), eq(500)))
                .thenReturn(9L);

        long erased = gateway.eraseAuditClientIpBatch(ACTOR_USER_ID, memberships, 500);

        assertThat(erased).isEqualTo(9L);
        ArgumentCaptor<Object[]> arrayArg = ArgumentCaptor.forClass(Object[].class);
        verify(connection).createArrayOf(eq("uuid"), arrayArg.capture());
        assertThat(arrayArg.getValue()).containsExactly(MEMBERSHIP_ID);
    }

    @Test
    @DisplayName("eraseAuditClientIpBatch with an empty memberships array still builds a uuid[] (actor-only predicate)")
    void eraseBatchEmptyMemberships() throws SQLException {
        when(jdbcTemplate.execute(any(org.springframework.jdbc.core.ConnectionCallback.class)))
                .thenAnswer(invocation -> {
                    org.springframework.jdbc.core.ConnectionCallback<?> callback =
                            invocation.getArgument(0);
                    return callback.doInConnection(connection);
                });
        when(connection.createArrayOf(eq("uuid"), any(Object[].class))).thenReturn(sqlArray);
        when(jdbcTemplate.queryForObject(
                eq("SELECT erase_audit_client_ip_batch(?, ?, ?)"), eq(Long.class),
                eq(ACTOR_USER_ID), eq(sqlArray), eq(500)))
                .thenReturn(1L, 0L);

        long erased = gateway.eraseAuditClientIpBatch(ACTOR_USER_ID, new UUID[0], 500);

        assertThat(erased).isEqualTo(1L);
        ArgumentCaptor<Object[]> arrayArg = ArgumentCaptor.forClass(Object[].class);
        verify(connection).createArrayOf(eq("uuid"), arrayArg.capture());
        assertThat(arrayArg.getValue()).isEmpty();
    }
}
