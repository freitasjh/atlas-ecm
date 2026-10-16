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
 * BE-15 (M4, F-01 / SEC-05) — the hardening of {@code chk_root_parent} to
 * {@code (code = 'ROOT' AND parent_id IS NULL) OR (code <> 'ROOT' AND parent_id IS NOT NULL)}.
 *
 * <p>The migration must DROP + ADD (the name already exists with the looser predicate), so a
 * "guard by existence" that skipped the ADD would leave the constraint — and this IT pins the new
 * predicate. A database that violates it aborts, naming the tenants, before the ADD.</p>
 */
class RootParentConstraintIT extends AbstractIT {

    private static final String MIGRATION =
            "db/migration/document/V20261014004__chk_root_parent_hardening.sql";

    private static final UUID COMPANY_ID = UUID.fromString("b0000000-0000-4000-8000-000000006001");

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void resetState() {
        resetDatabase();
        seedCompany();
    }

    @Test
    @DisplayName("TC-01: after the hardening a CUSTOM folder with no parent is rejected")
    void whenCustomFolderHasNoParent_thenRejected() {
        assertThat(constraintDefinition()).contains("parent_id IS NOT NULL");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO folders (company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, NULL, 'CUSTOM', 'Orphan', '/orphan/', 1, TRUE)", COMPANY_ID))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("TC-02: replaying the hardening is idempotent and keeps the new predicate")
    void whenTheHardeningIsReplayed_thenIdempotent() {
        executeMigration();
        executeMigration();

        assertThat(constraintDefinition()).contains("parent_id IS NOT NULL");
    }

    @Test
    @DisplayName("TC-03: a violating database aborts naming the tenant before the ADD")
    void whenTheDatabaseViolatesTheNewPredicate_thenFailsClosedNamingTheTenant() {
        jdbcTemplate.execute("ALTER TABLE folders DROP CONSTRAINT IF EXISTS chk_root_parent");
        jdbcTemplate.update("INSERT INTO folders (company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, NULL, 'CUSTOM', 'Orphan', '/orphan/', 1, TRUE)",
                COMPANY_ID);

        assertThatThrownBy(this::executeMigration)
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("CHK_ROOT_PARENT_HARDENING_FAILED")
                .hasMessageContaining(COMPANY_ID.toString());
    }

    private String constraintDefinition() {
        return jdbcTemplate.queryForObject(
                "SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                        + "WHERE conname = 'chk_root_parent' AND conrelid = 'folders'::regclass",
                String.class);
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

    private void seedCompany() {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, 'Constraint Co', 'Constraint Co', '50000000000031', "
                        + "'root-parent-constraint', 'ACTIVE', 'LEGAL_ENTITY', "
                        + "'constraint@example.invalid', '{}'::jsonb, 'America/Sao_Paulo', 'pt_BR', "
                        + "'{}'::jsonb)", COMPANY_ID);
    }
}
