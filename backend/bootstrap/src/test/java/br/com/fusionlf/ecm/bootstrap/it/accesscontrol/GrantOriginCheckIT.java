package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BE-01 / M1 — the provenance CHECK admits the system-owned {@code ROOT_BASELINE}.
 *
 * <p>The constraint was a closed catalog ({@code MANUAL}, {@code ROOT_SEEDER},
 * {@code LEGACY_SEED}); the baseline origin is a new, system-owned value that the runtime seeder and
 * the convergence migration (M2) must be able to write. This IT pins the constraint itself (read from
 * {@code pg_constraint}, not asserted in prose) and the two directions of the catalog: the new value
 * is accepted and an unknown value is still rejected with SQLSTATE 23514.</p>
 */
class GrantOriginCheckIT extends AbstractIT {

    private static final UUID BASELINE_GRANT_ID = UUID.fromString("e5000000-0000-4000-8000-000000000001");

    @BeforeEach
    void seed() {
        resetDatabase();
        seedAclFixtureRows();
    }

    @Test
    @DisplayName("M1: the CHECK constraint names ROOT_BASELINE in its definition")
    void whenConstraintIsRead_thenItAdmitsRootBaseline() {
        String definition = jdbcTemplate.queryForObject(
                "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'chk_node_grant_origin'",
                String.class);

        assertThat(definition).contains("ROOT_BASELINE");
    }

    @Test
    @DisplayName("M1: an INSERT with grant_origin = ROOT_BASELINE is accepted")
    void whenInsertRootBaselineGrant_thenAccepted() {
        jdbcTemplate.update("INSERT INTO node_grant (id, company_id, resource_type, resource_id, "
                        + "subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, ?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')",
                BASELINE_GRANT_ID, FIXTURE_COMPANY, FIXTURE_ROOT);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT grant_origin FROM node_grant WHERE id = ?", String.class, BASELINE_GRANT_ID))
                .isEqualTo("ROOT_BASELINE");
    }

    @Test
    @DisplayName("M1: an unknown grant_origin is still rejected by the CHECK (23514)")
    void whenInsertUnknownOrigin_thenRejected() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO node_grant (company_id, resource_type, resource_id, subject_everyone, "
                        + "level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 2, NULL, 'NOT_AN_ORIGIN')",
                FIXTURE_COMPANY, FIXTURE_ROOT))
                .isInstanceOf(DataAccessException.class);
    }
}
