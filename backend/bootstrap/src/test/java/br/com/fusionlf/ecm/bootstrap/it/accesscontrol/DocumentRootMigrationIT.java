package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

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

class DocumentRootMigrationIT extends AbstractIT {

    private static final String DOC_ROOT_MIGRATION =
            "db/migration/document/V20260924003__normalize_doc_roots.sql";
    private static final UUID COMPANY_A = UUID.fromString("d2000000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_B = UUID.fromString("d2000000-0000-4000-8000-000000000002");
    private static final UUID USER_A = UUID.fromString("d2000000-0000-4000-8000-000000000011");
    private static final UUID USER_B = UUID.fromString("d2000000-0000-4000-8000-000000000012");
    private static final UUID USER_C = UUID.fromString("d2000000-0000-4000-8000-000000000013");
    private static final UUID USER_D = UUID.fromString("d2000000-0000-4000-8000-000000000014");
    private static final UUID MEMBERSHIP_A = UUID.fromString("d2000000-0000-4000-8000-000000000021");
    private static final UUID MEMBERSHIP_B = UUID.fromString("d2000000-0000-4000-8000-000000000022");
    private static final UUID MEMBERSHIP_C = UUID.fromString("d2000000-0000-4000-8000-000000000023");
    private static final UUID MEMBERSHIP_D = UUID.fromString("d2000000-0000-4000-8000-000000000024");
    private static final UUID ROOT_A = UUID.fromString("d2000000-0000-4000-8000-000000000031");
    private static final UUID ROOT_B = UUID.fromString("d2000000-0000-4000-8000-000000000032");
    private static final UUID COMMON_A = UUID.fromString("d2000000-0000-4000-8000-000000000041");
    private static final UUID DOCUMENT_A = UUID.fromString("d2000000-0000-4000-8000-000000000051");

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private Flyway flyway;

    @BeforeEach
    void resetState() {
        resetDatabase();
    }

    @Test
    @DisplayName("whenFlywayValidatesAndDocRootReplays_thenOrderAndIdempotencyAreStable")
    void whenFlywayValidatesAndDocRootReplays_thenOrderAndIdempotencyAreStable() {
        flyway.validate();

        List<String> appliedOrder = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history "
                        + "WHERE version IN ('20260924001', '20260924002', '20260924003') "
                        + "ORDER BY installed_rank",
                String.class);
        assertThat(appliedOrder)
                .containsExactly("20260924001", "20260924002", "20260924003");
        assertThat(flywayHistoryCount()).isOne();

        executeDocRootMigration();
        executeDocRootMigration();
        flyway.validate();

        assertThat(flywayHistoryCount()).isOne();
    }

