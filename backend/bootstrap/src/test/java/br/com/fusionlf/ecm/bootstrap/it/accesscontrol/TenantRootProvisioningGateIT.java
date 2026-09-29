package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.company.impl.ratelimit.CompanyCreateRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BE-02 (bug {@code acl-seed-tenant-no-root}) — build gate: <strong>no company without
 * a physical root</strong>.
 *
 * <p><b>What this gate covers:</b> a tenant <em>after</em> provisioning — created through
 * {@code CompanyService.create}, onboarded with an administrator, or left over from a
 * previous run. It answers "can a tenant in this database be used right now?" and it is the
 * assertion that a regression in the creation path ({@code TenantRootProvisioner}) or in the
 * admin-onboarding path turns the Drive back into 503.</p>
 *
 * <p><b>What this gate does NOT cover (and why it cannot):</b> {@link #resetState()} truncates
 * every table in {@code @BeforeEach}, so this class never observes the state a freshly migrated
 * database actually has — in particular the pure post-seed state of {@code atlas-demo}
 * ({@code V20260911001}), which was the original victim of this bug. A broken migration leaves
 * nothing behind for this gate to see here. That case is covered by
 * {@link TenantRootConvergenceMigrationIT}, which replays the real seed script and then asserts
 * this same gate query comes back empty.</p>
 *
 * <p>Why an IT and not {@code SchemaAlignmentTest}: the schema gate is static (it
 * compares {@code @Column} names against the migration files, zero infrastructure) and
 * runs in Surefire. BE-02 is a <em>data</em> invariant — it can only be observed against
 * a real migrated PostgreSQL — so it belongs to Failsafe. Keeping it here also means it
 * runs after the migration of the batch (the converged state) and can be pointed at a
 * deliberately broken database, which Surefire cannot do without a container.</p>
 *
 * <p>The gate must fail <em>naming the company</em>, otherwise a greenfield break is
 * unactionable, and it must stay a single cheap query so it can run on every migrate. The
 * offender dump is bounded ({@link #OFFENDER_LIMIT}) while the count is exact, so a genuinely
 * broken database cannot flood the CI log.</p>
 */
class TenantRootProvisioningGateIT extends AbstractIT {

    private static final int OFFENDER_LIMIT = 50;

    private static final String GATE_QUERY = """
            SELECT c.slug, c.legal_name, c.document
            FROM company c
            WHERE NOT EXISTS (
                SELECT 1 FROM folders f WHERE f.company_id = c.id AND f.code = 'ROOT'
            )
            ORDER BY c.slug
            LIMIT ?
            """;

    private static final String GATE_COUNT_QUERY = """
            SELECT COUNT(*)
            FROM company c
            WHERE NOT EXISTS (
                SELECT 1 FROM folders f WHERE f.company_id = c.id AND f.code = 'ROOT'
            )
            """;

    @Autowired
    private CompanyService companyService;

    @Autowired
    private CompanyCreateRateLimiter companyCreateRateLimiter;

    @BeforeEach
    void resetState() {
        resetDatabase();
        companyCreateRateLimiter.clear();
    }

    @Test
    @DisplayName("TC-01: whenEveryCompanyHasARoot_thenGatePasses")
    void whenEveryCompanyHasARoot_thenGatePasses() {
        seedSecureAclFixture();
        companyService.create(company("52998224725", "Gate Tenant"));

        assertThat(tenantsWithoutRoot()).isEmpty();
        assertThatCode(this::assertNoTenantWithoutRoot).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("TC-02: whenCompanyHasNoRoot_thenGateFailsNamingTheCompany")
    void whenCompanyHasNoRoot_thenGateFailsNamingTheCompany() {
        seedSecureAclFixture();
        insertRootlessCompany("rootless-gate-tenant", "Rootless Gate Tenant", "11144477735");

        List<String> violations = tenantsWithoutRoot();
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0))
                .contains("rootless-gate-tenant")
                .contains("Rootless Gate Tenant")
                .contains("11144477735");

        assertThatThrownBy(this::assertNoTenantWithoutRoot)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rootless-gate-tenant");
    }

    @Test
    @DisplayName("TC-03: whenTwoCompaniesHaveNoRoot_thenGateNamesEveryOffender")
    void whenTwoCompaniesHaveNoRoot_thenGateNamesEveryOffender() {
        seedSecureAclFixture();
        insertRootlessCompany("rootless-one", "Rootless One", "11144477735");
        insertRootlessCompany("rootless-two", "Rootless Two", "22255588846");

        assertThat(tenantsWithoutRoot())
                .anyMatch(violation -> violation.contains("rootless-one"))
                .anyMatch(violation -> violation.contains("rootless-two"));
    }

    @Test
    @DisplayName("TC-04: whenOffendersExceedTheLimit_thenCountIsExactAndDumpIsBounded")
    void whenOffendersExceedTheLimit_thenCountIsExactAndDumpIsBounded() {
        seedSecureAclFixture();
        for (int i = 0; i < OFFENDER_LIMIT + 7; i++) {
            insertRootlessCompany("rootless-bulk-" + i, "Rootless Bulk " + i,
                    "100000000000" + String.format("%02d", i));
        }

        List<String> dump = tenantsWithoutRoot();

        assertThat(totalTenantCountWithoutRoot()).isEqualTo(OFFENDER_LIMIT + 7);
        assertThat(dump).hasSize(OFFENDER_LIMIT);
    }

    private void assertNoTenantWithoutRoot() {
        long total = totalTenantCountWithoutRoot();
        if (total == 0) {
            return;
        }
        List<String> sample = tenantsWithoutRoot();
        throw new IllegalStateException(
                "TENANT_ROOT_MISSING: " + total + " company(ies) without folders.code='ROOT' -> "
                        + (total > sample.size() ? "first " + sample.size() + " of " + total + ": " : "")
                        + sample);
    }

    private List<String> tenantsWithoutRoot() {
        return jdbcTemplate.query(GATE_QUERY, (rs, rowNum) ->
                rs.getString("slug") + " (" + rs.getString("legal_name")
                        + ", document=" + rs.getString("document") + ")",
                OFFENDER_LIMIT);
    }

    private long totalTenantCountWithoutRoot() {
        Long count = jdbcTemplate.queryForObject(GATE_COUNT_QUERY, Long.class);
        return count == null ? 0L : count;
    }

    private void insertRootlessCompany(String slug, String legalName, String document) {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                UUID.randomUUID(), legalName, legalName, document, slug, slug + "@example.invalid");
    }

    private Company company(String document, String name) {
        Company company = new Company();
        company.setLegalName(name);
        company.setTradeName(name);
        company.setDocument(Document.of(document));
        company.setType(CompanyType.LEGAL_ENTITY);
        company.setMainEmail(Email.of(name.toLowerCase().replace(' ', '-') + "@example.invalid"));
        company.setSlug(name.toLowerCase().replace(' ', '-'));
        return company;
    }
}
