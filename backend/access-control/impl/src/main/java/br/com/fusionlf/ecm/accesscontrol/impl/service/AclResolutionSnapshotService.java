package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclSnapshotCursor;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSnapshotChangedException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclSnapshotStore;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclResolutionSnapshotEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclGrantRevisionRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclResolutionSnapshotRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

/**
 * Adapter over {@link AclSnapshotStore} backed by the access-control tables (B7.2, SPEC §2.4,
 * ADR-017).
 *
 * <p><b>Fail closed, always the same way.</b> Every way a page can become inconsistent —
 * malformed cursor, tampered envelope, cursor bound to another company or filter, missing row,
 * TTL elapsed, revision moved in either direction — answers the same generic
 * {@link AclSnapshotChangedException} ({@code 503 ACL_SNAPSHOT_CHANGED}) with no page, no total
 * and no hint about whether the resource exists, so a stale cursor can never be used as an oracle.
 * There is no fallback to an unfiltered read.</p>
 *
 * <p><b>The cursor is a claim, the store is the authority.</b> The revision carried by the cursor
 * is compared against {@code acl_grant_revision} re-read on every call, and the row is located by
 * the full logical key, so a forged revision or company buys nothing.</p>
 *
 * <p><b>Lifetime is exactly 15 minutes</b> from creation and from every refresh, so a snapshot that
 * is actively being paged never expires mid-walk while an abandoned one dies on its own. Purge is
 * idempotent and only ever removes rows that are already past their TTL.</p>
 */
@Service
public class AclResolutionSnapshotService implements AclSnapshotStore {

    private static final Logger log = LoggerFactory.getLogger(AclResolutionSnapshotService.class);

    private final AclResolutionSnapshotRepository snapshotRepository;
    private final AclGrantRevisionRepository revisionRepository;
    private final Clock clock;

    @Autowired
    public AclResolutionSnapshotService(AclResolutionSnapshotRepository snapshotRepository,
                                        AclGrantRevisionRepository revisionRepository) {
        this(snapshotRepository, revisionRepository, Clock.systemUTC());
    }