    @Test
    @DisplayName("whenRootsHaveManage_thenOnlyRootsCloseAndGrantsRemain")
    void whenRootsHaveManage_thenOnlyRootsCloseAndGrantsRemain() {
        insertCompany(COMPANY_A, "Doc Root A", "doc-root-a", "d2000000000001");
        insertCompany(COMPANY_B, "Doc Root B", "doc-root-b", "d2000000000007");
        insertUser(USER_A, "doc-root-a-admin@example.invalid");
        insertUser(USER_B, "doc-root-a-reviewer@example.invalid");
        insertUser(USER_C, "doc-root-a-observer@example.invalid");
        insertUser(USER_D, "doc-root-b-admin@example.invalid");
        insertActiveMembership(COMPANY_A, USER_A, MEMBERSHIP_A);
        insertActiveMembership(COMPANY_A, USER_B, MEMBERSHIP_B);
        insertActiveMembership(COMPANY_A, USER_C, MEMBERSHIP_C);
        insertActiveMembership(COMPANY_B, USER_D, MEMBERSHIP_D);
        insertFolder(COMPANY_A, ROOT_A, null, "ROOT", true);
        insertFolder(COMPANY_A, COMMON_A, ROOT_A, "CUSTOM", true);
        insertFolder(COMPANY_B, ROOT_B, null, "ROOT", true);
        insertDocument(COMPANY_A, DOCUMENT_A);

        UUID manageGrant = insertGrant(COMPANY_A, ROOT_A, MEMBERSHIP_A, 4, "ROOT_SEEDER");
        UUID secondManageGrant = insertGrant(COMPANY_B, ROOT_B, MEMBERSHIP_D, 4, "ROOT_SEEDER");
        UUID manualGrant = insertGrant(COMPANY_A, ROOT_A, MEMBERSHIP_B, 2, "MANUAL");
        UUID ambiguousGrant = insertGrant(COMPANY_A, ROOT_A, MEMBERSHIP_C, 1, null);

        executeDocRootMigration();

        assertThat(inheritPermissions(ROOT_A)).isFalse();
        assertThat(inheritPermissions(ROOT_B)).isFalse();
        assertThat(inheritPermissions(COMMON_A)).isTrue();
        assertThat(documentInheritance(DOCUMENT_A)).isTrue();
        assertGrantPreserved(manageGrant, "ROOT_SEEDER");
        assertGrantPreserved(secondManageGrant, "ROOT_SEEDER");
        assertGrantPreserved(manualGrant, "MANUAL");
        assertGrantPreserved(ambiguousGrant, null);
        assertThat(grantCount(COMPANY_A)).isEqualTo(3);
        assertThat(grantCount(COMPANY_B)).isOne();
        assertThat(everyoneGrantCount(COMPANY_A)).isZero();
        assertThat(manifestCount(COMPANY_A)).isZero();
    }

    @Test
    @DisplayName("whenAnyRootHasNoManage_thenWholeMigrationRollsBack")
    void whenAnyRootHasNoManage_thenWholeMigrationRollsBack() {
        insertCompany(COMPANY_A, "Doc Root Managed", "doc-root-managed", "d2000000000002");
        insertCompany(COMPANY_B, "Doc Root Missing", "doc-root-missing", "d2000000000003");
        insertUser(USER_A, "doc-root-managed-admin@example.invalid");
        insertActiveMembership(COMPANY_A, USER_A, MEMBERSHIP_A);
        insertFolder(COMPANY_A, ROOT_A, null, "ROOT", true);
        insertFolder(COMPANY_B, ROOT_B, null, "ROOT", true);
        insertGrant(COMPANY_A, ROOT_A, MEMBERSHIP_A, 4, "ROOT_SEEDER");

        assertThatThrownBy(this::executeDocRootMigration)
                .isInstanceOf(DataAccessException.class);

        assertThat(inheritPermissions(ROOT_A)).isTrue();
        assertThat(inheritPermissions(ROOT_B)).isTrue();
        assertGrantPreserved(querySingleGrant(COMPANY_A), "ROOT_SEEDER");
    }

    @Test
    @DisplayName("whenRootManageComesFromOtherCompany_thenMigrationBlocksBeforeClosing")
    void whenRootManageComesFromOtherCompany_thenMigrationBlocksBeforeClosing() {
        insertCompany(COMPANY_A, "Doc Root Grantor", "doc-root-grantor", "d2000000000004");
        insertCompany(COMPANY_B, "Doc Root Target", "doc-root-target", "d2000000000005");
        insertUser(USER_A, "doc-root-grantor-admin@example.invalid");
        insertActiveMembership(COMPANY_A, USER_A, MEMBERSHIP_A);
        insertFolder(COMPANY_B, ROOT_B, null, "ROOT", true);
        UUID crossCompanyGrant = insertGrant(COMPANY_B, ROOT_B, MEMBERSHIP_A, 4, "MANUAL");

        assertThatThrownBy(this::executeDocRootMigration)
                .isInstanceOf(DataAccessException.class);

        assertThat(inheritPermissions(ROOT_B)).isTrue();
        assertGrantPreserved(crossCompanyGrant, "MANUAL");
    }

