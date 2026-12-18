package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.api.exception.AuditErasureException;
import br.com.fusionlf.ecm.audit.api.service.AuditErasurePort;
import br.com.fusionlf.ecm.audit.api.service.ErasureCounts;
import br.com.fusionlf.ecm.audit.api.service.ErasureLockHandle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * LGPD erasure bridge (SPEC-002 §6.3, TASKS C-11 LG-004): read-only global
 * counts and a write that exists ONLY inside the ADR-001 window. This class
 * never extends the tenant-scoped query service and never issues a bare
 * DELETE/UPDATE/INSERT against the trail — the sole write path is
 * {@link RetentionBatchExecutor#eraseAuditIpWindow(UUID, UUID[])}.
 *
 * <p><b>Lock and progress (honest reading of the landed ADR-001 executor):</b>
 * this port is the direct caller of the executor, so it takes the session
 * advisory lock on a dedicated connection BEFORE opening the window and
 * always releases/closes it afterwards (identity/impl stays SQL-free, SPEC
 * §6.3). The executor owns {@code REQUIRES_NEW} on a pooled connection; the
 * dedicated connection holds the single-run guarantee for the whole window.
 * All slices of one window run in a single transaction, so a mid-window
 * failure rolls back every slice and {@code erasedSoFar == 0} is the only
 * truthful value for THIS execution; accumulated progress belongs to the
 * run's counts in identity.
 */
@Component
public class AuditErasurePortImpl implements AuditErasurePort {

    private static final Logger log = LoggerFactory.getLogger(AuditErasurePortImpl.class);

    private static final String FAILURE_MESSAGE = "audit client_ip erasure window failed";
    private static final String LOCK_FAILURE_MESSAGE = "audit erasure advisory lock unavailable";

    static final String LOCK_SQL = "SELECT pg_try_advisory_lock(hashtext('atlas.retention.purge'))";
    static final String UNLOCK_SQL = "SELECT pg_advisory_unlock(hashtext('atlas.retention.purge'))";

    private final NamedParameterJdbcTemplate namedJdbc;
    private final RetentionBatchExecutor executor;
    private final DataSource dataSource;

    @Autowired
    public AuditErasurePortImpl(NamedParameterJdbcTemplate namedJdbc, RetentionBatchExecutor executor,
                                DataSource dataSource) {
        this.namedJdbc = Objects.requireNonNull(namedJdbc, "namedJdbc must not be null");
        this.executor = Objects.requireNonNull(executor, "executor must not be null");
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource must not be null");
    }

    /**
     * Global counts, fully parameterized and read-only. An empty membership
     * list short-circuits the Java-side predicate to actor-only (D-C): no
     * membership branch and no bound array, so no foreign membership can ever
     * match. The two actor counts are informational (overlap allowed); only
     * {@code ip_rows} is DISTINCT and anchored in the confirmation hash.
     */
    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public ErasureCounts countForTitular(UUID actorUserId, List<UUID> actorCompanyUserIds) {
        Objects.requireNonNull(actorUserId, "actorUserId must not be null");
        List<UUID> memberships = List.copyOf(
                Objects.requireNonNull(actorCompanyUserIds, "actorCompanyUserIds must not be null"));

        String membershipBranch = "";
        String byMembershipSelect = "0";

        if (!memberships.isEmpty()) {
            membershipBranch = " OR actor_company_user_id IN (:memberships)" ;
        }

         if (!memberships.isEmpty()) {
             byMembershipSelect = "(SELECT COUNT(*) FROM audit_event WHERE actor_company_user_id IN (:memberships))";
         }

        StringBuilder sql = new StringBuilder("SELECT ");
                sql.append("(SELECT COUNT(*) FROM audit_event WHERE actor_user_id = :actorUserId) AS by_actor_user_id, ");
                sql.append(byMembershipSelect);
                sql.append(" AS by_actor_company_user_id, ");
                sql.append("(SELECT COUNT(DISTINCT event_id) FROM audit_event WHERE client_ip IS NOT NULL ");
                sql.append("AND (actor_user_id = :actorUserId");
                sql.append(membershipBranch);
                sql.append(")) AS ip_rows");

        MapSqlParameterSource params = new MapSqlParameterSource().addValue("actorUserId", actorUserId);
        if (!memberships.isEmpty()) {
            params.addValue("memberships", memberships);
        }
        ErasureCounts counts = namedJdbc.queryForObject(sql.toString(), params,
                (rs, rowNum) -> new ErasureCounts(rs.getLong(1), rs.getLong(2), rs.getLong(3)));

        if (counts == null) {
            return new ErasureCounts(0L, 0L, 0L);
        }

        return counts;
    }

    /**
     * Takes the session advisory lock on a dedicated connection (503 fail-closed
     * when held elsewhere or unavailable), then delegates the entire write to
     * the ADR-001 window — no trigger toggle and no trail SQL here. An empty
     * list becomes an empty UUID[], which the guarded function's
     * {@code = ANY('{}')} predicate treats as false-safe.
     */
    @Override
    public long eraseClientIp(UUID actorUserId, List<UUID> actorCompanyUserIds) {
        ErasureLockHandle handle = tryAcquireLock();
        if (handle == null) {
            throw new AuditErasureException(LOCK_FAILURE_MESSAGE, 0L, HttpStatus.SERVICE_UNAVAILABLE);
        }
        try (ErasureLockHandle held = handle) {
            return eraseClientIpLocked(actorUserId, actorCompanyUserIds, held);
        }
    }

    @Override
    public ErasureLockHandle tryAcquireLock() {
        Connection connection;
        try {
            connection = dataSource.getConnection();
        } catch (SQLException failure) {
            throw new AuditErasureException(LOCK_FAILURE_MESSAGE, failure, 0L,
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        boolean locked;
        try (PreparedStatement statement = connection.prepareStatement(LOCK_SQL)) {
            try (ResultSet result = statement.executeQuery()) {
                locked = result.next() && result.getBoolean(1);
            }
        } catch (SQLException failure) {
            closeQuietly(connection);
            throw new AuditErasureException(LOCK_FAILURE_MESSAGE, failure, 0L,
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (!locked) {
            closeQuietly(connection);
            return null;
        }
        // Each acquire owns a NEW connection captured in the handle's release
        // action — no mutable field, so concurrent callers cannot steal it.
        return new ErasureLockHandle(() -> releaseLock(connection));
    }

    @Override
    public long eraseClientIpLocked(UUID actorUserId, List<UUID> actorCompanyUserIds,
                                    ErasureLockHandle handle) {
        Objects.requireNonNull(actorUserId, "actorUserId must not be null");
        List<UUID> memberships = List.copyOf(
                Objects.requireNonNull(actorCompanyUserIds, "actorCompanyUserIds must not be null"));
        Objects.requireNonNull(handle, "handle must not be null");
        UUID[] ids = memberships.toArray(new UUID[0]);

        // The lock is held by the caller's handle; this method neither
        // acquires nor releases it (the window uses the executor's pooled
        // connection; the handle's connection keeps the session lock alive).
        try {
            return executor.eraseAuditIpWindow(actorUserId, ids);
        } catch (AuditErasureException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            // One REQUIRES_NEW tx wraps all slices: rollback erases this
            // execution's progress, so reporting a positive number would lie.
            throw new AuditErasureException(FAILURE_MESSAGE, failure, 0L);
        }
    }

    /** Best-effort unlock + close of a dedicated connection; no-op after close. */
    private void releaseLock(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement(UNLOCK_SQL)) {
            try (ResultSet ignored = statement.executeQuery()) {
                // unlock acknowledged; the close below releases it regardless
            }
        } catch (SQLException failure) {
            log.warn("audit erasure advisory unlock failed; closing connection", failure);
        } finally {
            closeQuietly(connection);
        }
    }

    private static void closeQuietly(Connection connection) {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // closing a dead dedicated connection: the session lock dies with it
        }
    }
}
