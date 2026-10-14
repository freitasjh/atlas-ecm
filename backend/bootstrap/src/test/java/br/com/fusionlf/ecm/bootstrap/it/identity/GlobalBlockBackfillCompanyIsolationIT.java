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
 * SPEC B (R4) — a company's commit is independent of every other company, and the cursor never
 * advances over a company whose chunk failed.
 *
 * <p>A single-company scenario cannot falsify R4: with one company, {@code REQUIRES_NEW} and
 * {@code REQUIRED} produce the <b>same</b> observable output (the one transaction either commits
 * or rolls back), so a propagation mutation leaves that scenario green. This IT therefore needs
 * <b>two</b> companies in one batch. The failing company is inserted with the <b>higher</b> id so
 * the ascending cursor processes the healthy one first and reaches the failing one second — the
 * only ordering under which the two propagations diverge:</p>
 *
 * <ul>
 *   <li>{@code REQUIRES_NEW} — the healthy company commits on its own boundary; the failing
 *       company rolls back without taking the healthy one down.</li>
 *   <li>{@code REQUIRED} — one shared transaction; the failing company aborts it and the healthy
 *       company's already-written suspension is rolled back too.</li>
 * </ul>
 *
 * <p>So the assertion "the healthy company is {@code SUSPENDED} after the batch threw" is exactly
 * the R4 claim, and it flips red when {@code GlobalBlockBackfillChunk.applyCompany} is mutated to
 * {@code REQUIRED}. The failure is injected at the database with a trigger keyed on the failing
 * company's id, which keeps the outcome deterministic regardless of flush order.</p>
 *
 * <p>The failure must also <b>surface</b>: if the orchestrator swallowed it and advanced the
 * cursor, it would return {@code done} past still-unpaid debt. The throw assertion plus the
 * "the failed company still carries debt" precondition make that regression red.</p>
 */
class GlobalBlockBackfillCompanyIsolationIT extends AbstractIT {

