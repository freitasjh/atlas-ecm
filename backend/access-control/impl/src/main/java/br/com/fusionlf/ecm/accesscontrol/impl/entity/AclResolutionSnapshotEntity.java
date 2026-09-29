package br.com.fusionlf.ecm.accesscontrol.impl.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.io.Serial;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Persisted, tenant-scoped logical grant snapshot backing multi-page reads (B7.2, SPEC §2.4,
 * ADR-017).
 *
 * <p>The row is technical state with a 15 minute TTL, not an audit record: it stores only the
 * compound {@code filterHash} digest, the opaque page boundary and the revision the snapshot was
 * opened at. No subject, name, e-mail, path, token or free-text payload is persisted, so a
 * snapshot row can never become a PII or secret carrier.</p>
 *
 * <p>{@code snapshotId} is the physical key; the logical key is
 * {@code (companyId, filterHash, grantRevision, lastSortKey)}, enforced by a unique index. A cursor
 * that claims a revision is still only a claim: {@code grantRevision} is compared against the
 * live {@code acl_grant_revision} counter before any page is served.</p>
 */
@Entity
@Table(name = "acl_resolution_snapshot")
public class AclResolutionSnapshotEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "snapshot_id", nullable = false)
    private UUID snapshotId;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "filter_hash", nullable = false, length = 64)
    private String filterHash;

    @Column(name = "grant_revision", nullable = false)
    private long grantRevision;

    @Column(name = "last_sort_key", length = 128)
    private String lastSortKey;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "refreshed_at", nullable = false)
    private OffsetDateTime refreshedAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    public UUID getSnapshotId() {
        return snapshotId;
    }

    public void setSnapshotId(UUID snapshotId) {
        this.snapshotId = snapshotId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public String getFilterHash() {
        return filterHash;
    }

    public void setFilterHash(String filterHash) {
        this.filterHash = filterHash;
    }

    public long getGrantRevision() {
        return grantRevision;
    }

    public void setGrantRevision(long grantRevision) {
        this.grantRevision = grantRevision;
    }

    public String getLastSortKey() {
        return lastSortKey;
    }

    public void setLastSortKey(String lastSortKey) {
        this.lastSortKey = lastSortKey;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getRefreshedAt() {
        return refreshedAt;
    }

    public void setRefreshedAt(OffsetDateTime refreshedAt) {
        this.refreshedAt = refreshedAt;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(OffsetDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }
}
