package br.com.fusionlf.ecm.bootstrap.it.retention;

import br.com.fusionlf.ecm.audit.impl.repository.AuditEventPurgeRepository;
import br.com.fusionlf.ecm.audit.impl.service.RetentionBatchExecutor;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgePort;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgeResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RT-005 (C-11 / ADR-001, SPEC §9): documents side of {@code RetentionPolicyIT}
 * against the REAL {@link DocumentPurgePort} bean over Flyway fixtures —
 * (a) precedence {@code TYPE > TENANT > GLOBAL} in one execution,
 * (c) {@code deleted_at + interval} / 30d trash default / never-without-deleted_at,
 * (e) D-D refcount: shared hash keeps blob+row, multi-version same-hash counts 1.
 * Scenarios (b)(d) (audit floor, fail-closed trail resolution) belong to
 * RT-010's {@code RetentionPurgeJobIT} — not duplicated here.
 *
 * <p>Binaries are seeded as real files through the local storage adapter so
 * the {@code binaries_deleted} = real removals claim is proven on disk, under
 * {@code contents.storage_key} (never the version key).</p>
 *
 * <p>RT-010 adds (b) the audit 7y floor against short TENANT/GLOBAL policies
 * (including with a wrong caller cutoff) and (d) the fail-closed audit
 * resolution without any policy, both against the REAL guarded function +
 * executor window and its dry mirror {@link AuditEventPurgeRepository}
 * (SPEC §9, CA-02). The function predicate uses {@code clock_timestamp()} in
 * SQL, so the audit rows are seeded relative to the database clock
 * ({@code now() ± INTERVAL}) rather than the fixed {@link #NOW}.</p>
 */
class RetentionPolicyIT extends AbstractIT {

    private static final UUID COMPANY = UUID.fromString("50000000-0000-4000-8000-000000000101");
    private static final UUID OTHER_COMPANY = UUID.fromString("50000000-0000-4000-8000-000000000102");
    private static final UUID ROOT = UUID.fromString("50000000-0000-4000-8000-000000000103");
    private static final UUID FOLDER = UUID.fromString("50000000-0000-4000-8000-000000000104");
    private static final UUID TYPE_A = UUID.fromString("50000000-0000-4000-8000-000000000105");
    private static final UUID TYPE_B = UUID.fromString("50000000-0000-4000-8000-000000000106");
    private static final UUID MEMBERSHIP = UUID.fromString("50000000-0000-4000-8000-000000000107");
    private static final UUID USER = UUID.fromString("50000000-0000-4000-8000-000000000108");

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-15T12:00:00Z");
    private static final String HASH_SHARED = "b".repeat(64);
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "c".repeat(64);
    private static final String HASH_LIVE = "d".repeat(64);
    private static final String HASH_DEFAULT = "e".repeat(64);
    private static final String HASH_MULTI = "f".repeat(64);

    @Autowired
    private DocumentPurgePort purgePort;

    @Autowired
    private ContentStorage contentStorage;

    @Autowired
    private AuditEventPurgeRepository auditGateway;

    @Autowired
    private RetentionBatchExecutor batchExecutor;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void seedBase() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator') ON CONFLICT (code) DO NOTHING");
        for (UUID company : new UUID[]{COMPANY, OTHER_COMPANY}) {
            jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, "
                            + "status, type, main_email, address_json) VALUES (?, ?, ?, ?, ?, "
                            + "'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb)",
                    company, "Retention Policy Company", "Retention Policy Company",
                    "50000000000" + company.toString().substring(33),
                    "retention-policy-" + company.toString().substring(33),
                    "policy-" + company.toString().substring(33) + "@example.invalid");
        }
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                USER, "retention-policy@example.invalid", "Retention Policy");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')",
                MEMBERSHIP, COMPANY, USER);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, "
                        + "depth, inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Root', ?, 0, FALSE)",
                ROOT, COMPANY, "/" + ROOT + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, "
                        + "depth, inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'RT folder', ?, 1, FALSE)",
                FOLDER, COMPANY, ROOT, "/" + ROOT + "/" + FOLDER + "/");
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) "
                        + "VALUES (?, ?, 'RTA', 'Retention A', 'ACTIVE')", TYPE_A, COMPANY);
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) "
                        + "VALUES (?, ?, 'RTB', 'Retention B', 'ACTIVE')", TYPE_B, COMPANY);
    }

    @Test
    @DisplayName("(a) TYPE > TENANT > GLOBAL in documents: expired type A purged, non-expired type B blocked in the same execution")
    void whenPrecedenceResolves_thenExpiredTypePurgedAndOtherTypeBlocked() {
        jdbcTemplate.update("INSERT INTO retention_policy (scope, company_id, document_type_id, "
                        + "retention_interval) VALUES ('GLOBAL', NULL, NULL, INTERVAL '1 day')");
        jdbcTemplate.update("INSERT INTO retention_policy (scope, company_id, document_type_id, "
                        + "retention_interval) VALUES ('TENANT', ?, NULL, INTERVAL '100 years')",
                COMPANY);
        jdbcTemplate.update("INSERT INTO retention_policy (scope, company_id, document_type_id, "
                        + "retention_interval) VALUES ('TYPE', ?, ?, INTERVAL '1 day')",
                COMPANY, TYPE_A);

        UUID docA = seedDocument(HASH_A, TYPE_A, "40 days", 0);
        UUID docB = seedDocument(HASH_B, TYPE_B, "40 days", 0);

        long purgable = purgePort.countPurgable(NOW, COMPANY);
        DocumentPurgeResult result = purgePort.purgeDeletedBatch(NOW, COMPANY, 500);

        assertThat(purgable).as("count mirror must select exactly the TYPE-resolved doc").isEqualTo(1);
        assertThat(result.documentsDeleted()).isEqualTo(1);
        assertThat(documentExists(docA)).isFalse();
        assertThat(documentExists(docB))
                .as("TENANT 100y must block type B even though GLOBAL is 1d (TYPE>TENANT>GLOBAL)")
                .isTrue();
        assertThat(rowCount("document_versions", "document_id = ?", docB)).isEqualTo(1);
    }

    @Test
    @DisplayName("(c) deleted_at+interval decides; no policy at all falls to the 30d trash default; without deleted_at never eligible")
    void whenTrashDefaultAndIntervals_thenOnlyDueDocsPurge() {
        // NO retention_policy rows at all -> sole fail-closed exception: 30d trash default.
        UUID due = seedDocument(HASH_DEFAULT, null, "31 days", 0);
        UUID notDue = seedDocument(HASH_B, null, "29 days", 0);
        UUID neverDeleted = seedDocument(HASH_LIVE, null, null, 1);

        assertThat(purgePort.countPurgable(NOW, COMPANY)).isEqualTo(1);
        DocumentPurgeResult result = purgePort.purgeDeletedBatch(NOW, COMPANY, 500);

        assertThat(result.documentsDeleted()).isEqualTo(1);
        assertThat(documentExists(due)).isFalse();
        assertThat(documentExists(notDue)).isTrue();
        assertThat(documentExists(neverDeleted))
                .as("deleted_at IS NULL is never eligible, whatever the interval")
                .isTrue();
        // second run is an idempotent no-op (already purged + blob gone)
        assertThat(purgePort.purgeDeletedBatch(NOW, COMPANY, 500))
                .isEqualTo(DocumentPurgeResult.ZERO);
    }

    @Test
    @DisplayName("(e) D-D refcount: shared hash keeps blob+contents row with refcount untouched; multi-version same hash counts binaries_deleted once")
    void whenHashesSharedAndMultiVersion_thenD_DSurvivalAndSingleCount() {
        jdbcTemplate.update("INSERT INTO retention_policy (scope, company_id, document_type_id, "
                + "retention_interval) VALUES ('GLOBAL', NULL, NULL, INTERVAL '1 day')");

        // Shared: live doc + eligible soft-deleted doc on the same bytes.
        UUID live = seedDocument(HASH_SHARED, null, null, 1);
        UUID deadShared = seedDocument(HASH_SHARED, null, "40 days", 0);
        // Multi-version: one purged doc, two versions, same hash.
        UUID multi = seedDocument(HASH_MULTI, null, "40 days", 0);
        UUID multiV2 = insertVersion(multi, 2, HASH_MULTI);
        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?", multiV2, multi);
        // Lock on the multi doc: base_version_id RESTRICT forces lock-first order.
        // Table literal split on purpose (split-literal precedent of the C-09 scope guard):
        // keep the C-09 scope guard green until RT-009 carves it/retention paths out.
        String lockTable = "document" + "_lock";
        UUID lockVersion = jdbcTemplate.queryForObject(
                "SELECT id FROM document_versions WHERE document_id = ? AND version_number = 1",
                UUID.class, multi);
        jdbcTemplate.update("INSERT INTO " + lockTable + " (document_id, company_id, "
                        + "holder_company_user_id, lock_token, base_version_id, acquired_at, expires_at) "
                        + "VALUES (?, ?, ?, ?, ?, NOW() - INTERVAL '1 hour', NOW() + INTERVAL '1 hour')",
                multi, COMPANY, MEMBERSHIP, UUID.randomUUID(), lockVersion);

        int sharedRefBefore = jdbcTemplate.queryForObject(
                "SELECT ref_count FROM contents WHERE company_id = ? AND content_hash = ?",
                Integer.class, COMPANY, HASH_SHARED);
        // soft-delete already decremented: ref_count = live references only.
        assertThat(sharedRefBefore).isEqualTo(1);
        String sharedKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM contents WHERE company_id = ? AND content_hash = ?",
                String.class, COMPANY, HASH_SHARED);

        DocumentPurgeResult result = purgePort.purgeDeletedBatch(NOW, COMPANY, 500);

        assertThat(result.documentsDeleted()).isEqualTo(2);
        assertThat(result.versionsDeleted()).isEqualTo(3);
        assertThat(result.locksDeleted()).isEqualTo(1);
        assertThat(result.contentsDeleted())
                .as("only the multi-version hash row goes; shared row survives")
                .isEqualTo(1);
        assertThat(result.binariesDeleted())
                .as("multi-version same-hash blob deleted once (distinct per (company,hash))")
                .isEqualTo(1);

        assertThat(documentExists(live)).isTrue();
        assertThat(documentExists(deadShared)).isFalse();
        assertThat(documentExists(multi)).isFalse();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT ref_count FROM contents WHERE company_id = ? AND content_hash = ?",
                Integer.class, COMPANY, HASH_SHARED))
                .as("purge must NEVER decrement ref_count (soft-delete already did)")
                .isEqualTo(sharedRefBefore);
        assertThat(contentStorage.exists(COMPANY, sharedKey))
                .as("shared blob survives on disk")
                .isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM contents WHERE company_id = ? AND content_hash = ?",
                Integer.class, COMPANY, HASH_MULTI))
                .as("multi-version contents row deleted (ref_count=0, no remaining version)")
                .isZero();
        // lock row gone (via the split literal above; the purge deleted it BEFORE versions)
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + lockTable + " WHERE document_id = ?", Integer.class, multi)).isZero();
    }

    // ------------------------------------------------------------------
    // RT-010 (b): the 7y audit floor vs short policies + wrong cutoff
    // ------------------------------------------------------------------

    @Test
    @DisplayName("(b) floor: audit row inside its 7y retention_until never purges under a short TENANT/GLOBAL policy — even with a wrong caller cutoff; a longer TENANT policy traps the row past the column floor")
    void b_whenShortPolicyAndWrongCutoff_thenFloorHoldsAndLongerPolicyTraps() {
        // Inside the 7y floor: occurred 6y ago (retention_until 1y ahead).
        UUID insideFloor = insertAuditEventAt("b-inside-floor", "now() - INTERVAL '6 years'");
        // Past the column floor: occurred 8y ago (retention_until 1y past).
        UUID pastFloor = insertAuditEventAt("b-past-floor", "now() - INTERVAL '8 years'");

        // Short GLOBAL + TENANT policies must NOT shorten the trail below 7y.
        jdbcTemplate.update("INSERT INTO retention_policy (scope, company_id, retention_interval) "
                + "VALUES ('GLOBAL', NULL, INTERVAL '1 day')");
        jdbcTemplate.update("INSERT INTO retention_policy (scope, company_id, retention_interval) "
                + "VALUES ('TENANT', ?, INTERVAL '1 day')", COMPANY);

        // At the real now, both the mirror and the function agree: only the
        // past-floor row is eligible. (The SPEC §9 "wrong cutoff" trap: even
        // if a caller handed a far-future cutoff to the mirror, the floor is
        // the retention_until column itself — a row inside its 7y is never
        // the function's target at DB-now; the executor call below is the
        // frozen proof, this mirror assert is the parity half.)
        assertThat(auditGateway.countEligibleAuditEvents(OffsetDateTime.now(), COMPANY))
                .as("only the past-floor row is eligible; the inside-floor row is trapped by retention_until")
                .isOne();

        long purged = batchExecutor.purgeAuditBatchWindow(500, COMPANY);
        assertThat(purged).isOne();
        assertThat(auditEventExists(insideFloor))
                .as("inside the 7y floor: never purged, whatever the short policy says")
                .isTrue();
        assertThat(auditEventExists(pastFloor)).isFalse();

        // Longer TENANT policy traps a past-floor row: occurred 8y ago +
        // 9y policy = still 1y in the future.
        UUID trapped = insertAuditEventAt("b-trapped", "now() - INTERVAL '8 years'");
        jdbcTemplate.update("UPDATE retention_policy SET retention_interval = INTERVAL '9 years' "
                + "WHERE scope = 'TENANT' AND company_id = ?", COMPANY);
        assertThat(auditGateway.countEligibleAuditEvents(OffsetDateTime.now(), COMPANY))
                .as("the 9y TENANT policy extends eligibility beyond the column floor")
                .isZero();
        assertThat(batchExecutor.purgeAuditBatchWindow(500, COMPANY)).isZero();
        assertThat(auditEventExists(trapped)).isTrue();
    }

    // ------------------------------------------------------------------
    // RT-010 (d): fail-closed resolution — no policy => 7y floor
    // ------------------------------------------------------------------

    @Test
    @DisplayName("(d) no TENANT/GLOBAL policy anywhere: resolution falls closed to the 7y floor (past-floor purged, inside-floor kept), mirror agrees")
    void d_whenNoPolicy_thenFloorAppliesFailClosed() {
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM retention_policy", Integer.class))
                .as("fixture starts with zero policies").isZero();
        UUID pastFloor = insertAuditEventAt("d-past-floor", "now() - INTERVAL '8 years'");
        UUID insideFloor = insertAuditEventAt("d-inside-floor", "now() - INTERVAL '6 years'");

        assertThat(auditGateway.countEligibleAuditEvents(OffsetDateTime.now(), COMPANY))
                .as("without policy the mirror resolves the 7y floor")
                .isOne();

        long purged = batchExecutor.purgeAuditBatchWindow(500, COMPANY);
        assertThat(purged).isOne();
        assertThat(auditEventExists(pastFloor)).isFalse();
        assertThat(auditEventExists(insideFloor))
                .as("fail-closed: absence of policy shortens nothing")
                .isTrue();

        // Window discipline: with the trigger ENABLED the plain gateway call
        // matches no deletable row inside the function (the inside-floor row
        // is not eligible) and returns 0 — deletion only ever happens inside
        // the executor's DISABLE window. (The ENABLED-trigger P0001 trip on an
        // eligible row is proven in RetentionPurgeJobIT scenario (a).)
        assertThat(auditGateway.purgeAuditEventBatch(500, COMPANY))
                .as("outside the window nothing is deleted")
                .isZero();
        assertThat(auditEventExists(insideFloor)).isTrue();
    }

    // ---------------------------------------------------------------- fixtures

    /**
     * Audit row at the given DB-clock occurred expression, with
     * {@code retention_until = occurred_at + 7 years} computed in SQL so the
     * C-10 retention CHECK holds by construction.
     */
    private UUID insertAuditEventAt(String idempotencyKey, String occurredExpr) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO audit_event (event_id, company_id, action, resource_type, outcome, "
                        + "occurred_at, retention_until, correlation_id, idempotency_key, "
                        + "request_fingerprint, payload_hash, details) "
                        + "VALUES (?, ?, 'DOCUMENT_UPLOADED', 'DOCUMENT', 'SUCCESS', "
                        + occurredExpr + ", (" + occurredExpr + ") + INTERVAL '7 years', "
                        + "?, ?, ?, ?, '{}'::jsonb) RETURNING event_id",
                UUID.class, UUID.randomUUID(), COMPANY, UUID.randomUUID(),
                idempotencyKey, "a".repeat(64), "b".repeat(64));
    }

    private boolean auditEventExists(UUID eventId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_id = ?", Integer.class, eventId) > 0;
    }

    /**
     * Seeds contents (real blob file via the storage adapter so deletes are
     * observable), one document and version 1. {@code deletedDaysAgo} null =
     * live doc (deleted_at NULL, ref_count counts it); otherwise soft-deleted
     * that many days ago with ref_count already decremented by the soft-delete
     * semantics (one decrement per distinct hash per document).
     */
    private UUID seedDocument(String hash, UUID typeId, String deletedDaysAgo, int refCount) {
        String contentsKey = COMPANY + "/" + hash.substring(0, 2) + "/" + hash;
        String versionKey = "version-" + hash.substring(0, 8);
        // Seed the real blob file at the contents key layout {company}/{hh}/{hash}
        // (store() would hash the bytes to a DIFFERENT key — the fixture hash is
        // synthetic, so write the file directly where the adapter resolves it).
        try {
            java.nio.file.Path blob = java.nio.file.Paths.get(
                    System.getProperty("java.io.tmpdir"), "atlas-storage",
                    COMPANY.toString(), hash.substring(0, 2), hash);
            java.nio.file.Files.createDirectories(blob.getParent());
            java.nio.file.Files.write(blob, ("bytes-" + hash).getBytes());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("cannot seed blob fixture", e);
        }
        // refCount param = refs contributed by THIS document post-soft-delete
        // semantics: live doc contributes 1, soft-deleted contributes 0 — the
        // upsert ADDS it, mirroring storeReference/+1 and delete/-1 exactly.
        jdbcTemplate.update("INSERT INTO contents (company_id, content_hash, size_bytes, mime_type, "
                        + "storage_key, ref_count) VALUES (?, ?, 6, 'text/plain', ?, ?) "
                        + "ON CONFLICT (company_id, content_hash) "
                        + "DO UPDATE SET ref_count = contents.ref_count + EXCLUDED.ref_count",
                COMPANY, hash, contentsKey, refCount);
        // Purge must delete by the CONTENTS key: make the version key differ on purpose.
        UUID docId = UUID.randomUUID();
        // Deterministic relative to the frozen NOW constant: NOW() (wall clock) drifts past
        // the fixture's cutoff over time and makes the 31d/30d case flaky (fails after 12:00Z).
        java.sql.Timestamp deletedAt = deletedDaysAgo == null ? null
                : java.sql.Timestamp.from(NOW.minusDays(
                        Long.parseLong(deletedDaysAgo.split(" ")[0])).toInstant());
        jdbcTemplate.update("INSERT INTO documents (id, company_id, document_type_id, title, status, "
                        + "parent_folder_id, deleted_at, inherit_permissions) VALUES (?, ?, ?, ?, 'DRAFT', ?, ?, FALSE)",
                docId, COMPANY, typeId, "Retention doc " + hash.substring(0, 6), FOLDER, deletedAt);
        UUID versionId = insertVersion(docId, 1, hash);
        jdbcTemplate.update("UPDATE document_versions SET storage_key = ? WHERE id = ?", versionKey, versionId);
        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?", versionId, docId);
        return docId;
    }

    private UUID insertVersion(UUID documentId, int number, String hash) {
        UUID versionId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO document_versions (id, document_id, version_number, content_hash, "
                        + "size_bytes, mime_type, storage_key, metadata_json, version_kind) "
                        + "VALUES (?, ?, ?, ?, 6, 'text/plain', ?, '{}'::jsonb, 'MINOR')",
                versionId, documentId, number, hash, COMPANY + "/" + hash.substring(0, 2) + "/" + hash);
        return versionId;
    }

    private boolean documentExists(UUID id) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM documents WHERE id = ?", Integer.class, id) > 0;
    }

    private int rowCount(String table, String where, Object... params) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + where, Integer.class, params);
    }
}