    @Test
    @DisplayName("whenRootHasAmbiguousManifest_thenMigrationBlocksWithoutDeletingEvidence")
    void whenRootHasAmbiguousManifest_thenMigrationBlocksWithoutDeletingEvidence() {
        insertCompany(COMPANY_A, "Doc Root Ambiguous", "doc-root-ambiguous", "d2000000000006");
        insertUser(USER_A, "doc-root-ambiguous-admin@example.invalid");
        insertActiveMembership(COMPANY_A, USER_A, MEMBERSHIP_A);
        insertFolder(COMPANY_A, ROOT_A, null, "ROOT", true);
        UUID manageGrant = insertGrant(COMPANY_A, ROOT_A, MEMBERSHIP_A, 4, "ROOT_SEEDER");
        UUID manifestGrant = insertAmbiguousManifest(COMPANY_A, ROOT_A);

        assertThatThrownBy(this::executeDocRootMigration)
                .isInstanceOf(DataAccessException.class);

        assertThat(inheritPermissions(ROOT_A)).isTrue();
        assertGrantPreserved(manageGrant, "ROOT_SEEDER");
        assertThat(manifestCount(COMPANY_A)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT grant_id FROM node_grant_seed_manifest WHERE company_id = ?",
                UUID.class, COMPANY_A)).isEqualTo(manifestGrant);
    }

    private void executeDocRootMigration() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> jdbcTemplate.execute(readDocRootMigration()));
    }

    private String readDocRootMigration() {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(DOC_ROOT_MIGRATION)) {
            if (input == null) {
                throw new IllegalStateException("Missing classpath migration " + DOC_ROOT_MIGRATION);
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

    private void insertUser(UUID userId, String email) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, email, "Doc Root User");
    }

    private void insertActiveMembership(UUID companyId, UUID userId, UUID membershipId) {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')",
                membershipId, companyId, userId);
    }

    private void insertFolder(UUID companyId, UUID folderId, UUID parentId, String code, boolean inherit) {
        int depth = parentId == null ? 0 : 1;
        jdbcTemplate.update("INSERT INTO folders "
                        + "(id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                folderId, companyId, parentId, code, "Doc Root Folder", "/" + folderId + "/", depth, inherit);
    }

    private void insertDocument(UUID companyId, UUID documentId) {
        jdbcTemplate.update("INSERT INTO documents "
                        + "(id, company_id, parent_folder_id, title, status, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'Untouched document', 'DRAFT', TRUE)",
                documentId, companyId, COMMON_A);
    }

    private UUID insertGrant(UUID companyId, UUID rootId, UUID membershipId, int level, String origin) {
        UUID grantId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(id, company_id, resource_type, resource_id, subject_user_id, level, grant_origin) "
                        + "VALUES (?, ?, 'FOLDER', ?, ?, ?, ?)",
                grantId, companyId, rootId, membershipId, level, origin);
        return grantId;
    }

    private UUID insertAmbiguousManifest(UUID companyId, UUID rootId) {
        UUID manifestGrant = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO node_grant_seed_manifest "
                        + "(grant_id, company_id, resource_type, resource_id, subject_everyone, level, state) "
                        + "VALUES (?, ?, 'FOLDER', ?, TRUE, 1, 'AMBIGUOUS')",
                manifestGrant, companyId, rootId);
        return manifestGrant;
    }

    private boolean inheritPermissions(UUID folderId) {
        Boolean value = jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, folderId);
        return Boolean.TRUE.equals(value);
    }

    private boolean documentInheritance(UUID documentId) {
        Boolean value = jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM documents WHERE id = ?", Boolean.class, documentId);
        return Boolean.TRUE.equals(value);
    }

    private void assertGrantPreserved(UUID grantId, String origin) {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE id = ?", Integer.class, grantId)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT grant_origin FROM node_grant WHERE id = ?", String.class, grantId))
                .isEqualTo(origin);
    }

    private UUID querySingleGrant(UUID companyId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM node_grant WHERE company_id = ?", UUID.class, companyId);
    }

    private int grantCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ?", Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private int everyoneGrantCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = TRUE",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private int manifestCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant_seed_manifest WHERE company_id = ?",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private int flywayHistoryCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20260924003' AND success = TRUE",
                Integer.class);
        return count == null ? 0 : count;
    }
}
