-- B7.2 ACL-SNAPSHOT: tenant-scoped monotonic grant revision + persisted resolution snapshot.
-- Flyway executes PostgreSQL migrations transactionally, so a failure leaves no partial state.
-- Re-running this file is safe (IF NOT EXISTS everywhere); no applied migration is edited.
--
-- Contract (SPEC 2.4 / ADR-017):
--   * acl_grant_revision is the single authority for "did the logical grant state move".
--     It is bumped by an atomic `revision = revision + 1` inside the very same transaction that
--     persists a SUCCESS grant mutation, so a rolled back mutation leaves the counter untouched.
--     The value is never accepted from a client.
--   * acl_resolution_snapshot is the server-side authority for multi-page reads. A cursor only
--     claims company / filter hash / last key / revision; the row plus the live counter decide.
--   * Lifetime is exactly 15 minutes, counted from the last refresh. Retention is a 15 minute
--     TTL, not an audit retention: the row is purgeable technical state and holds no PII.
--   * Only the compound digests are persisted (filter_hash, opaque page key). No subject, name,
--     e-mail, path, token or free-text payload is stored here.

CREATE TABLE IF NOT EXISTS acl_grant_revision (
    company_id UUID NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_acl_grant_revision PRIMARY KEY (company_id),
    CONSTRAINT fk_acl_grant_revision_company FOREIGN KEY (company_id)
        REFERENCES company (id) ON DELETE RESTRICT,
    CONSTRAINT chk_acl_grant_revision_revision CHECK (revision >= 0),
    CONSTRAINT chk_acl_grant_revision_updated_at CHECK (updated_at <= CURRENT_TIMESTAMP + INTERVAL '1 minute')
);

CREATE TABLE IF NOT EXISTS acl_resolution_snapshot (
    snapshot_id UUID NOT NULL DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL,
    filter_hash CHAR(64) NOT NULL,
    grant_revision BIGINT NOT NULL,
    last_sort_key VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    refreshed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL DEFAULT (CURRENT_TIMESTAMP + INTERVAL '15 minutes'),
    CONSTRAINT pk_acl_resolution_snapshot PRIMARY KEY (snapshot_id),
    CONSTRAINT fk_acl_resolution_snapshot_company FOREIGN KEY (company_id)
        REFERENCES company (id) ON DELETE CASCADE,
    CONSTRAINT chk_acl_resolution_snapshot_filter_hash CHECK (filter_hash ~ '^[a-f0-9]{64}$'),
    CONSTRAINT chk_acl_resolution_snapshot_grant_revision CHECK (grant_revision >= 0),
    CONSTRAINT chk_acl_resolution_snapshot_last_sort_key CHECK (
        last_sort_key IS NULL
        OR (BTRIM(last_sort_key) <> '' AND last_sort_key !~* '(e-?mail|token|secret|passwd|password)')
    ),
    CONSTRAINT chk_acl_resolution_snapshot_ttl CHECK (
        expires_at = refreshed_at + INTERVAL '15 minutes'
        AND refreshed_at >= created_at
        AND expires_at > created_at
    )
);

-- One row per logical (tenant, filter, revision, page boundary). COALESCE keeps the open page
-- (NULL boundary) unique too, so a replayed `open` converges on the same snapshot instead of
-- forking a second one. Concurrency loser converges on the winner instead of duplicating.
CREATE UNIQUE INDEX IF NOT EXISTS uq_acl_resolution_snapshot_scope
    ON acl_resolution_snapshot (company_id, filter_hash, grant_revision, COALESCE(last_sort_key, ''));

CREATE INDEX IF NOT EXISTS idx_acl_resolution_snapshot_company_filter_revision
    ON acl_resolution_snapshot (company_id, filter_hash, grant_revision);

CREATE INDEX IF NOT EXISTS idx_acl_resolution_snapshot_company_refreshed
    ON acl_resolution_snapshot (company_id, refreshed_at DESC);

CREATE INDEX IF NOT EXISTS idx_acl_resolution_snapshot_expires_at
    ON acl_resolution_snapshot (expires_at);

-- Seed one row per existing tenant so a fresh tenant never has to take a write lock on its first
-- read; a tenant created later is inserted on its first grant mutation by the atomic upsert.
INSERT INTO acl_grant_revision (company_id, revision, updated_at)
SELECT c.id, 0, CURRENT_TIMESTAMP
FROM company c
ON CONFLICT (company_id) DO NOTHING;
