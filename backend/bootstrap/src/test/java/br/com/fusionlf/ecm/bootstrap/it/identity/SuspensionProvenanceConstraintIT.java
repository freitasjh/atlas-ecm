package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SPEC B (C-2 / N1 + N2) — the database, not the code, refuses a suspension whose provenance
 * contradicts the status.
 *
 * <p>The constraint under test, {@code chk_company_user_suspension_source}, must implement the
 * <b>conjunctive</b> invariant, not only the value restriction:</p>
 * <pre>
 *   (suspension_source IS NULL OR suspension_source = 'GLOBAL_BLOCK')
 *   AND ((status = 'SUSPENDED'  AND suspension_source IS NOT NULL)
 *        OR (status &lt;&gt; 'SUSPENDED' AND suspension_source IS NULL))
 * </pre>
 *
 * <p>Before the C-2 migration the value-only CHECK admitted both forbidden states, and no test had
 * ever seen the constraint refuse anything. Each negative below is read from PostgreSQL as SQLSTATE
 * {@code 23514} with the <b>constraint name</b> — the refusal has to name the guarantee, or it is
 * some other integrity error wearing the same colour. The positive controls exist so the pair
 * cannot pass by over-rejecting everything.</p>
 */
class SuspensionProvenanceConstraintIT extends AbstractIT {

    private static final UUID COMPANY = UUID.fromString("d2000000-0000-4000-8000-000000000001");
    private static final UUID USER = UUID.fromString("d2000000-0000-4000-8000-000000000011");

    @BeforeEach
    void seedRowOwners() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json) VALUES "
                        + "(?, 'Provenance LTDA', 'Provenance', 'DP000000000001', 'provenance-check', 'ACTIVE', "
                        + "'LEGAL_ENTITY', 'provenance@example.invalid', '{}'::jsonb)",
                COMPANY);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                + "(?, 'provenance-user@example.invalid', 'Provenance User', 'ACTIVE')", USER);
    }

    @Test
    @DisplayName("N1: SUSPENDED without provenance is refused (23514, named constraint)")
    void whenSuspendedWithoutProvenance_thenCheckViolation() {
        assertCheckViolation(
                "INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                        + "VALUES (?, ?, ?, 'SUSPENDED', NULL)",
                UUID.randomUUID(), COMPANY, USER);
    }

    @Test
    @DisplayName("N2: a non-SUSPENDED status with provenance is refused (23514, named constraint)")
    void whenNonSuspendedWithProvenance_thenCheckViolation() {
        assertCheckViolation(
                "INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                        + "VALUES (?, ?, ?, 'ACTIVE', 'GLOBAL_BLOCK')",
                UUID.randomUUID(), COMPANY, USER);
    }

    @Test
    @DisplayName("value restriction survives the tightening: SUSPENDED + unknown source is refused")
    void whenSuspendedWithUnknownValue_thenCheckViolation() {
        assertCheckViolation(
                "INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                        + "VALUES (?, ?, ?, 'SUSPENDED', 'SOMETHING_ELSE')",
                UUID.randomUUID(), COMPANY, USER);
    }

    @Test
    @DisplayName("the re-instate regression: returning a row to ACTIVE without clearing the source is refused")
    void whenReinstatedWithoutClearingProvenance_thenCheckViolation() {
        UUID membership = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                        + "VALUES (?, ?, ?, 'SUSPENDED', 'GLOBAL_BLOCK')",
                membership, COMPANY, USER);

        // Exactly the future defect the C-2 review named: a re-instate that flips the status and
        // forgets the column would leave ACTIVE + GLOBAL_BLOCK and the column would start lying.
        assertCheckViolation("UPDATE company_user SET status = 'ACTIVE' WHERE id = ?", membership);
    }

    @Test
    @DisplayName("controls: the two consistent states are admitted, so the pair is not vacuous")
    void whenConsistentStates_thenAccepted() {
        UUID userTwo = UUID.fromString("d2000000-0000-4000-8000-000000000012");
        UUID userThree = UUID.fromString("d2000000-0000-4000-8000-000000000013");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                        + "(?, 'provenance-two@example.invalid', 'Provenance Two', 'ACTIVE'), "
                        + "(?, 'provenance-three@example.invalid', 'Provenance Three', 'ACTIVE')",
                userTwo, userThree);

        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                        + "VALUES (?, ?, ?, 'ACTIVE', NULL)",
                UUID.randomUUID(), COMPANY, USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                        + "VALUES (?, ?, ?, 'SUSPENDED', 'GLOBAL_BLOCK')",
                UUID.randomUUID(), COMPANY, userTwo);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                        + "VALUES (?, ?, ?, 'BLOCKED', NULL)",
                UUID.randomUUID(), COMPANY, userThree);

        Integer rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE company_id = ?", Integer.class, COMPANY);
        assertThat(rows).isEqualTo(3);
    }

    /**
     * Runs the statement and asserts PostgreSQL answered SQLSTATE {@code 23514} naming
     * {@code chk_company_user_suspension_source}.
     */
    private void assertCheckViolation(String sql, Object... args) {
        assertThatThrownBy(() -> jdbcTemplate.update(sql, args))
                .as("the conjunctive CHECK must refuse: " + sql)
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(thrown -> {
                    PSQLException psql = findCause(thrown, PSQLException.class);
                    // Cast to Object: SQLException implements Iterable<Throwable>, so the bare
                    // assertThat(psql) is ambiguous between the Iterable and Object overloads.
                    assertThat((Object) psql)
                            .as("the refusal must be a PostgreSQL integrity error")
                            .isNotNull();
                    assertThat(psql.getSQLState()).isEqualTo("23514");
                    assertThat(psql.getServerErrorMessage().getConstraint())
                            .as("the refusal must name the guarantee it enforces")
                            .isEqualTo("chk_company_user_suspension_source");
                });
    }

    private static <T extends Throwable> T findCause(Throwable thrown, Class<T> type) {
        for (Throwable current = thrown; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
        }
        return null;
    }
}
