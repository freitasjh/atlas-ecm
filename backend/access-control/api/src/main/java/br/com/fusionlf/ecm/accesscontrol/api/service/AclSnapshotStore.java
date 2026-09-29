package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.AclSnapshotCursor;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSnapshotChangedException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Port of the tenant-scoped logical grant snapshot backing multi-page reads (SPEC §2.4, ADR-017).
 *
 * <p>Two responsibilities, both tenant-scoped and both fail-closed:</p>
 * <ul>
 *   <li><b>Revision.</b> {@link #currentRevision} returns the monotonic per-company counter that
 *       is bumped in the very same transaction that persists any grant change
 *       ({@link GrantRevisionAdvancer}), so a rolled back mutation leaves the revision untouched.
 *       The value is never accepted from a client; only this read is authoritative.</li>
 *   <li><b>Snapshot.</b> {@link #open} starts a snapshot at the current revision and
 *       {@link #resume} continues it. Every page of one logical request uses the same
 *       {@code grantRevision}, therefore the same content and the same exact total.</li>
 * </ul>
 *
 * <p>Implementations must answer {@link AclSnapshotChangedException} — generic
 * {@code 503 ACL_SNAPSHOT_CHANGED}, zero partial page, zero invented total — when the cursor is
 * invalid, malformed, tampered, bound to another company or filter, missing, older than
 * {@link #SNAPSHOT_TTL}, or when the revision moved. They must never fall back to an unfiltered
 * read, and {@link #purgeExpired} must be idempotent so cleanup can be replayed.</p>
 */
public interface AclSnapshotStore {

    /** Snapshot lifetime counted from creation or last refresh: exactly 15 minutes. */
    Duration SNAPSHOT_TTL = Duration.ofMinutes(15);

    /** Authoritative monotonic tenant revision. Never derived from a client-supplied value. */
    long currentRevision(UUID companyId);

    /** Opens a snapshot for the tenant/filter pair at the current revision. */
    AclSnapshotCursor open(UUID companyId, String canonicalFilter);

    /**
     * Continues an existing snapshot, revalidating company scope, filter hash, expiry and the
     * authoritative revision. Any violation fails closed with {@link AclSnapshotChangedException}.
     */
    AclSnapshotCursor resume(AclSnapshotCursor cursor);

    /** Extends the snapshot lifetime from now, keeping its original revision and page boundary. */
    void refresh(AclSnapshotCursor cursor);

    /**
     * Deletes snapshots older than {@link #SNAPSHOT_TTL}. Idempotent: replaying the cleanup over an
     * already purged window deletes nothing and never touches a live snapshot.
     *
     * @return number of removed rows
     */
    int purgeExpired();

    /** Expiry test shared by implementations and tests so the 15 minute edge lives in one place. */
    static boolean isExpired(Instant createdAt, Instant now) {
        if (createdAt == null || now == null) {
            throw new IllegalArgumentException("createdAt and now are required");
        }
        return !createdAt.plus(SNAPSHOT_TTL).isAfter(now);
    }
}
