package br.com.fusionlf.ecm.audit.impl.repository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Purpose-built {@link JdbcTemplate} gateway over the two guarded SQL
 * functions of migration {@code V20261218001} (SPEC §5.5): {@code
 * purge_audit_event_batch(int, uuid)} and {@code
 * erase_audit_client_ip_batch(uuid, uuid[], int)}. Not JPA: the eligibility
 * predicate lives inside the functions shipped as {@code SECURITY DEFINER}
 * (SPEC §1/D4), so the only honest call surface is the function itself.
 *
 * <p>This gateway never disables the append-only trigger and never checks
 * the advisory lock: both belong to the window discipline of {@code
 * RetentionBatchExecutor} and its callers (SPEC §5.2). A {@code null} company
 * means the global form of the purge function.
 */
@Component
public class AuditEventPurgeRepository {

    private static final String PURGE_SQL = "SELECT purge_audit_event_batch(?, ?)";
    private static final String ERASE_SQL = "SELECT erase_audit_client_ip_batch(?, ?, ?)";

    /**
     * Dry-run mirror of the {@code purge_audit_event_batch} eligibility
     * predicate (SPEC §5.5, §7.2 parity obligation): the predicate text is the
     * function's own, verbatim except {@code clock_timestamp()} becomes the
     * bound {@code ?} cutoff ({@code now}) so the count is deterministic under
     * the orchestrator's injected clock. {@code companyId == null} counts
     * every tenant. Parity is proven by IT (SPEC §9), never assumed.
     */
    public static final String COUNT_ELIGIBLE_SQL =
            "SELECT COUNT(*) FROM audit_event e"
                    + " WHERE e.retention_until <= ?"
                    + " AND e.occurred_at + COALESCE("
                    + "(SELECT p.retention_interval FROM retention_policy p"
                    + " WHERE p.enabled"
                    + " AND ((p.scope = 'TENANT' AND p.company_id = e.company_id)"
                    + " OR (p.scope = 'GLOBAL' AND p.company_id IS NULL))"
                    + " ORDER BY CASE p.scope WHEN 'TENANT' THEN 0 ELSE 1 END LIMIT 1),"
                    + " INTERVAL '7 years') <= ?"
                    + " AND (CAST(? AS uuid) IS NULL OR e.company_id = ?)"
                    + " AND NOT EXISTS (SELECT 1 FROM legal_hold h"
                    + " WHERE h.company_id = e.company_id"
                    + " AND h.released_at IS NULL"
                    + " AND (h.expires_at IS NULL OR h.expires_at > ?)"
                    + " AND ((h.resource_type = 'AUDIT_EVENT' AND h.resource_id = e.event_id)"
                    + " OR (h.document_type_id IS NULL AND h.resource_type IS NULL AND h.resource_id IS NULL)))";

    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public AuditEventPurgeRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
    }

    /** One guarded batch DELETE; {@code companyId == null} purges globally. Returns rows deleted. */
    public long purgeAuditEventBatch(int batchLimit, UUID companyId) {
        Long deleted = jdbcTemplate.queryForObject(PURGE_SQL, Long.class, batchLimit, companyId);
        return deleted == null ? 0L : deleted;
    }

    /** Global form of {@link #purgeAuditEventBatch(int, UUID)} (SPEC §5.5 frozen 1-arg overload). */
    public long purgeAuditEventBatch(int batchLimit) {
        return purgeAuditEventBatch(batchLimit, null);
    }

    /**
     * Dry-run mirror count of {@code purge_audit_event_batch} eligibility
     * (SPEC §5.5): {@code retention_until <= now} AND {@code occurred_at +
     * COALESCE(TENANT>GLOBAL, 7y) <= now} AND company scope AND no active
     * hold — the function's own predicate, verbatim. Zero DELETE, zero
     * window.
     */
    public long countEligibleAuditEvents(OffsetDateTime now, UUID companyId) {
        Objects.requireNonNull(now, "now must not be null");
        Long eligible = jdbcTemplate.queryForObject(COUNT_ELIGIBLE_SQL, Long.class,
                now, now, companyId, companyId, now);
        return eligible == null ? 0L : eligible;
    }

    /**
     * One guarded batch UPDATE ({@code client_ip = NULL}) for the subject
     * actor: the global user id plus every membership id, as a native
     * {@code uuid[]} array built on the call's own connection.
     */
    public long eraseAuditClientIpBatch(UUID actorUserId, UUID[] actorCompanyUserIds, int batchLimit) {
        Objects.requireNonNull(actorUserId, "actorUserId must not be null");
        Objects.requireNonNull(actorCompanyUserIds, "actorCompanyUserIds must not be null");
        Long erased = jdbcTemplate.execute(
                (org.springframework.jdbc.core.ConnectionCallback<Long>) connection -> {
            Object[] elements = new Object[actorCompanyUserIds.length];
            System.arraycopy(actorCompanyUserIds, 0, elements, 0, actorCompanyUserIds.length);
            java.sql.Array uuidArray;
            try {
                uuidArray = connection.createArrayOf("uuid", elements);
            } catch (SQLException e) {
                throw new IllegalStateException("could not build uuid[] for erase_audit_client_ip_batch", e);
            }
            return jdbcTemplate.queryForObject(ERASE_SQL, Long.class,
                    actorUserId, uuidArray, batchLimit);
                });
        return erased == null ? 0L : erased;
    }
}