    /** Test seam: the TTL edge lives in the injected clock, never in {@code Instant.now()}. */
    AclResolutionSnapshotService(AclResolutionSnapshotRepository snapshotRepository,
                                 AclGrantRevisionRepository revisionRepository,
                                 Clock clock) {
        this.snapshotRepository = Objects.requireNonNull(snapshotRepository, "snapshotRepository must not be null");
        this.revisionRepository = Objects.requireNonNull(revisionRepository, "revisionRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long currentRevision(UUID companyId) {
        return revisionRepository.current(companyId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public AclSnapshotCursor open(UUID companyId, String canonicalFilter) {
        if (companyId == null) {
            throw new AclSnapshotChangedException();
        }
        String filterHash = AclSnapshotCursor.filterHash(canonicalFilter);
        long revision = revisionRepository.current(companyId);
        OffsetDateTime now = now();

        if (snapshotRepository.findSnapshot(companyId, filterHash, revision, null).isEmpty()) {
            AclResolutionSnapshotEntity candidate = snapshotOf(companyId, filterHash, revision, null, now);
            try {
                snapshotRepository.savedAndFlush(candidate);
            } catch (DataIntegrityViolationException concurrentOpen) {
                // Another session opened the same logical snapshot first: converge on the winner
                // instead of forking a second row, keeping `open` idempotent under concurrency.
                log.info("acl_snapshot=OPEN outcome=CONVERGED companyId={} grantRevision={}", companyId, revision);
            }
        }
        return new AclSnapshotCursor(companyId, filterHash, null, revision);
    }

    /**
     * Continues a walk. The open page row is the session authority: it must exist for the claimed
     * tenant, filter and revision, and it must still be inside its TTL. A page boundary is
     * materialized lazily on first use, so several concurrent walks of the same filter each get
     * their own row instead of overwriting one shared position.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public AclSnapshotCursor resume(AclSnapshotCursor cursor) {
        AclResolutionSnapshotEntity session = requireLiveSession(cursor);
        AclSnapshotCursor.requireCurrentRevision(cursor.grantRevision(), revisionRepository.current(cursor.companyId()));
        if (cursor.lastKey() != null) {
            requireBoundary(cursor);
        }
        return cursor;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void refresh(AclSnapshotCursor cursor) {
        AclResolutionSnapshotEntity session = requireLiveSession(cursor);
        AclSnapshotCursor.requireCurrentRevision(cursor.grantRevision(), revisionRepository.current(cursor.companyId()));
        OffsetDateTime refreshedAt = now();
        snapshotRepository.refreshLifetime(session.getSnapshotId(), refreshedAt, refreshedAt.plus(SNAPSHOT_TTL));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public int purgeExpired() {
        int removed = snapshotRepository.deleteExpired(now());
        if (removed > 0) {
            log.info("acl_snapshot=PURGE outcome=DELETED rows={}", removed);
        }
        return removed;
    }

    /**
     * Shared fail-closed resolution of the session row. Cross-tenant cursor, cursor bound to another
     * filter, missing session, elapsed TTL or a revision that moved in either direction all answer
     * the same generic 503, never a partial page and never a hint about what exists.
     */
    private AclResolutionSnapshotEntity requireLiveSession(AclSnapshotCursor cursor) {
        if (cursor == null) {
            throw new AclSnapshotChangedException();
        }
        requireAuthenticatedTenant(cursor.companyId());
        AclResolutionSnapshotEntity session = snapshotRepository
                .findSnapshot(cursor.companyId(), cursor.filterHash(), cursor.grantRevision(), null)
                .orElseThrow(AclSnapshotChangedException::new);
        AclSnapshotCursor.requireCurrentRevision(cursor.grantRevision(), session.getGrantRevision());
        if (isExpiredAt(session.getExpiresAt(), now())) {
            throw new AclSnapshotChangedException();
        }
        return session;
    }

    /**
     * Anti cross-tenant guard. When the request carries an authenticated tenant (the normal HTTP
     * path) the cursor must belong to it; a snapshot of another tenant is the generic 503, never
     * another tenant's page. Outside a tenant scope — internal callers with no request bound — the
     * company carried by the cursor is the only scope available, and the session row above still
     * has to exist.
     */
    private void requireAuthenticatedTenant(UUID cursorCompanyId) {
        UUID authenticated = CompanyContext.getCurrentCompanyId();
        if (authenticated != null && !authenticated.equals(cursorCompanyId)) {
            log.info("acl_snapshot=RESUME outcome=SCOPE_REJECTED");
            throw new AclSnapshotChangedException();
        }
    }

    /**
     * Registers the page boundary of a live session. The boundary is a pagination position inside
     * an already verified session, so materializing it grants no access of its own; the unique
     * index makes a concurrent walker converge instead of duplicating the row.
     */
    private void requireBoundary(AclSnapshotCursor cursor) {
        if (snapshotRepository.findSnapshot(cursor.companyId(), cursor.filterHash(), cursor.grantRevision(),
                cursor.lastKey()).isPresent()) {
            return;
        }
        OffsetDateTime now = now();
        AclResolutionSnapshotEntity boundary = snapshotOf(cursor.companyId(), cursor.filterHash(),
                cursor.grantRevision(), cursor.lastKey(), now);
        try {
            snapshotRepository.savedAndFlush(boundary);
        } catch (DataIntegrityViolationException concurrentWalk) {
            log.info("acl_snapshot=BOUNDARY outcome=CONVERGED companyId={} grantRevision={}",
                    cursor.companyId(), cursor.grantRevision());
        }
    }

    /** TTL edge, kept next to {@link #SNAPSHOT_TTL} so 14:59 is live and 15:00 is not. */
    static boolean isExpiredAt(OffsetDateTime expiresAt, OffsetDateTime now) {
        if (expiresAt == null || now == null) {
            throw new IllegalArgumentException("expiresAt and now are required");
        }
        return !expiresAt.isAfter(now);
    }

    private static AclResolutionSnapshotEntity snapshotOf(UUID companyId, String filterHash, long revision,
                                                           String lastSortKey, OffsetDateTime now) {
        AclResolutionSnapshotEntity entity = new AclResolutionSnapshotEntity();
        entity.setSnapshotId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setFilterHash(filterHash);
        entity.setGrantRevision(revision);
        entity.setLastSortKey(lastSortKey);
        entity.setCreatedAt(now);
        entity.setRefreshedAt(now);
        entity.setExpiresAt(now.plus(SNAPSHOT_TTL));
        return entity;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
    }
}
