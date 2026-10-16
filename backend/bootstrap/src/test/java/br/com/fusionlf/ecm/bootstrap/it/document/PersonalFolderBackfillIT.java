package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BE-14 (M3, ADR-022 rev.3 / RF-08) — the backfill of "Meus Documentos" for pre-existing ACTIVE
 * memberships.
 *
 * <p>Replays the real migration script on a dirty database: a membership that existed before the
 * feature must gain one personal folder and its owner grant, the replay must be a no-op, and a
 * membership whose tenant has no root must abort the migration naming the company.</p>
 */
class PersonalFolderBackfillIT extends AbstractIT {

    private static final String MIGRATION =
            "db/migration/document/V20261014003__personal_folders_backfill.sql";

    private static final UUID COMPANY_ID = UUID.fromString("b0000000-0000-4000-8000-000000007001");
    private static final UUID ROOT_ID = UUID.fromString("b0000000-0000-4000-8000-000000007002");
    private static final UUID MEMBERSHIP_ID = UUID.fromString("b0000000-0000-4000-8000-000000007003");
    private static final UUID USER_ID = UUID.fromString("b0000000-0000-4000-8000-000000007004");

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void resetState() {
        resetDatabase();
    }

    @Test
    @DisplayName("TC-01: whenAnActiveMembershipHasNoPersonalFolder_thenTheBackfillCreatesOneWithTheOwnerGrant")
    void whenAnActiveMembershipHasNoPersonalFolder_thenTheBackfillCreatesOneWithTheOwnerGrant() {
        seedCompany(COMPANY_ID, "backfill-tenant", "50000000000021");
        seedRoot(COMPANY_ID, ROOT_ID);
        seedActiveMembership(COMPANY_ID, USER_ID, MEMBERSHIP_ID);

        executeMigration();

        UUID folderId = jdbcTemplate.queryForObject(
                "SELECT id FROM folders WHERE company_id = ? AND owner_company_user_id = ?",
                UUID.class, COMPANY_ID, MEMBERSHIP_ID);
        assertThat(jdbcTemplate.queryForObject("SELECT parent_id FROM folders WHERE id = ?",
                UUID.class, folderId)).isEqualTo(ROOT_ID);
        assertThat(jdbcTemplate.queryForObject("SELECT inherit_permissions FROM folders WHERE id = ?",
                Boolean.class, folderId)).isFalse();
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM folders WHERE id = ?", String.class, folderId))
                .isEqualTo("Meus Documentos \u00b7 " + MEMBERSHIP_ID);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT grant_origin FROM node_grant WHERE company_id = ? AND resource_id = ? "
                        + "AND subject_user_id = ? AND level = 4",
                String.class, COMPANY_ID, folderId, MEMBERSHIP_ID)).isNull();
    }

    @Test
    @DisplayName("TC-02: whenTheBackfillIsReplayed_thenItIsIdempotent")
    void whenTheBackfillIsReplayed_thenItIsIdempotent() {
        seedCompany(COMPANY_ID, "backfill-replay", "50000000000022");
        seedRoot(COMPANY_ID, ROOT_ID);
        seedActiveMembership(COMPANY_ID, USER_ID, MEMBERSHIP_ID);

        executeMigration();
        long folders = personalFolderCount();
        long grants = grantCount();

        executeMigration();
        executeMigration();

        assertThat(personalFolderCount()).isEqualTo(folders);
        assertThat(grantCount()).isEqualTo(grants);
    }

    @Test
    @DisplayName("TC-03: whenTheTenantHasNoRoot_thenTheBackfillFailsClosedNamingTheCompany")
    void whenTheTenantHasNoRoot_thenTheBackfillFailsClosed() {
        seedCompany(COMPANY_ID, "backfill-rootless", "50000000000023");
        seedActiveMembership(COMPANY_ID, USER_ID, MEMBERSHIP_ID);

        assertThatThrownBy(this::executeMigration)
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("PERSONAL_FOLDER_BACKFILL_FAILED")
                .hasMessageContaining("backfill-rootless");
    }

    private long personalFolderCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE owner_company_user_id IS NOT NULL", Long.class);
        return count == null ? 0L : count;
    }

    private long grantCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE grant_origin IS NULL", Long.class);
        return count == null ? 0L : count;
    }

    private void executeMigration() {
        String script = readScript(MIGRATION);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> jdbcTemplate.execute(script));
    }

    private String readScript(String classpathLocation) {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(classpathLocation)) {
            if (input == null) {
                throw new IllegalStateException("Missing classpath migration " + classpathLocation);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void seedCompany(UUID companyId, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                companyId, "Backfill " + slug, "Backfill " + slug, document, slug, slug + "@example.invalid");
    }

    private void seedRoot(UUID companyId, UUID rootId) {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                rootId, companyId, "/" + rootId + "/");
    }

    private void seedActiveMembership(UUID companyId, UUID userId, UUID membershipId) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, userId + "@example.invalid", "Backfill Member");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                + "VALUES (?, ?, ?, 'ACTIVE')", membershipId, companyId, userId);
    }
}
