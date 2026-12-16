package br.com.fusionlf.ecm.accesscontrol.impl.repository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Native-SQL purge gateway over the ACL audit trail (RT-006, C-11/ADR-001).
 * Purpose-built {@link JdbcTemplate} (precedent {@code
 * AuditEventPurgeGateway}), not JPA: the eligibility predicate must read the
 * audit-owned {@code retention_policy} and {@code legal_hold} tables by SQL.
 *
 * <p>Hold/policy read mechanism (decision, RT-006): SPEC section 5.5 freezes
 * "identical SQL mirrors in the guarded function, the gateway and both purge
 * ports" — the resolution of {@code retention_policy} ({@code TENANT>GLOBAL},
 * 7-year floor) and the active-hold predicate are SQL fragments inside each
 * port, never a cross-module repository call. There is no audit/api
 * hold-query port to consume (RT-004 froze only the place/release {@code
 * LegalHoldService}); {@code LegalHoldRepository} /
 * {@code RetentionPolicyRepository} doc-comments state the same ("queries
 * live in SQL ... never duplicated here"). Tables are read-only here: no
 * INSERT/UPDATE/DELETE ever targets {@code retention_policy},
 * {@code legal_hold} or {@code retention_purge_run} from this class
 * (RetentionScopeTest RT-009 whitelists exactly this file).</p>
 *
 * <p>Predicate (mirrors {@code purge_audit_event_batch} V20261218001 with
 * ACL targets, SPEC sections 3.3/5.5): {@code retention_until <= now} AND
 * {@code occurred_at + COALESCE(resolved TENANT>GLOBAL interval, 7 years)
 * &lt;= now} AND company scope AND no active hold (unreleased, unexpired,
 * resource-target or tenant-wide). Keyset {@code (retention_until,
 * event_id)} with {@code LIMIT} bounds the event delete per batch. The
 * operation delete adds the child guard: {@code NOT EXISTS} live event of
 * the operation, recomputed in the same batch transaction — an operation
 * whose last event died in this batch or an earlier one is collected here
 * (child-first within the batch).</p>
 */
@Repository
public class AclAuditPurgeRepository {

    private static final String DELETE_EVENTS_SQL = """
            DELETE FROM acl_audit_event e
             WHERE e.event_id IN (SELECT x.event_id FROM acl_audit_event x
                   WHERE x.retention_until <= ?
                     AND x.occurred_at + COALESCE(
                           (SELECT p.retention_interval FROM retention_policy p
                             WHERE p.enabled
                               AND ((p.scope = 'TENANT' AND p.company_id = x.company_id)
                                 OR (p.scope = 'GLOBAL' AND p.company_id IS NULL))
                             ORDER BY CASE p.scope WHEN 'TENANT' THEN 0 ELSE 1 END
                             LIMIT 1),
                           INTERVAL '7 years') <= ?
                     AND (CAST(? AS uuid) IS NULL OR x.company_id = ?)
                     AND NOT EXISTS (SELECT 1 FROM legal_hold h
                           WHERE h.company_id = x.company_id
                             AND h.released_at IS NULL
                             AND (h.expires_at IS NULL OR h.expires_at > ?)
                             AND ((h.resource_type = 'ACL_AUDIT_EVENT' AND h.resource_id = x.event_id)
                               OR (h.document_type_id IS NULL AND h.resource_type IS NULL AND h.resource_id IS NULL)))
                   ORDER BY x.retention_until, x.event_id
                   LIMIT ?)
            """;

    // F13: bounded by the same batchLimit as the event delete (subquery +
    // LIMIT ?), so one batch never sweeps the whole childless-operation set;
    // the orchestrator loops events>0 || operations>0 until both drain.
    private static final String DELETE_OPERATIONS_SQL = """
            DELETE FROM acl_audit_operation o
             WHERE o.operation_id IN (SELECT x.operation_id FROM acl_audit_operation x
                   WHERE x.retention_until <= ?
                     AND x.occurred_at + COALESCE(
                           (SELECT p.retention_interval FROM retention_policy p
                             WHERE p.enabled
                               AND ((p.scope = 'TENANT' AND p.company_id = x.company_id)
                                 OR (p.scope = 'GLOBAL' AND p.company_id IS NULL))
                             ORDER BY CASE p.scope WHEN 'TENANT' THEN 0 ELSE 1 END
                             LIMIT 1),
                           INTERVAL '7 years') <= ?
                     AND (CAST(? AS uuid) IS NULL OR x.company_id = ?)
                     AND NOT EXISTS (SELECT 1 FROM legal_hold h
                           WHERE h.company_id = x.company_id
                             AND h.released_at IS NULL
                             AND (h.expires_at IS NULL OR h.expires_at > ?)
                             AND ((h.resource_type = 'ACL_AUDIT_OPERATION' AND h.resource_id = x.operation_id)
                               OR (h.document_type_id IS NULL AND h.resource_type IS NULL AND h.resource_id IS NULL)))
                     AND NOT EXISTS (SELECT 1 FROM acl_audit_event c
                           WHERE c.operation_id = x.operation_id AND c.company_id = x.company_id)
                   ORDER BY x.retention_until, x.operation_id
                   LIMIT ?)
            """;

    private static final String COUNT_EXPIrable_SQL = """
            SELECT COUNT(*) FROM acl_audit_event e
             WHERE e.retention_until <= ?
               AND e.occurred_at + COALESCE(
                     (SELECT p.retention_interval FROM retention_policy p
                       WHERE p.enabled
                         AND ((p.scope = 'TENANT' AND p.company_id = e.company_id)
                           OR (p.scope = 'GLOBAL' AND p.company_id IS NULL))
                       ORDER BY CASE p.scope WHEN 'TENANT' THEN 0 ELSE 1 END
                       LIMIT 1),
                     INTERVAL '7 years') <= ?
               AND (CAST(? AS uuid) IS NULL OR e.company_id = ?)
               AND NOT EXISTS (SELECT 1 FROM legal_hold h
                     WHERE h.company_id = e.company_id
                       AND h.released_at IS NULL
                       AND (h.expires_at IS NULL OR h.expires_at > ?)
                       AND ((h.resource_type = 'ACL_AUDIT_EVENT' AND h.resource_id = e.event_id)
                         OR (h.document_type_id IS NULL AND h.resource_type IS NULL AND h.resource_id IS NULL)))
            """;

    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public AclAuditPurgeRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
    }

    /** Deleted rows of one batch: events first, then childless operations. */
    public record DeletedCounts(long eventsDeleted, long operationsDeleted) {
    }

    /**
     * One child-first batch inside the caller's (the port's REQUIRES_NEW)
     * transaction: bounded event delete (keyset, LIMIT), then the operation
     * delete guarded by NOT EXISTS on live children.
     */
    public DeletedCounts deleteExpiredBatch(OffsetDateTime now, UUID companyId, int batchLimit) {
        Objects.requireNonNull(now, "now must not be null");
        if (batchLimit <= 0) {
            throw new IllegalArgumentException("batchLimit must be positive, got " + batchLimit);
        }
        Timestamp cutoff = Timestamp.from(now.toInstant());
        long eventsDeleted = jdbcTemplate.update(DELETE_EVENTS_SQL,
                cutoff, cutoff, companyId, companyId, cutoff, batchLimit);
        long operationsDeleted = jdbcTemplate.update(DELETE_OPERATIONS_SQL,
                cutoff, cutoff, companyId, companyId, cutoff, batchLimit);
        return new DeletedCounts(eventsDeleted, operationsDeleted);
    }

    /** Dry-run mirror: eligible-event count with the identical predicate. */
    public long countExpirable(OffsetDateTime now, UUID companyId) {
        Objects.requireNonNull(now, "now must not be null");
        Timestamp cutoff = Timestamp.from(now.toInstant());
        Long count = jdbcTemplate.queryForObject(COUNT_EXPIrable_SQL, Long.class,
                cutoff, cutoff, companyId, companyId, cutoff);
        return count == null ? 0L : count;
    }
}
