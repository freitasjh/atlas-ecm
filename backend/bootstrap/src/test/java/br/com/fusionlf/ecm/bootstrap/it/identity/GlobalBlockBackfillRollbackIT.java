package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockBackfillResult;
import br.com.fusionlf.ecm.identity.api.service.GlobalBlockBackfillService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SPEC B (A-4 / N6) — a chunk that fails leaves the company <b>whole</b>: neither a half-suspended
 * membership nor a partial audit row survives.
 *
 * <p>This IT proves <b>N6 only</b>, and it proves it for a <b>single</b> company. A failing chunk
 * rolls the company back as a whole, so a mid-company failure cannot leave it half-suspended and
 * cannot leave a partial audit behind.</p>
 *
 * <p>What this IT does <b>not</b> and cannot prove is the per-company independence of R4
 * ("independently of every other company"): with one company in the scenario, {@code REQUIRES_NEW}
 * and {@code REQUIRED} produce the same observable output, so mutating the propagation does not
 * flip it. R4 — that a failing company neither contaminates nor advances over a healthy one — is
 * proved by the sibling {@link GlobalBlockBackfillCompanyIsolationIT}, which runs two companies in
 * one batch. This docstring claims exactly what the single-company assertions below measure, no
 * more.</p>
 *
 * <p>The failure is injected at the database, inside the company's transaction: a trigger on
 * {@code identity_global_block_audit} raises on the <b>second</b> audit insert, using a
 * non-transactional sequence as the counter so the first insert has provably happened before the
 * refusal. If the company were only half-atomic, the first membership would stay {@code SUSPENDED}
 * (and its audit row would stay behind); the assertions below forbid exactly that.</p>
 */
class GlobalBlockBackfillRollbackIT extends AbstractIT {

    private static final UUID COMPANY = UUID.fromString("d3000000-0000-4000-8000-000000000001");
    private static final UUID USER_ONE = UUID.fromString("d3000000-0000-4000-8000-000000000011");
    private static final UUID USER_TWO = UUID.fromString("d3000000-0000-4000-8000-000000000012");
    private static final UUID MEMBERSHIP_ONE = UUID.fromString("d3000000-0000-4000-8000-000000000021");
    private static final UUID MEMBERSHIP_TWO = UUID.fromString("d3000000-0000-4000-8000-000000000022");

    @Autowired
    private GlobalBlockBackfillService backfillService;

    @BeforeEach
    void seedCompanyWithTwoIndebtedMemberships() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json) VALUES "
                        + "(?, 'Rollback LTDA', 'Rollback', 'DR000000000001', 'rollback-check', 'ACTIVE', "
                        + "'LEGAL_ENTITY', 'rollback@example.invalid', '{}'::jsonb)",
                COMPANY);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                        + "(?, 'rollback-one@example.invalid', 'Rollback One', 'BLOCKED_GLOBAL'), "
                        + "(?, 'rollback-two@example.invalid', 'Rollback Two', 'BLOCKED_GLOBAL')",
                USER_ONE, USER_TWO);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) VALUES "
                        + "(?, ?, ?, 'ACTIVE', NULL), (?, ?, ?, 'ACTIVE', NULL)",
                MEMBERSHIP_ONE, COMPANY, USER_ONE, MEMBERSHIP_TWO, COMPANY, USER_TWO);
    }

    @Test
    @DisplayName("a company that fails mid-chunk rolls back as a whole: no half-suspension, no partial audit")
    void whenACompanyChunkFails_thenTheWholeCompanyRollsBack() {
        installFailureOnSecondAuditInsert();
        try {
            assertThat(backfillService.dryRun().totalMemberships())
                    .as("precondition: the company carries debt before the failing run")
                    .isEqualTo(2);

            assertThatThrownBy(() -> backfillService.applyNextChunk(null, 1))
                    .as("the injected failure must surface; a swallowed failure would make this vacuous")
                    .isInstanceOf(DomainException.class);

            // The counter is a non-transactional sequence, so its value survives the rollback and
            // proves that TWO audit inserts were attempted: the first membership was processed and
            // its row issued, then the second failed. A value of 1 would mean the failure hit the
            // very first row and there was never a partial state to roll back.
            assertThat(lastAuditProbeValue())
                    .as("two inserts attempted: the first was written and must have been rolled back")
                    .isEqualTo(2L);

            assertThat(statusOf(MEMBERSHIP_ONE)).as("membership one").isEqualTo("ACTIVE");
            assertThat(statusOf(MEMBERSHIP_TWO)).as("membership two").isEqualTo("ACTIVE");
            assertThat(sourceOf(MEMBERSHIP_ONE)).as("membership one provenance").isNull();
            assertThat(sourceOf(MEMBERSHIP_TWO)).as("membership two provenance").isNull();
            assertThat(auditCount())
                    .as("no partial audit may survive the rolled-back company")
                    .isZero();
            assertThat(backfillService.dryRun().totalMemberships())
                    .as("the debt is untouched, so a resume replays the same company")
                    .isEqualTo(2);

            // Control (non-vacuity): with the injection gone, the SAME company and the SAME code
            // converge. This is what makes the untouched state above a rollback, not a no-op.
            dropFailureInjection();
            GlobalBlockBackfillResult converged = backfillService.applyNextChunk(null, 1);
            assertThat(converged.suspendedMemberships())
                    .as("the control run must suspend both memberships")
                    .isEqualTo(2);
            assertThat(converged.done()).isTrue();
            assertThat(statusOf(MEMBERSHIP_ONE)).isEqualTo("SUSPENDED");
            assertThat(statusOf(MEMBERSHIP_TWO)).isEqualTo("SUSPENDED");
            assertThat(sourceOf(MEMBERSHIP_ONE)).isEqualTo("GLOBAL_BLOCK");
            assertThat(auditCount()).isEqualTo(2);
        } finally {
            dropFailureInjection();
        }
    }

    private void installFailureOnSecondAuditInsert() {
        jdbcTemplate.execute("CREATE SEQUENCE test_audit_probe_seq");
        jdbcTemplate.execute("CREATE OR REPLACE FUNCTION test_audit_fail_on_second() RETURNS trigger AS $$ "
                + "BEGIN "
                + "  IF nextval('test_audit_probe_seq') >= 2 THEN "
                + "    RAISE EXCEPTION 'injected audit failure'; "
                + "  END IF; "
                + "  RETURN NEW; "
                + "END; "
                + "$$ LANGUAGE plpgsql");
        jdbcTemplate.execute("CREATE TRIGGER test_audit_fail_on_second BEFORE INSERT "
                + "ON identity_global_block_audit FOR EACH ROW EXECUTE FUNCTION test_audit_fail_on_second()");
    }

    private void dropFailureInjection() {
        jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_audit_fail_on_second ON identity_global_block_audit");
        jdbcTemplate.execute("DROP FUNCTION IF EXISTS test_audit_fail_on_second()");
        jdbcTemplate.execute("DROP SEQUENCE IF EXISTS test_audit_probe_seq");
    }

    private String statusOf(UUID membership) {
        return jdbcTemplate.queryForObject("SELECT status FROM company_user WHERE id = ?",
                String.class, membership);
    }

    private String sourceOf(UUID membership) {
        return jdbcTemplate.queryForObject("SELECT suspension_source FROM company_user WHERE id = ?",
                String.class, membership);
    }

    private long auditCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM identity_global_block_audit", Long.class);
    }

    private long lastAuditProbeValue() {
        return jdbcTemplate.queryForObject("SELECT last_value FROM test_audit_probe_seq", Long.class);
    }
}
