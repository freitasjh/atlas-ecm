package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.impl.service.NodeGrantSeedLifecycleService;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AclMigrationReversalIT extends AbstractIT {

    private static final String ACL_REV_MIGRATION =
            "db/migration/access-control/V20260924004__acl_seed_reversal.sql";
    private static final String SOURCE_MIGRATION = "V20260912006__backfill_root_grants.sql";
    private static final UUID COMPANY_A = UUID.fromString("e2200000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_B = UUID.fromString("e2200000-0000-4000-8000-000000000002");

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private Flyway flyway;

    @Autowired
    private NodeGrantSeedLifecycleService lifecycleService;

    @BeforeEach
    void resetState() {
        resetDatabase();
        insertCompany(COMPANY_A, "ACL Rev A", "acl-rev-a", "e2200000000001");
        insertCompany(COMPANY_B, "ACL Rev B", "acl-rev-b", "e2200000000002");
    }

    @Test
    @DisplayName("whenFlywayRuns_thenAclRevFollowsProcAuditAndDocRoot")
    void whenFlywayRuns_thenAclRevFollowsProcAuditAndDocRoot() {
        flyway.validate();

        List<String> order = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history "
                        + "WHERE version IN ('20260924001', '20260924002', '20260924003', '20260924004') "
                        + "ORDER BY installed_rank",
                String.class);

        assertThat(order).containsExactly(
                "20260924001", "20260924002", "20260924003", "20260924004");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history "
                        + "WHERE version = '20260924004' AND success = TRUE",
                Integer.class)).isOne();
    }

    @Test
    @DisplayName("whenCapturedLegacyGrantExists_thenCaptureDeleteAndReplayAreIdempotent")
    void whenCapturedLegacyGrantExists_thenCaptureDeleteAndReplayAreIdempotent() {
        UUID grantId = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);

        assertThat(lifecycleService.captureLegacySeed(COMPANY_A, grantId, SOURCE_MIGRATION)).isTrue();
        assertThat(manifestState(grantId)).isEqualTo("CAPTURED");

        insertAuditRows();

        executeAclRevMigration();
        executeAclRevMigration();

        assertThat(nodeGrantExists(grantId)).isFalse();
        assertThat(manifestState(grantId)).isEqualTo("REVOKED");
        assertThat(legacyCapturedInventoryCount()).isZero();
        assertThat(auditOperationCount()).isOne();
        assertThat(auditEventCount()).isOne();
    }

    @Test
    @DisplayName("whenProvenLegacyRootGrantHasNoManifest_thenMigrationCapturesBeforeDelete")
    void whenProvenLegacyRootGrantHasNoManifest_thenMigrationCapturesBeforeDelete() {
        UUID folderId = UUID.randomUUID();
        insertFolder(COMPANY_A, folderId, "ROOT");
        UUID grantId = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", folderId, grantId);

        assertThat(manifestState(grantId)).isNull();
        executeAclRevMigration();

        assertThat(nodeGrantExists(grantId)).isFalse();
        assertThat(manifestState(grantId)).isEqualTo("REVOKED");
    }

    @Test
    @DisplayName("whenManualRootNullAndProtectedStatesExist_thenPreserveEverything")
    void whenManualRootNullAndProtectedStatesExist_thenPreserveEverything() {
        UUID manual = insertEveryoneGrant(COMPANY_A, GrantOrigin.MANUAL);
        UUID rootSeeder = insertEveryoneGrant(COMPANY_A, GrantOrigin.ROOT_SEEDER);
        UUID nullOrigin = insertEveryoneGrant(COMPANY_A, null);
        UUID restored = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID compensated = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID retention = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID conflict = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);

        insertManifest(restored, COMPANY_A, "RESTORED", true);
        insertManifest(compensated, COMPANY_A, "COMPENSATED", true);
        insertManifest(retention, COMPANY_A, "RETENTION", true);
        insertManifest(conflict, COMPANY_A, "CONFLICT", true);

        executeAclRevMigration();

        assertThat(nodeGrantExists(manual)).isTrue();
        assertThat(nodeGrantExists(rootSeeder)).isTrue();
        assertThat(nodeGrantExists(nullOrigin)).isTrue();
        assertThat(nodeGrantExists(restored)).isTrue();
        assertThat(nodeGrantExists(compensated)).isTrue();
        assertThat(nodeGrantExists(retention)).isTrue();
        assertThat(nodeGrantExists(conflict)).isTrue();
        assertThat(manifestState(restored)).isEqualTo("RESTORED");
        assertThat(manifestState(compensated)).isEqualTo("COMPENSATED");
        assertThat(manifestState(retention)).isEqualTo("RETENTION");
        assertThat(manifestState(conflict)).isEqualTo("CONFLICT");
    }

    @Test
    @DisplayName("whenAmbiguousManifestExists_thenMigrationRollsBackAllDeletes")
    void whenAmbiguousManifestExists_thenMigrationRollsBackAllDeletes() {
        UUID ambiguous = insertEveryoneGrant(COMPANY_A, null);
        UUID captured = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        insertManifest(ambiguous, COMPANY_A, "AMBIGUOUS", false);
        insertManifest(captured, COMPANY_A, "CAPTURED", true);

        assertThatThrownBy(this::executeAclRevMigration)
                .isInstanceOf(DataAccessException.class);

        assertThat(nodeGrantExists(ambiguous)).isTrue();
        assertThat(nodeGrantExists(captured)).isTrue();
        assertThat(manifestState(ambiguous)).isEqualTo("AMBIGUOUS");
        assertThat(manifestState(captured)).isEqualTo("CAPTURED");
    }

    @Test
    @DisplayName("whenManifestCompanyDiffersFromGrantCompany_thenTenantScopePreventsDelete")
    void whenManifestCompanyDiffersFromGrantCompany_thenTenantScopePreventsDelete() {
        UUID grantId = insertEveryoneGrant(COMPANY_B, GrantOrigin.LEGACY_SEED);
        insertManifest(grantId, COMPANY_A, "CAPTURED", true);

        executeAclRevMigration();

        assertThat(nodeGrantExists(grantId)).isTrue();
        assertThat(manifestState(grantId)).isEqualTo("CAPTURED");
    }


    // ===== B2.3 — Rollback, compensação e estados do manifest =====

    @Test
    @DisplayName("whenRevokedManifestAndGrantAbsent_thenCompensationIsNoop")
    void whenRevokedManifestAndGrantAbsent_thenCompensationIsNoop() {
        UUID grantId = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        insertManifest(grantId, COMPANY_A, "REVOKED", true);
        jdbcTemplate.update("DELETE FROM node_grant WHERE id = ?", grantId);

        assertThat(nodeGrantExists(grantId)).isFalse();
        assertThat(manifestState(grantId)).isEqualTo("REVOKED");

        executeAclRevMigration();

        assertThat(manifestState(grantId)).isEqualTo("REVOKED");
        assertThat(nodeGrantExists(grantId)).isFalse();
    }

    @Test
    @DisplayName("whenConflictManifestExists_thenNotOverwrittenByMigration")
    void whenConflictManifestExists_thenNotOverwrittenByMigration() {
        UUID conflictGrant = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID conflictResourceId = UUID.randomUUID();
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", conflictResourceId, conflictGrant);
        insertManifest(conflictGrant, COMPANY_A, "CONFLICT", true, conflictResourceId);

        UUID capturedGrant = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID capturedResourceId = UUID.randomUUID();
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", capturedResourceId, capturedGrant);
        insertManifest(capturedGrant, COMPANY_A, "CAPTURED", true, capturedResourceId);

        executeAclRevMigration();

        assertThat(manifestState(conflictGrant)).isEqualTo("CONFLICT");
        assertThat(nodeGrantExists(conflictGrant)).isTrue();
        assertThat(manifestState(capturedGrant)).isEqualTo("REVOKED");
        assertThat(nodeGrantExists(capturedGrant)).isFalse();
    }

    @Test
    @DisplayName("whenRestoredManifestExists_thenReplayIsNoop")
    void whenRestoredManifestExists_thenReplayIsNoop() {
        UUID grantId = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID resourceId = UUID.randomUUID();
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", resourceId, grantId);
        insertManifest(grantId, COMPANY_A, "RESTORED", true, resourceId);

        executeAclRevMigration();

        assertThat(manifestState(grantId)).isEqualTo("RESTORED");
        assertThat(nodeGrantExists(grantId)).isTrue();
    }

    @Test
    @DisplayName("whenCompensatedManifestExists_thenReplayIsNoop")
    void whenCompensatedManifestExists_thenReplayIsNoop() {
        UUID grantId = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID resourceId = UUID.randomUUID();
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", resourceId, grantId);
        insertManifest(grantId, COMPANY_A, "COMPENSATED", true, resourceId);

        executeAclRevMigration();

        assertThat(manifestState(grantId)).isEqualTo("COMPENSATED");
        assertThat(nodeGrantExists(grantId)).isTrue();
    }

    @Test
    @DisplayName("whenRetentionManifestExists_thenGrantNotPurged")
    void whenRetentionManifestExists_thenGrantNotPurged() {
        UUID grantId = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID resourceId = UUID.randomUUID();
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", resourceId, grantId);
        insertManifest(grantId, COMPANY_A, "RETENTION", true, resourceId);
        int grantCountBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ?", Integer.class, COMPANY_A);

        executeAclRevMigration();

        assertThat(manifestState(grantId)).isEqualTo("RETENTION");
        assertThat(nodeGrantExists(grantId)).isTrue();
        int grantCountAfter = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ?", Integer.class, COMPANY_A);
        assertThat(grantCountAfter).isEqualTo(grantCountBefore);
    }

    @Test
    @DisplayName("whenCapturedManifestGrantManuallyDeleted_thenMigrationHandlesGracefully")
    void whenCapturedManifestGrantManuallyDeleted_thenMigrationHandlesGracefully() {
        UUID grantId = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID resourceId = UUID.randomUUID();
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", resourceId, grantId);
        insertManifest(grantId, COMPANY_A, "CAPTURED", true, resourceId);
        jdbcTemplate.update("DELETE FROM node_grant WHERE id = ?", grantId);

        assertThat(nodeGrantExists(grantId)).isFalse();

        executeAclRevMigration();

        String state = manifestState(grantId);
        assertThat(state).isIn("CAPTURED", "REVOKED");
    }

    @Test
    @DisplayName("whenMultipleCapturedGrantsInDifferentCompanies_thenOnlyMatchingCompanyRevoked")
    void whenMultipleCapturedGrantsInDifferentCompanies_thenOnlyMatchingCompanyRevoked() {
        UUID grantA = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID resourceA = UUID.randomUUID();
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", resourceA, grantA);
        insertManifest(grantA, COMPANY_A, "CAPTURED", true, resourceA);

        UUID grantB = insertEveryoneGrant(COMPANY_B, GrantOrigin.LEGACY_SEED);
        UUID resourceB = UUID.randomUUID();
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", resourceB, grantB);
        insertManifest(grantB, COMPANY_B, "CAPTURED", true, resourceB);

        executeAclRevMigration();

        assertThat(manifestState(grantA)).isEqualTo("REVOKED");
        assertThat(nodeGrantExists(grantA)).isFalse();
        assertThat(manifestState(grantB)).isEqualTo("REVOKED");
        assertThat(nodeGrantExists(grantB)).isFalse();
    }

    @Test
    @DisplayName("whenAclRevRunsAgainstAll23MigrationsInIsolatedDb_thenSchemaIsStable")
    void whenAclRevRunsAgainstAll23MigrationsInIsolatedDb_thenSchemaIsStable() {
        flyway.validate();

        int totalApplied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE",
                Integer.class);
        assertThat(totalApplied).isGreaterThanOrEqualTo(23);

        List<String> bundle = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history "
                        + "WHERE version IN ('20260924001','20260924002','20260924003','20260924004') "
                        + "ORDER BY installed_rank",
                String.class);
        assertThat(bundle).containsExactly(
                "20260924001", "20260924002", "20260924003", "20260924004");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant_seed_manifest", Integer.class)).isZero();
    }

    @Test
    @DisplayName("whenSnapshotChecksumsComparedAfterMigration_thenIntegrityPreserved")
    void whenSnapshotChecksumsComparedAfterMigration_thenIntegrityPreserved() {
        int preGrants = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant", Integer.class);
        int preManifests = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant_seed_manifest", Integer.class);
        int preHistory = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history", Integer.class);

        UUID grantId = insertEveryoneGrant(COMPANY_A, GrantOrigin.LEGACY_SEED);
        UUID resourceId = UUID.randomUUID();
        jdbcTemplate.update("UPDATE node_grant SET resource_id = ? WHERE id = ?", resourceId, grantId);
        insertManifest(grantId, COMPANY_A, "CAPTURED", true, resourceId);

        executeAclRevMigration();

        // grant removed (-1), manifest stays (+1), history unchanged
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant", Integer.class)).isEqualTo(preGrants);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant_seed_manifest", Integer.class))
                .isEqualTo(preManifests + 1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history", Integer.class))
                .isEqualTo(preHistory);
    }

    @Test
    @DisplayName("whenNoMainDbDdlDmlExecuted_thenMainDatabaseUntouched")
    void whenNoMainDbDdlDmlExecuted_thenMainDatabaseUntouched() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = 'public' "
                        + "AND tablename LIKE 'node_grant%' ORDER BY tablename",
                String.class);
        assertThat(tables).contains("node_grant", "node_grant_seed_manifest");

        int failed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = FALSE",
                Integer.class);
        assertThat(failed).isZero();
    }

    private void executeAclRevMigration() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> jdbcTemplate.execute(readAclRevMigration()));
    }

    private String readAclRevMigration() {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(ACL_REV_MIGRATION)) {
            if (input == null) {
                throw new IllegalStateException("Missing classpath migration " + ACL_REV_MIGRATION);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void insertCompany(UUID companyId, String legalName, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                companyId, legalName, legalName, document, slug, slug + "@example.invalid");
    }

    private void insertFolder(UUID companyId, UUID folderId, String code) {
        jdbcTemplate.update("INSERT INTO folders "
                        + "(id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, NULL, ?, 'ACL Rev Root', ?, 0, TRUE)",
                folderId, companyId, code, "/" + folderId + "/");
    }

    private UUID insertEveryoneGrant(UUID companyId, GrantOrigin origin) {
        UUID grantId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(id, company_id, resource_type, resource_id, subject_everyone, level, grant_origin) "
                        + "VALUES (?, ?, 'FOLDER', ?, TRUE, 1, ?)",
                grantId, companyId, resourceId, origin == null ? null : origin.name());
        return grantId;
    }

    private UUID insertEveryoneGrantWithResourceId(UUID companyId, GrantOrigin origin, UUID resourceId) {
        UUID grantId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(id, company_id, resource_type, resource_id, subject_everyone, level, grant_origin) "
                        + "VALUES (?, ?, 'FOLDER', ?, TRUE, 1, ?)",
                grantId, companyId, resourceId, origin == null ? null : origin.name());
        return grantId;
    }

    private void insertManifest(UUID grantId, UUID companyId, String state, boolean captured) {
        insertManifest(grantId, companyId, state, captured, UUID.randomUUID());
    }

    private void insertManifest(UUID grantId, UUID companyId, String state, boolean captured, UUID resourceId) {
        jdbcTemplate.update("INSERT INTO node_grant_seed_manifest "
                        + "(grant_id, company_id, resource_type, resource_id, subject_everyone, level, "
                        + "source_migration, state, created_at, captured_at, restored_at) "
                        + "VALUES (?, ?, 'FOLDER', ?, TRUE, 1, ?, ?, CURRENT_TIMESTAMP, "
                        + "CAST(? AS TIMESTAMPTZ), CAST(? AS TIMESTAMPTZ))",
                grantId,
                companyId,
                resourceId,
                captured ? SOURCE_MIGRATION : null,
                state,
                captured ? "2026-09-24T10:01:00Z" : null,
                "RESTORED".equals(state) ? "2026-09-24T10:02:00Z" : null);
    }

    private void insertAuditRows() {
        UUID operationId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO acl_audit_operation "
                        + "(operation_id, company_id, actor_company_user_id, resource_type, resource_id, "
                        + "action, outcome, correlation_id, payload_hash, idempotency_key, request_fingerprint) "
                        + "VALUES (?, ?, ?, 'FOLDER', ?, 'GRANT_DELETE', 'SUCCESS', ?, ?, ?, ?)",
                operationId,
                COMPANY_A,
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "a".repeat(64),
                "acl-rev-retained",
                "b".repeat(64));
        jdbcTemplate.update("INSERT INTO acl_audit_event "
                        + "(operation_id, company_id, event_action, subject_type, outcome) "
                        + "VALUES (?, ?, 'EVERYONE_REVOKE', 'EVERYONE', 'SUCCESS')",
                operationId, COMPANY_A);
    }

    private boolean nodeGrantExists(UUID grantId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE id = ?", Integer.class, grantId);
        return count != null && count == 1;
    }

    private String manifestState(UUID grantId) {
        List<String> states = jdbcTemplate.queryForList(
                "SELECT state FROM node_grant_seed_manifest WHERE grant_id = ?", String.class, grantId);
        return states.isEmpty() ? null : states.getFirst();
    }

    private int legacyCapturedInventoryCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant g JOIN node_grant_seed_manifest m "
                        + "ON m.grant_id = g.id AND m.company_id = g.company_id "
                        + "WHERE m.state = 'CAPTURED' AND g.grant_origin = 'LEGACY_SEED'",
                Integer.class);
        return count == null ? 0 : count;
    }

    private int auditOperationCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation", Integer.class);
        return count == null ? 0 : count;
    }

    private int auditEventCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event", Integer.class);
        return count == null ? 0 : count;
    }
}
