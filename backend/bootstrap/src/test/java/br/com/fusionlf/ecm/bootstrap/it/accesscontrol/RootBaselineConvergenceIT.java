package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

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
 * BE-04 / M2 — convergence of the root baseline ({@code V20261014002__root_baseline_grants.sql}).
 *
 * <p>Runs the <b>real</b> migration script (never a duplicated copy) over the shared ACL fixture and
 * pins three properties: every tenant root ends with the canonical baseline
 * ({@code EVERYONE}, {@code level = 2}, {@code grant_origin = 'ROOT_BASELINE'}, {@code granted_by
 * NULL}); a legacy {@code EVERYONE READ} row on the root (the {@code V20260912006} shape, origin
 * {@code NULL}) is normalised rather than skipped; and the migration is idempotent on replay. The
 * convergence contract fails closed when a root is left without the baseline.</p>
 */
class RootBaselineConvergenceIT extends AbstractIT {

    private static final String MIGRATION =
            "db/migration/access-control/V20261014002__root_baseline_grants.sql";

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void seed() {
        resetDatabase();
        seedAclFixtureRows();
    }

    @Test
    @DisplayName("M2: every tenant root gains the canonical ROOT_BASELINE (EVERYONE, WRITE, system origin)")
    void whenMigrationRuns_thenEveryRootHasTheCanonicalBaseline() {
        assertThat(baselineRows()).isZero();

        executeMigration();

        assertThat(baselineRows()).isOne();
        assertThat(column("SELECT level FROM node_grant WHERE resource_id = ?", Integer.class)).isEqualTo(2);
        assertThat(column("SELECT subject_everyone FROM node_grant WHERE resource_id = ?", Boolean.class))
                .isTrue();
        assertThat(column("SELECT granted_by FROM node_grant WHERE resource_id = ?", UUID.class)).isNull();
    }

    @Test
    @DisplayName("M2: a legacy EVERYONE READ on the root is normalised to the WRITE baseline")
    void whenLegacyEveryoneReadExists_thenNormalisedToBaseline() {
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, "
                        + "subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 1, NULL, NULL)",
                FIXTURE_COMPANY, FIXTURE_ROOT);
        assertThat(column("SELECT level FROM node_grant WHERE resource_id = ?", Integer.class)).isEqualTo(1);

        executeMigration();

        assertThat(baselineRows()).isOne();
        assertThat(column("SELECT level FROM node_grant WHERE resource_id = ?", Integer.class)).isEqualTo(2);
        assertThat(column("SELECT grant_origin FROM node_grant WHERE resource_id = ?", String.class))
                .isEqualTo("ROOT_BASELINE");
    }

    @Test
    @DisplayName("M2: replaying the migration is a no-op (idempotent)")
    void whenMigrationIsReplayed_thenItIsIdempotent() {
        executeMigration();
        int afterFirst = totalGrants();

        executeMigration();
        executeMigration();

        assertThat(totalGrants()).isEqualTo(afterFirst);
        assertThat(baselineRows()).isOne();
    }

    @Test
    @DisplayName("M2: the convergence contract fails closed when a root is left without the baseline")
    void whenRootIsLeftWithoutBaseline_thenConvergenceFailsClosed() {
        String script = readScript(MIGRATION);
        int contractStart = script.indexOf("DO $converge$");
        assertThat(contractStart).isPositive();
        String contract = script.substring(contractStart);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThatThrownBy(() -> jdbcTemplate.execute(contract))
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("ROOT_BASELINE_CONVERGENCE_FAILED");
        });
    }

    @Test
    @DisplayName("M2: Flyway registered the migration as applied")
    void whenMigrationIsRegistered_thenFlywayAppliedIt() {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261014002' AND success = TRUE",
                Integer.class)).isOne();
    }

    private <T> T column(String sql, Class<T> type) {
        return jdbcTemplate.queryForObject(sql, type, FIXTURE_ROOT);
    }

    private int baselineRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE AND grant_origin = 'ROOT_BASELINE'",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT);
        return count == null ? 0 : count;
    }

    private int totalGrants() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM node_grant", Integer.class);
        return count == null ? 0 : count;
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
}
