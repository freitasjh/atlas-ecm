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
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-01 (bug {@code acl-seed-tenant-no-root}) — convergence migration
 * {@code V20260927001__converge_tenant_roots.sql}.
 *
 * <p>Reproduces the class (a) shape: a tenant that exists but never received a root
 * because it was seeded <em>after</em> the backfill of {@code V20260910005}/{@code
 * V20260910006} (this is exactly the {@code atlas-demo} case). The migration must give
 * such a tenant one closed root plus a usable root MANAGE grant, be idempotent on
 * re-run, and never touch a tenant that already has a root.</p>
 */
class TenantRootConvergenceMigrationIT extends AbstractIT {

    private static final String CONVERGENCE_MIGRATION =
            "db/migration/document/V20260927001__converge_tenant_roots.sql";

    /**
     * The real demo seed, replayed on demand. It is the tenant the greenfield harness reported as
     * broken (bug {@code acl-seed-tenant-no-root}, class (a)): version
     * {@code V20260911001} is greater than the root backfill, so the tenant was born without a root.
     */
    private static final String DEMO_SEED_MIGRATION =
            "db/migration/identity/V20260911001__seed_demo_tenant.sql";

    private static final UUID DEMO_ADMIN_USER = UUID.fromString("f1000000-0000-4000-8000-000000000041");

    /**
     * The gate query, duplicated from {@code TenantRootProvisioningGateIT} on purpose: this case
     * asserts that the convergence makes the gate's own question come back empty. Sharing a
     * constant across ITs would hide a drift between the gate and the thing it guards.
     */
    private static final String GATE_QUERY = """
            SELECT c.slug
            FROM company c
            WHERE NOT EXISTS (
                SELECT 1 FROM folders f WHERE f.company_id = c.id AND f.code = 'ROOT'
            )
            ORDER BY c.slug
            """;

    private static final UUID SEEDED_COMPANY = UUID.fromString("f1000000-0000-4000-8000-000000000001");
    private static final UUID SEEDED_ADMIN_USER = UUID.fromString("f1000000-0000-4000-8000-000000000011");
    private static final UUID SEEDED_MEMBERSHIP = UUID.fromString("f1000000-0000-4000-8000-000000000021");
    private static final UUID ROOTED_COMPANY = UUID.fromString("f1000000-0000-4000-8000-000000000002");
    private static final UUID ROOTED_ADMIN_USER = UUID.fromString("f1000000-0000-4000-8000-000000000012");
    private static final UUID ROOTED_MEMBERSHIP = UUID.fromString("f1000000-0000-4000-8000-000000000022");
    private static final UUID ROOTED_ROOT = UUID.fromString("f1000000-0000-4000-8000-000000000032");

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private Flyway flyway;

    @BeforeEach
    void resetState() {
        resetDatabase();
        seedRoles();
        seedTenantWithoutRoot(SEEDED_COMPANY, "atlas-demo-shape", "f1000000000001",
                SEEDED_ADMIN_USER, "seeded-admin@example.invalid", SEEDED_MEMBERSHIP);
        seedTenantWithOpenRoot(ROOTED_COMPANY, "already-rooted", "f1000000000002",
                ROOTED_ADMIN_USER, "rooted-admin@example.invalid", ROOTED_MEMBERSHIP, ROOTED_ROOT);
    }

