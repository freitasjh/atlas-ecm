package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.accesscontrol.impl.service.AclMembershipStatusProvider;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockBackfillReport;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockBackfillResult;
import br.com.fusionlf.ecm.identity.api.service.GlobalBlockBackfillService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SPEC B — the global block cascades, with provenance, and converges history.
 *
 * <p>{@code app_user.status <> ACTIVE} implies no {@code ACTIVE} membership in any tenant.
 * The runtime path ({@code POST /internal/users/{id}/block-global}) suspends every
 * {@code ACTIVE} membership with {@code GLOBAL_BLOCK}; the convergence path
 * ({@code GlobalBlockBackfillService}) does the same for pre-existing debt, but only after a
 * human has read the dry-run report. Every verdict is read from the database — never from a
 * response body, never from a mock.</p>
 *
 * <p>Out of scope on purpose: the P0 root latch, {@code RootAccessStateReaderImpl},
 * {@code RootWriteGuard} and the {@code node_grant} writers are never touched here — no test
 * below asserts anything about folders or grants, and the cascade publishes no
 * {@code TenantAdminAssigned}.</p>
 */
class GlobalBlockCascadeIT extends AbstractIT {

    private static final UUID TENANT_X = UUID.fromString("c1000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_Y = UUID.fromString("c1000000-0000-4000-8000-000000000002");
    private static final UUID PLATFORM_USER = UUID.fromString("c1000000-0000-4000-8000-000000000011");
    private static final UUID PLATFORM_MEMBERSHIP = UUID.fromString("c1000000-0000-4000-8000-000000000021");
    private static final UUID VICTIM_USER = UUID.fromString("c1000000-0000-4000-8000-000000000012");
    private static final UUID VICTIM_X = UUID.fromString("c1000000-0000-4000-8000-000000000022");
    private static final UUID VICTIM_Y = UUID.fromString("c1000000-0000-4000-8000-000000000032");
    private static final UUID WITNESS_USER = UUID.fromString("c1000000-0000-4000-8000-000000000013");
    private static final UUID WITNESS_X = UUID.fromString("c1000000-0000-4000-8000-000000000023");
    private static final UUID WITNESS_Y_SUSPENDED = UUID.fromString("c1000000-0000-4000-8000-000000000033");
    private static final UUID DEBT_USER = UUID.fromString("c1000000-0000-4000-8000-000000000014");
    private static final UUID DEBT_X = UUID.fromString("c1000000-0000-4000-8000-000000000024");
    private static final UUID DEBT_Y = UUID.fromString("c1000000-0000-4000-8000-000000000034");

    private static final String VICTIM_EMAIL = "cascade-victim@example.invalid";
    private static final String VICTIM_PASSWORD = "Secret123";

    @Autowired
    private GlobalBlockBackfillService backfillService;

    @Autowired
    private AclMembershipStatusProvider membershipStatusProvider;

    @BeforeEach
    void seedCascadeFixture() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                + "main_email, address_json) VALUES "
                + "(?, 'Cascade X LTDA', 'Cascade X', 'CX000000000001', 'cascade-x', 'ACTIVE', 'LEGAL_ENTITY', "
                + "'cascade-x@example.invalid', '{}'::jsonb), "
                + "(?, 'Cascade Y LTDA', 'Cascade Y', 'CY000000000001', 'cascade-y', 'ACTIVE', 'LEGAL_ENTITY', "
                + "'cascade-y@example.invalid', '{}'::jsonb)",
                TENANT_X, TENANT_Y);
        String hash = new BCryptPasswordEncoder().encode(VICTIM_PASSWORD);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status, password_hash) VALUES "
                + "(?, 'cascade-platform@example.invalid', 'Cascade Platform', 'ACTIVE', NULL), "
                + "(?, ?, 'Cascade Victim', 'ACTIVE', ?), "
                + "(?, 'cascade-witness@example.invalid', 'Cascade Witness', 'ACTIVE', NULL)",
                PLATFORM_USER, VICTIM_USER, VICTIM_EMAIL, hash, WITNESS_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) VALUES "
                + "(?, ?, ?, 'ACTIVE', NULL), "
                + "(?, ?, ?, 'ACTIVE', NULL), (?, ?, ?, 'ACTIVE', NULL), "
                + "(?, ?, ?, 'ACTIVE', NULL), (?, ?, ?, 'SUSPENDED', 'GLOBAL_BLOCK')",
                PLATFORM_MEMBERSHIP, TENANT_X, PLATFORM_USER,
                VICTIM_X, TENANT_X, VICTIM_USER, VICTIM_Y, TENANT_Y, VICTIM_USER,
                WITNESS_X, TENANT_X, WITNESS_USER, WITNESS_Y_SUSPENDED, TENANT_Y, WITNESS_USER);
        grantRole(PLATFORM_MEMBERSHIP, "PLATFORM_ADMIN");
        grantRole(VICTIM_X, "COMPANY_MEMBER");
        grantRole(VICTIM_Y, "COMPANY_MEMBER");
        grantRole(WITNESS_X, "COMPANY_MEMBER");
    }

    private void grantRole(UUID companyUserId, String roleCode) {
        UUID roleId = jdbcTemplate.queryForObject("SELECT id FROM role WHERE code = ?", UUID.class, roleCode);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) VALUES (?, ?)",
                companyUserId, roleId);
    }

    private String platformAdmin() {
        return bearerForCompany(PLATFORM_USER, TENANT_X, PLATFORM_MEMBERSHIP, "PLATFORM_ADMIN");
    }

    private String membershipStatus(UUID membershipId) {
        return jdbcTemplate.queryForObject("SELECT status FROM company_user WHERE id = ?",
                String.class, membershipId);
    }

    private String suspensionSource(UUID membershipId) {
        return jdbcTemplate.queryForObject("SELECT suspension_source FROM company_user WHERE id = ?",
                String.class, membershipId);
    }

    private long auditCountForUser(UUID userId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM identity_global_block_audit WHERE user_id = ?", Long.class, userId);
    }

    @Test
    @DisplayName("block-global suspends every ACTIVE membership in every tenant with GLOBAL_BLOCK + audit")
    void whenPlatformBlocksGlobal_thenCascadeSuspendsAllActiveWithProvenanceAndAudit() throws Exception {
        mockMvc.perform(post("/internal/users/" + VICTIM_USER + "/block-global")
                        .header("Authorization", platformAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"platform decision\"}"))
                .andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?",
                String.class, VICTIM_USER)).isEqualTo("BLOCKED_GLOBAL");
        assertThat(membershipStatus(VICTIM_X)).isEqualTo("SUSPENDED");
        assertThat(membershipStatus(VICTIM_Y)).isEqualTo("SUSPENDED");
        assertThat(suspensionSource(VICTIM_X)).isEqualTo("GLOBAL_BLOCK");
        assertThat(suspensionSource(VICTIM_Y)).isEqualTo("GLOBAL_BLOCK");

        List<String> actions = jdbcTemplate.queryForList(
                "SELECT DISTINCT action FROM identity_global_block_audit WHERE user_id = ?",
                String.class, VICTIM_USER);
        assertThat(actions).containsExactly("IDENTITY_GLOBAL_BLOCK");
        List<String> origins = jdbcTemplate.queryForList(
                "SELECT DISTINCT origin FROM identity_global_block_audit WHERE user_id = ?",
                String.class, VICTIM_USER);
        assertThat(origins).containsExactly("RUNTIME");
        List<UUID> tenants = jdbcTemplate.queryForList(
                "SELECT company_id FROM identity_global_block_audit WHERE user_id = ? ORDER BY company_id",
                UUID.class, VICTIM_USER);
        assertThat(tenants).containsExactly(TENANT_X, TENANT_Y);
        assertThat(auditCountForUser(WITNESS_USER)).isZero();

        assertThat(membershipStatusProvider.isActive(TENANT_X, VICTIM_X)).isFalse();
        assertThat(membershipStatusProvider.isActive(TENANT_Y, VICTIM_Y)).isFalse();
    }

    @Test
    @DisplayName("already-SUSPENDED rows keep their provenance and gain no audit row")
    void whenMembershipAlreadySuspended_thenNeverRemarkedAndNoAudit() throws Exception {
        assertThat(suspensionSource(WITNESS_Y_SUSPENDED)).isEqualTo("GLOBAL_BLOCK");

        mockMvc.perform(post("/internal/users/" + VICTIM_USER + "/block-global")
                        .header("Authorization", platformAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent());

        assertThat(membershipStatus(WITNESS_Y_SUSPENDED)).isEqualTo("SUSPENDED");
        assertThat(suspensionSource(WITNESS_Y_SUSPENDED))
                .as("the cascade must not remark nor re-audit a row it did not transition")
                .isEqualTo("GLOBAL_BLOCK");
        assertThat(auditCountForUser(WITNESS_USER)).isZero();
    }

    @Test
    @DisplayName("unblock-global restores the account only; memberships stay SUSPENDED")
    void whenPlatformUnblocksGlobal_thenAccountOnlyAndMembershipsStaySuspended() throws Exception {
        mockMvc.perform(post("/internal/users/" + VICTIM_USER + "/block-global")
                        .header("Authorization", platformAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent());
        long auditsAfterBlock = auditCountForUser(VICTIM_USER);
        assertThat(auditsAfterBlock).isEqualTo(2);

        mockMvc.perform(post("/internal/users/" + VICTIM_USER + "/unblock-global")
                        .header("Authorization", platformAdmin()))
                .andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?",
                String.class, VICTIM_USER)).isEqualTo("ACTIVE");
        assertThat(membershipStatus(VICTIM_X)).isEqualTo("SUSPENDED");
        assertThat(membershipStatus(VICTIM_Y)).isEqualTo("SUSPENDED");
        assertThat(auditCountForUser(VICTIM_USER))
                .as("unblocking appends no audit and restores no membership")
                .isEqualTo(auditsAfterBlock);
    }

    @Test
    @DisplayName("a cascaded user cannot log in: the account and every membership deny")
    void whenUserCascaded_thenLoginDenied() throws Exception {
        mockMvc.perform(post("/internal/users/" + VICTIM_USER + "/block-global")
                        .header("Authorization", platformAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + VICTIM_EMAIL + "\",\"password\":\"" + VICTIM_PASSWORD + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("backfill is report-first: dry-run reads debt, apply converges per company, resume by cursor")
    void whenBackfillRuns_thenDryRunFirstApplyPerCompanyCursorResumes() {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                + "(?, 'cascade-debt@example.invalid', 'Cascade Debt', 'BLOCKED_GLOBAL')", DEBT_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES "
                + "(?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE')",
                DEBT_X, TENANT_X, DEBT_USER, DEBT_Y, TENANT_Y, DEBT_USER);

        GlobalBlockBackfillReport report = backfillService.dryRun();
        assertThat(report.totalMemberships()).isEqualTo(2);
        assertThat(report.totalCompanies()).isEqualTo(2);
        assertThat(auditCountForUser(DEBT_USER))
                .as("dry-run writes nothing, not even audit")
                .isZero();
        assertThat(membershipStatus(DEBT_X)).isEqualTo("ACTIVE");

        GlobalBlockBackfillResult first = backfillService.applyNextChunk(null, 1);
        assertThat(first.processedCompanies()).isOne();
        assertThat(first.suspendedMemberships()).isOne();
        assertThat(first.done()).isFalse();
        assertThat(first.nextCursor()).isNotNull();

        GlobalBlockBackfillResult second = backfillService.applyNextChunk(first.nextCursor(), 1);
        assertThat(second.processedCompanies()).isOne();
        assertThat(second.done()).isTrue();

        assertThat(membershipStatus(DEBT_X)).isEqualTo("SUSPENDED");
        assertThat(membershipStatus(DEBT_Y)).isEqualTo("SUSPENDED");
        assertThat(suspensionSource(DEBT_X)).isEqualTo("GLOBAL_BLOCK");
        assertThat(suspensionSource(DEBT_Y)).isEqualTo("GLOBAL_BLOCK");
        List<String> origins = jdbcTemplate.queryForList(
                "SELECT DISTINCT origin FROM identity_global_block_audit WHERE user_id = ?",
                String.class, DEBT_USER);
        assertThat(origins).containsExactly("BACKFILL");

        assertThat(backfillService.dryRun().isClean()).isTrue();

        GlobalBlockBackfillResult replay = backfillService.applyNextChunk(null, 10);
        assertThat(replay.processedCompanies()).isZero();
        assertThat(replay.suspendedMemberships()).isZero();
        assertThat(replay.done()).isTrue();
        assertThat(auditCountForUser(DEBT_USER))
                .as("a replay after convergence is a no-op: backfill is idempotent")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("A-2: the durable audit instant is TIMESTAMPTZ, so it never loses the offset")
    void whenAuditTableIsMapped_thenOccurredAtIsTimestamptz() {
        String dataType = jdbcTemplate.queryForObject(
                "SELECT data_type FROM information_schema.columns "
                        + "WHERE table_name = 'identity_global_block_audit' AND column_name = 'occurred_at'",
                String.class);
        assertThat(dataType)
                .as("occurred_at must be an absolute point on the timeline: `Instant` over "
                        + "`TIMESTAMPTZ`, matching the sibling event `IdentityGlobalBlock`")
                .isEqualTo("timestamp with time zone");
    }

    @Test
    @DisplayName("C-2: a tenant admin can REMOVE a globally-suspended membership; provenance is cleared, not contradicted")
    void whenTenantRemovesSuspendedMembership_thenRemovedAndProvenanceCleared() throws Exception {
        mockMvc.perform(post("/internal/users/" + VICTIM_USER + "/block-global")
                        .header("Authorization", platformAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent());
        assertThat(membershipStatus(VICTIM_X)).isEqualTo("SUSPENDED");
        assertThat(suspensionSource(VICTIM_X)).isEqualTo("GLOBAL_BLOCK");

        // A tenant admin of X removes the (already suspended) membership. Without clearing the
        // provenance on the way out of SUSPENDED, the conjunctive CHECK rejects the update with
        // 23514 and the endpoint would answer 400 — a regression the CHECK must not introduce.
        mockMvc.perform(delete("/internal/company-users/" + VICTIM_X)
                        .header("Authorization", bearerForCompany(
                                PLATFORM_USER, TENANT_X, PLATFORM_MEMBERSHIP, "COMPANY_ADMIN")))
                .andExpect(status().isNoContent());

        assertThat(membershipStatus(VICTIM_X)).isEqualTo("REMOVED");
        assertThat(suspensionSource(VICTIM_X))
                .as("REMOVED is not SUSPENDED: the column must be NULL, not a contradicting value")
                .isNull();
    }
}
