package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.impl.repository.AuditEventPurgeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Batch-window executor over {@code audit_event} (SPEC §5.2/§5.5, RT-012):
 * one {@code DISABLE TRIGGER} -&gt; guarded function -&gt; {@code ENABLE
 * TRIGGER} sequence per transaction, on this separate bean so each window
 * runs in its own {@code REQUIRES_NEW} tx (no self-invocation). An exception
 * propagates untouched: the tx rollback restores both the rows and the
 * trigger (transactional DDL, SPIKE §2.4) — the executor never catches and
 * never attempts a compensating {@code ENABLE}.
 *
 * <p><b>Advisory-lock choreography (frozen reading of SPEC §5.2/§5.5):</b>
 * the session-level lock {@code pg_try_advisory_lock(hashtext(
 * 'atlas.retention.purge'))} is taken <b>by the caller</b> on a
 * <b>dedicated connection held for the whole run</b> ("conexao dedicada
 * segurada pelo chamador", §5.5). The executor therefore takes <b>no lock of
 * its own</b>: windows run on pool connections in strict sequence while the
 * caller's dedicated connection holds the single-run guarantee. Lock-acquisition
 * failure is the caller's problem to surface as a typed
 * {@code RetentionPurgeExecutionException}/skip — never a second concurrent
 * window. Callers that open an audit window outside a locked run (the
 * ADR-002 erasure path) must hold the same dedicated-connection session lock
 * before invoking {@link #eraseAuditIpWindow}.
 *
 * <p>Trip&eacute; note (SPEC §5.3): {@code DISABLE/ENABLE TRIGGER} requires
 * table ownership; in this wave the single datasource connects as {@code
 * atlas_ecm} (owner), which is also the granted caller of the guarded
 * functions. The functions' owner remains the DBA role — never the owner
 * under REVOKE.
 */
@Component
public class RetentionBatchExecutor {

    private static final Logger log = LoggerFactory.getLogger(RetentionBatchExecutor.class);

    static final String DISABLE_TRIGGER_SQL =
            "ALTER TABLE audit_event DISABLE TRIGGER trg_audit_event_append_only";
    static final String ENABLE_TRIGGER_SQL =
            "ALTER TABLE audit_event ENABLE TRIGGER trg_audit_event_append_only";

    private final AuditEventPurgeRepository gateway;
    private final JdbcTemplate jdbcTemplate;
    private final int batchSize;

    @Autowired
    public RetentionBatchExecutor(AuditEventPurgeRepository gateway,
                                  JdbcTemplate jdbcTemplate,
                                  @Value("${atlas.retention.batch-size:500}") int batchSize) {
        this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
        // F6: fail fast at bean creation — a batchSize<=0 makes the erase loop
        // (while erased>=batchSize) spin forever and the purge loops no-op.
        if (batchSize <= 0) {
            throw new IllegalStateException(
                    "atlas.retention.batch-size must be positive, got " + batchSize);
        }
        this.batchSize = batchSize;
    }

    /** Test seam: explicit batch size, no property resolution. */
    RetentionBatchExecutor(AuditEventPurgeRepository gateway, JdbcTemplate jdbcTemplate) {
        this(gateway, jdbcTemplate, 500);
    }

    /**
     * One purge window: DISABLE -&gt; {@code purge_audit_event_batch} -&gt;
     * ENABLE in a single {@code REQUIRES_NEW} tx. {@code companyId == null}
     * is the global form. The caller holds the session advisory lock (see
     * class javadoc).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long purgeAuditBatchWindow(int batchLimit, UUID companyId) {
        jdbcTemplate.execute(DISABLE_TRIGGER_SQL);
        long deleted = gateway.purgeAuditEventBatch(batchLimit, companyId);
        jdbcTemplate.execute(ENABLE_TRIGGER_SQL);
        return deleted;
    }

    /**
     * Erasure window loop (SPEC §5.5/D-C): slices
     * {@code erase_audit_client_ip_batch} in {@code atlas.retention.batch-size}
     * batches until the predicate is exhausted and returns the <b>total</b>
     * nulled. Each slice is its own DISABLE -&gt; function -&gt; ENABLE
     * window in the caller's {@code REQUIRES_NEW} tx — note the tx spans the
     * loop, so slices commit together here; callers needing per-slice commits
     * must call per slice. (RT-007/ADR-002 consumption decides; the frozen
     * contract is the total + the shared session lock held by the caller.)
     * A gateway failure propagates untouched and rolls the whole loop back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long eraseAuditIpWindow(UUID actorUserId, UUID[] companyUserIds) {
        Objects.requireNonNull(actorUserId, "actorUserId must not be null");
        Objects.requireNonNull(companyUserIds, "companyUserIds must not be null");
        long total = 0L;
        long erased;
        do {
            jdbcTemplate.execute(DISABLE_TRIGGER_SQL);
            erased = gateway.eraseAuditClientIpBatch(actorUserId, companyUserIds, batchSize);
            jdbcTemplate.execute(ENABLE_TRIGGER_SQL);
            total += erased;
        } while (erased >= batchSize);
        log.info("eraseAuditIpWindow done actorUserId={} total={}", actorUserId, total);
        return total;
    }
}