    @Test
    @DisplayName("TC-01: whenTenantWasSeededAfterBackfill_thenConvergenceGivesItAUsableClosedRoot")
    void whenTenantWasSeededAfterBackfill_thenConvergenceGivesItAUsableClosedRoot() throws Exception {
        assertThat(rootCount(SEEDED_COMPANY)).isZero();

        executeConvergenceMigration();

        UUID rootId = jdbcTemplate.queryForObject(
                "SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT'", UUID.class, SEEDED_COMPANY);
        assertThat(rootCount(SEEDED_COMPANY)).isOne();
        assertThat(jdbcTemplate.queryForObject("SELECT path FROM folders WHERE id = ?",
                String.class, rootId)).isEqualTo("/" + rootId + "/");
        assertThat(jdbcTemplate.queryForObject("SELECT inherit_permissions FROM folders WHERE id = ?",
                Boolean.class, rootId)).isFalse();
        assertThat(jdbcTemplate.queryForObject("SELECT parent_id FROM folders WHERE id = ?",
                UUID.class, rootId)).isNull();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ? AND level = 4",
                Integer.class, SEEDED_COMPANY, rootId, SEEDED_MEMBERSHIP)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT grant_origin FROM node_grant WHERE company_id = ? AND level = 4",
                String.class, SEEDED_COMPANY)).isEqualTo("ROOT_SEEDER");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT granted_by FROM node_grant WHERE company_id = ? AND level = 4",
                UUID.class, SEEDED_COMPANY)).isEqualTo(SEEDED_ADMIN_USER);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = TRUE",
                Integer.class, SEEDED_COMPANY)).isZero();
    }

    @Test
    @DisplayName("TC-02: whenConvergenceIsReplayed_thenItIsIdempotentAndHistoryIsUntouched")
    void whenConvergenceIsReplayed_thenItIsIdempotentAndHistoryIsUntouched() throws Exception {
        executeConvergenceMigration();
        int rootsAfterFirstRun = totalFolders();
        int grantsAfterFirstRun = totalGrants();
        int historyAfterFirstRun = historyRows();

        executeConvergenceMigration();
        executeConvergenceMigration();

        assertThat(totalFolders()).isEqualTo(rootsAfterFirstRun);
        assertThat(totalGrants()).isEqualTo(grantsAfterFirstRun);
        assertThat(historyRows()).isEqualTo(historyAfterFirstRun);
        assertThat(rootCount(SEEDED_COMPANY)).isOne();
    }

    @Test
    @DisplayName("TC-03: whenTenantAlreadyHasRoot_thenConvergenceDoesNotTouchIt")
    void whenTenantAlreadyHasRoot_thenConvergenceDoesNotTouchIt() throws Exception {
        String pathBefore = jdbcTemplate.queryForObject(
                "SELECT path FROM folders WHERE id = ?", String.class, ROOTED_ROOT);
        Boolean inheritBefore = jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, ROOTED_ROOT);

        executeConvergenceMigration();

        assertThat(rootCount(ROOTED_COMPANY)).isOne();
        assertThat(jdbcTemplate.queryForObject("SELECT path FROM folders WHERE id = ?",
                String.class, ROOTED_ROOT)).isEqualTo(pathBefore);
        assertThat(jdbcTemplate.queryForObject("SELECT inherit_permissions FROM folders WHERE id = ?",
                Boolean.class, ROOTED_ROOT)).isEqualTo(inheritBefore);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ?", Integer.class, ROOTED_COMPANY))
                .isZero();
    }

    @Test
    @DisplayName("TC-04: whenConvergedTenantIsRead_thenDriveAnswersInsteadOfRootRepair")
    void whenConvergedTenantIsRead_thenDriveAnswersInsteadOfRootRepair() throws Exception {
        executeConvergenceMigration();

        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization",
                                bearerForCompany(SEEDED_ADMIN_USER, SEEDED_COMPANY, SEEDED_MEMBERSHIP,
                                        "COMPANY_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("TC-05: whenMigrationIsRegistered_thenFlywayAppliesItAfterTheDocRootBundle")
    void whenMigrationIsRegistered_thenFlywayAppliesItAfterTheDocRootBundle() {
        flyway.validate();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20260927001' AND success = TRUE",
                Integer.class)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT installed_rank FROM flyway_schema_history WHERE version = '20260927001'",
                Integer.class))
                .isGreaterThan(jdbcTemplate.queryForObject(
                        "SELECT installed_rank FROM flyway_schema_history WHERE version = '20260924003'",
                        Integer.class));
    }

    /**
     * A tenant whose administrators are all non-ACTIVE has no grantable subject. The
     * convergence still provisions the closed root (the invariant of BE-02) and writes no
     * grant; the tenant stays fail-closed with ROOT_REPAIR_REQUIRED. This is the designed
     * outcome, not a repair: the convergence migration is data repair, never ACL auto-heal.
     */
    @Test
    @DisplayName("TC-06: whenConvergedTenantHasNoActiveAdministrator_thenClosedRootAndNoGrant")
    void whenConvergedTenantHasNoActiveAdministrator_thenClosedRootAndNoGrant() throws Exception {
        jdbcTemplate.update("UPDATE company_user SET status = 'SUSPENDED', suspension_source = 'GLOBAL_BLOCK' "
                + "WHERE id = ?", SEEDED_MEMBERSHIP);

        executeConvergenceMigration();

        UUID rootId = jdbcTemplate.queryForObject(
                "SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT'", UUID.class, SEEDED_COMPANY);
        assertThat(rootCount(SEEDED_COMPANY)).isOne();
        assertThat(jdbcTemplate.queryForObject("SELECT inherit_permissions FROM folders WHERE id = ?",
                Boolean.class, rootId)).isFalse();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ?", Integer.class, SEEDED_COMPANY))
                .isZero();

        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization",
                                bearerForCompany(SEEDED_ADMIN_USER, SEEDED_COMPANY, SEEDED_MEMBERSHIP,
                                        "COMPANY_ADMIN")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("ROOT_REPAIR_REQUIRED")));
    }

    /**
     * Bug {@code acl-seed-tenant-no-root}, class (a) on the <b>real</b> seed script, and the
     * coverage that {@code TenantRootProvisioningGateIT} structurally cannot provide.
     *
     * <p>The gate IT calls {@code resetDatabase()} in {@code @BeforeEach}, so it never observes the
     * post-migration state a fresh database actually has — which is exactly the state class (a)
     * lived in ({@code atlas-demo} from {@code V20260911001}, seeded after the backfill). This case
     * therefore runs the <b>real</b> {@code V20260911001__seed_demo_tenant.sql} (no hand-written
     * stand-in), asserts the tenant is born without a root, then runs the convergence and asserts
     * the gate query is empty afterwards.</p>
     */
    @Test
    @DisplayName("TC-07: whenTheRealDemoSeedIsReplayed_thenConvergenceClosesTheGateQuery")
    void whenTheRealDemoSeedIsReplayed_thenConvergenceClosesTheGateQuery() throws Exception {
        insertUser(DEMO_ADMIN_USER, "admin@atlas.local");
        executeScript(DEMO_SEED_MIGRATION);

        UUID demoCompanyId = jdbcTemplate.queryForObject(
                "SELECT id FROM company WHERE slug = 'atlas-demo'", UUID.class);
        assertThat(rootCount(demoCompanyId)).isZero();
        assertThat(gateQueryOffenders()).isNotEmpty();

        executeConvergenceMigration();

        assertThat(rootCount(demoCompanyId)).isOne();
        assertThat(gateQueryOffenders()).isEmpty();

        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization",
                                bearerForCompany(DEMO_ADMIN_USER, demoCompanyId,
                                        membershipOf(demoCompanyId), "COMPANY_ADMIN")))
                .andExpect(status().isOk());
    }

    /**
     * Locks the fail-closed contract of step 4 of the convergence: the check is
     * <b>per active administrator</b>, not "the root has some MANAGE grant".
     *
     * <p>Setup deliberately reproduces what a weaker check would accept: the root is created by
     * the migration itself, then MANAGE is granted to a <b>different, non-administrator</b> active
     * subject, leaving the actual tenant administrator without it. The convergence must raise
     * {@code TENANT_ROOT_CONVERGENCE_FAILED} — a root whose administrators cannot manage it is not a
     * usable root, and the Drive would still answer 503 {@code noValidManage}.</p>
     *
     * <p>The two halves are taken from the real migration file (prefix up to the contract block,
     * then the block itself), so the SQL under test is never duplicated in the test.</p>
     */
    @Test
    @DisplayName("TC-08: whenOnlyAnotherSubjectHasManage_thenConvergenceFailsClosed")
    void whenOnlyAnotherSubjectHasManage_thenConvergenceFailsClosed() throws Exception {
        String script = readScript(CONVERGENCE_MIGRATION);
        int contractStart = script.indexOf("DO $converge$");
        assertThat(contractStart).isPositive();
        String work = script.substring(0, contractStart);
        String contract = script.substring(contractStart);
        UUID otherMembership = UUID.fromString("f1000000-0000-4000-8000-000000000031");
        UUID otherUser = UUID.fromString("f1000000-0000-4000-8000-000000000030");

        // One transaction on purpose: the migration scopes itself through a TEMP TABLE
        // (ON COMMIT DROP), so the provisioning half and the contract check must share it.
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbcTemplate.execute(work);
            UUID rootId = jdbcTemplate.queryForObject(
                    "SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT'", UUID.class, SEEDED_COMPANY);
            jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                            + "VALUES (?, 'other@example.invalid', 'Other Member', 'ACTIVE')", otherUser);
            jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                    + "VALUES (?, ?, ?, 'ACTIVE')", otherMembership, SEEDED_COMPANY, otherUser);
            jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                    + "SELECT ?, id FROM role WHERE code = 'COMPANY_MEMBER'", otherMembership);
            // strip the grant the migration wrote for the administrator, then hand MANAGE to
            // somebody else: the root still "has" a MANAGE grant, but not one the admin can use
            jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ? AND resource_id = ? "
                    + "AND subject_user_id = ?", SEEDED_COMPANY, rootId, SEEDED_MEMBERSHIP);
            jdbcTemplate.update("INSERT INTO node_grant "
                            + "(company_id, resource_type, resource_id, subject_user_id, subject_everyone, "
                            + "level, granted_by, grant_origin) "
                            + "VALUES (?, 'FOLDER', ?, ?, FALSE, 4, ?, 'MANUAL')",
                    SEEDED_COMPANY, rootId, otherMembership, SEEDED_ADMIN_USER);
            assertThat(manageGrantsOf(SEEDED_COMPANY, rootId)).doesNotContain(SEEDED_MEMBERSHIP);
            assertThat(manageGrantsOf(SEEDED_COMPANY, rootId)).hasSize(1);

            assertThatThrownBy(() -> jdbcTemplate.execute(contract))
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("TENANT_ROOT_CONVERGENCE_FAILED");
        });
    }

    private List<UUID> manageGrantsOf(UUID companyId, UUID rootId) {
        return jdbcTemplate.queryForList(
                "SELECT subject_user_id FROM node_grant WHERE company_id = ? AND resource_id = ? "
                        + "AND level = 4 AND subject_everyone = FALSE", UUID.class, companyId, rootId);
    }

    private List<String> gateQueryOffenders() {
        return jdbcTemplate.queryForList(GATE_QUERY, String.class);
    }

    private UUID membershipOf(UUID companyId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM company_user WHERE company_id = ?", UUID.class, companyId);
    }

    private void executeConvergenceMigration() {
        executeScript(CONVERGENCE_MIGRATION);
    }

    private void executeScript(String classpathLocation) {
        runScript(readScript(classpathLocation));
    }

    private void runScript(String script) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> jdbcTemplate.execute(script));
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

    private void seedRoles() {
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
    }

    private void seedTenantWithoutRoot(UUID companyId, String slug, String document,
                                       UUID userId, String email, UUID membershipId) {
        insertCompany(companyId, slug, document);
        insertUser(userId, email);
        insertActiveMembership(companyId, userId, membershipId);
        assignCompanyAdmin(membershipId);
    }

    private void seedTenantWithOpenRoot(UUID companyId, String slug, String document,
                                        UUID userId, String email, UUID membershipId, UUID rootId) {
        insertCompany(companyId, slug, document);
        insertUser(userId, email);
        insertActiveMembership(companyId, userId, membershipId);
        assignCompanyAdmin(membershipId);
        jdbcTemplate.update("INSERT INTO folders "
                        + "(id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, TRUE)",
                rootId, companyId, "/" + rootId + "/");
    }

    private void insertCompany(UUID companyId, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                companyId, "Convergence " + slug, "Convergence " + slug, document, slug,
                slug + "@example.invalid");
    }

    private void insertUser(UUID userId, String email) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, email, "Convergence Admin");
    }

    private void insertActiveMembership(UUID companyId, UUID userId, UUID membershipId) {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                + "VALUES (?, ?, ?, 'ACTIVE')", membershipId, companyId, userId);
    }

    private void assignCompanyAdmin(UUID membershipId) {
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                + "SELECT ?, id FROM role WHERE code = 'COMPANY_ADMIN'", membershipId);
    }

    private int rootCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND code = 'ROOT'",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private int totalFolders() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM folders", Integer.class);
        return count == null ? 0 : count;
    }

    private int totalGrants() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM node_grant", Integer.class);
        return count == null ? 0 : count;
    }

    private int historyRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history", Integer.class);
        return count == null ? 0 : count;
    }
}