    private static final UUID COMPANY_OK = UUID.fromString("d4000000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_FAIL = UUID.fromString("d4000000-0000-4000-8000-000000000002");
    private static final UUID USER_OK = UUID.fromString("d4000000-0000-4000-8000-000000000011");
    private static final UUID USER_FAIL = UUID.fromString("d4000000-0000-4000-8000-000000000012");
    private static final UUID MEMBERSHIP_OK = UUID.fromString("d4000000-0000-4000-8000-000000000021");
    private static final UUID MEMBERSHIP_FAIL = UUID.fromString("d4000000-0000-4000-8000-000000000022");

    @Autowired
    private GlobalBlockBackfillService backfillService;

    @BeforeEach
    void seedTwoCompaniesWithOneDebtEach() {
        dropFailureInjection();
        resetDatabase();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json) VALUES "
                        + "(?, 'Isolation OK LTDA', 'Isolation OK', 'DI000000000001', 'isolation-ok', 'ACTIVE', "
                        + "'LEGAL_ENTITY', 'isolation-ok@example.invalid', '{}'::jsonb), "
                        + "(?, 'Isolation Fail LTDA', 'Isolation Fail', 'DI000000000002', 'isolation-fail', 'ACTIVE', "
                        + "'LEGAL_ENTITY', 'isolation-fail@example.invalid', '{}'::jsonb)",
                COMPANY_OK, COMPANY_FAIL);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                        + "(?, 'isolation-ok@example.invalid', 'Isolation OK', 'BLOCKED_GLOBAL'), "
                        + "(?, 'isolation-fail@example.invalid', 'Isolation Fail', 'BLOCKED_GLOBAL')",
                USER_OK, USER_FAIL);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) VALUES "
                        + "(?, ?, ?, 'ACTIVE', NULL), (?, ?, ?, 'ACTIVE', NULL)",
                MEMBERSHIP_OK, COMPANY_OK, USER_OK, MEMBERSHIP_FAIL, COMPANY_FAIL, USER_FAIL);
    }

    @Test
    @DisplayName("a failed company leaves the healthy company committed and the cursor short of the failure")
    void whenOneCompanyFails_thenTheOtherStaysCommittedAndTheCursorDoesNotPassTheFailure() {
        installFailureOnFailingCompany();

        assertThat(backfillService.dryRun().totalCompanies())
                .as("precondition: two companies carry debt before the run")
                .isEqualTo(2);
        assertThat(backfillService.dryRun().totalMemberships()).isEqualTo(2);

        assertThatThrownBy(() -> backfillService.applyNextChunk(null, 2))
                .as("the failed company must surface: swallowing it would advance the cursor over unpaid debt")
                .isInstanceOf(DomainException.class);

        // R4, the part a single-company scenario cannot falsify: the healthy company's commit is
        // independent of the failing company's rollback. Under a shared transaction (REQUIRED),
        // the failure below would roll this suspension back too, and this assertion would flip red.
        assertThat(statusOf(MEMBERSHIP_OK))
                .as("the healthy company committed on its own boundary, unaffected by the other company's failure")
                .isEqualTo("SUSPENDED");
        assertThat(sourceOf(MEMBERSHIP_OK)).isEqualTo("GLOBAL_BLOCK");
        assertThat(auditCountForCompany(COMPANY_OK)).isEqualTo(1);

        // N6 for the failing company: whole, not half-suspended, and no partial audit left behind.
        assertThat(statusOf(MEMBERSHIP_FAIL)).isEqualTo("ACTIVE");
        assertThat(sourceOf(MEMBERSHIP_FAIL)).isNull();
        assertThat(auditCountForCompany(COMPANY_FAIL)).isZero();

        // The cursor cannot have passed the failing company: its debt is still there, so a resume
        // will replay it, and the healthy company (now debt-free) is simply not selected again.
        assertThat(backfillService.dryRun().totalCompanies())
                .as("only the failed company's debt remains tracked; the committed one is clean")
                .isEqualTo(1);
        assertThat(backfillService.dryRun().totalMemberships()).isEqualTo(1);

        // Control (non-vacuity): with the injection gone, a resume converges the retried company and
        // does not re-suspend or re-audit the already-committed one.
        dropFailureInjection();
        GlobalBlockBackfillResult resumed = backfillService.applyNextChunk(null, 2);
        assertThat(resumed.processedCompanies())
                .as("the committed company carries no debt, so only the retried one is processed")
                .isEqualTo(1);
        assertThat(resumed.suspendedMemberships())
                .as("only the retried company transitions; the committed one is never re-suspended")
                .isEqualTo(1);
        assertThat(resumed.done()).isTrue();
        assertThat(auditCountForCompany(COMPANY_OK))
                .as("resume must not append a second audit for the already-committed company")
                .isEqualTo(1);
        assertThat(statusOf(MEMBERSHIP_FAIL)).isEqualTo("SUSPENDED");
        assertThat(sourceOf(MEMBERSHIP_FAIL)).isEqualTo("GLOBAL_BLOCK");
        assertThat(auditCountForCompany(COMPANY_FAIL)).isEqualTo(1);
    }

    private void installFailureOnFailingCompany() {
        jdbcTemplate.execute("CREATE OR REPLACE FUNCTION test_audit_fail_on_company() RETURNS trigger AS $$ "
                + "BEGIN "
                + "  IF NEW.company_id = '" + COMPANY_FAIL + "'::uuid THEN "
                + "    RAISE EXCEPTION 'injected failure for the designated company'; "
                + "  END IF; "
                + "  RETURN NEW; "
                + "END; "
                + "$$ LANGUAGE plpgsql");
        jdbcTemplate.execute("CREATE TRIGGER test_audit_fail_on_company BEFORE INSERT "
                + "ON identity_global_block_audit FOR EACH ROW EXECUTE FUNCTION test_audit_fail_on_company()");
    }

    private void dropFailureInjection() {
        jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_audit_fail_on_company ON identity_global_block_audit");
        jdbcTemplate.execute("DROP FUNCTION IF EXISTS test_audit_fail_on_company()");
    }

    private String statusOf(UUID membership) {
        return jdbcTemplate.queryForObject("SELECT status FROM company_user WHERE id = ?",
                String.class, membership);
    }

    private String sourceOf(UUID membership) {
        return jdbcTemplate.queryForObject("SELECT suspension_source FROM company_user WHERE id = ?",
                String.class, membership);
    }

    private long auditCountForCompany(UUID companyId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM identity_global_block_audit WHERE company_id = ?", Long.class, companyId);
    }
}
