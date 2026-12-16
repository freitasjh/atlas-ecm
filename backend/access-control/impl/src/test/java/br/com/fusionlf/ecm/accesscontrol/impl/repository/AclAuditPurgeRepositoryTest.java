package br.com.fusionlf.ecm.accesscontrol.impl.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit gate for {@link AclAuditPurgeRepository} (RT-006, C-11/ADR-001): the
 * native-SQL mirror of the trail purge predicate (SPEC section 5.5, ACL batch
 * order; section 3.3 floor + {@code TENANT>GLOBAL}). The SQL literals are
 * asserted here so a rename in the predicate breaks this test first.
 *
 * <p>Hold/policy reads are native SQL inside this repository by the frozen
 * mirror mechanism (SPEC section 5.5: identical SQL mirrors in the guarded
 * function, gateway and both purge ports; no audit/api hold-query port
 * exists — RT-004 froze only the place/release service). The unit proofs pin
 * the exact predicate text and the child-first call order; the behavioural
 * proofs (live row preserved, hold/active/floor cases) run in LegalHoldIT and
 * RetentionPurgeJobIT(f) over Testcontainers.</p>
 */
@ExtendWith(MockitoExtension.class)
class AclAuditPurgeRepositoryTest {

    private static final UUID COMPANY_ID = UUID.fromString("e6000000-0000-4000-8000-000000000001");
    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 12, 15, 12, 0, 0, 0, ZoneOffset.UTC);

    @Mock
    private JdbcTemplate jdbcTemplate;

    private AclAuditPurgeRepository repository;

    @BeforeEach
    void setUp() {
        repository = new AclAuditPurgeRepository(jdbcTemplate);
    }

    @Test
    @DisplayName("deleteExpiredBatch deletes events first, then childless operations (child-first order)")
    void deleteExpiredBatch_childFirstOrder() {
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1, 1);

        AclAuditPurgeRepository.DeletedCounts counts =
                repository.deleteExpiredBatch(NOW, COMPANY_ID, 500);

        assertThat(counts.eventsDeleted()).isEqualTo(1);
        assertThat(counts.operationsDeleted()).isEqualTo(1);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        var order = inOrder(jdbcTemplate);
        order.verify(jdbcTemplate, org.mockito.Mockito.times(2))
                .update(sql.capture(), any(Object[].class));
        assertThat(sql.getAllValues()).hasSize(2);
        assertThat(sql.getAllValues().get(0))
                .as("first DELETE must target acl_audit_event (child-first)")
                .contains("DELETE FROM acl_audit_event")
                .doesNotContain("DELETE FROM acl_audit_operation");
        assertThat(sql.getAllValues().get(1))
                .as("second DELETE must target acl_audit_operation")
                .contains("DELETE FROM acl_audit_operation");
    }

    @Test
    @DisplayName("event predicate carries the 7y floor, TENANT>GLOBAL resolution and the ACL_AUDIT_EVENT hold guard")
    void eventPredicateCarriesFloorPolicyAndHold() {
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(0, 0);

        repository.deleteExpiredBatch(NOW, COMPANY_ID, 500);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, org.mockito.Mockito.atLeastOnce())
                .update(sql.capture(), any(Object[].class));
        String eventSql = sql.getAllValues().stream()
                .filter(s -> s.contains("acl_audit_event"))
                .findFirst()
                .orElseThrow();
        assertThat(eventSql)
                .contains("retention_until <= ?")
                .contains("occurred_at + COALESCE(")
                .contains("scope = 'TENANT'")
                .contains("scope = 'GLOBAL'")
                .contains("INTERVAL '7 years'")
                .contains("FROM legal_hold")
                .contains("h.released_at IS NULL")
                .contains("(h.expires_at IS NULL OR h.expires_at > ?)")
                .contains("h.resource_type = 'ACL_AUDIT_EVENT'")
                .contains("h.resource_type IS NULL AND h.resource_id IS NULL")
                .contains("ORDER BY x.retention_until, x.event_id")
                .contains("LIMIT ?");
    }

    @Test
    @DisplayName("operation delete is guarded by NOT EXISTS on acl_audit_event (live child preserved)")
    void operationDeleteHasNotExistsGuard() {
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(0, 0);

        repository.deleteExpiredBatch(NOW, COMPANY_ID, 500);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, org.mockito.Mockito.atLeastOnce())
                .update(sql.capture(), any(Object[].class));
        String operationSql = sql.getAllValues().stream()
                .filter(s -> s.contains("DELETE FROM acl_audit_operation"))
                .findFirst()
                .orElseThrow();
        assertThat(operationSql)
                .contains("NOT EXISTS (SELECT 1 FROM acl_audit_event")
                .contains("retention_until <= ?")
                .contains("occurred_at + COALESCE(")
                .contains("h.resource_type = 'ACL_AUDIT_OPERATION'")
                .contains("IN (SELECT")
                .contains("LIMIT ?");
    }

    @Test
    @DisplayName("countExpirable mirrors the event predicate without any DELETE")
    void countExpirableMirrorsPredicate() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(3L);

        long count = repository.countExpirable(NOW, COMPANY_ID);

        assertThat(count).isEqualTo(3L);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).queryForObject(sql.capture(), eq(Long.class), any(Object[].class));
        assertThat(sql.getValue())
                .contains("COUNT(*)")
                .contains("FROM acl_audit_event")
                .contains("retention_until <= ?")
                .contains("h.resource_type = 'ACL_AUDIT_EVENT'")
                .doesNotContain("DELETE");
        verify(jdbcTemplate, never()).update(anyString(), any(Object[].class));
    }

    @Test
    @DisplayName("null-now / non-positive limit are rejected before any SQL runs")
    void invalidArgumentsRejected() {
        assertThatThrownBy(() -> repository.deleteExpiredBatch(null, COMPANY_ID, 10))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> repository.deleteExpiredBatch(NOW, COMPANY_ID, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> repository.deleteExpiredBatch(NOW, COMPANY_ID, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> repository.countExpirable(null, COMPANY_ID))
                .isInstanceOf(NullPointerException.class);
        verify(jdbcTemplate, never()).update(anyString(), any(Object[].class));
        verify(jdbcTemplate, never()).queryForObject(anyString(), eq(Long.class),
                any(Object[].class));
    }
}
