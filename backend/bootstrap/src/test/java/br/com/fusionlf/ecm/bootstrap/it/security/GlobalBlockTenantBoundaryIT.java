package br.com.fusionlf.ecm.bootstrap.it.security;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * acl-block-global-tenant-boundary — {@code app_user} is a GLOBAL row (it has no
 * {@code tenant_id}; tenancy lives in {@code company_user}), so blocking it affects every
 * tenant the person belongs to. {@code POST /internal/users/{id}/block-global} and
 * {@code .../unblock-global} used to require {@code USER_BLOCK}, which is granted to
 * {@code COMPANY_ADMIN}: a {@code COMPANY_ADMIN} of tenant X could therefore block globally
 * an {@code app_user} whose only membership was in tenant Y.
 *
 * <p>Every verdict is read from {@code app_user.status} in the database through
 * {@code JdbcTemplate} — never from the HTTP response body, and never from a mocked service.</p>
 */
class GlobalBlockTenantBoundaryIT extends AbstractIT {

    private static final UUID TENANT_X = UUID.fromString("f1000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_Y = UUID.fromString("f1000000-0000-4000-8000-000000000002");
    private static final UUID ADMIN_X_USER = UUID.fromString("f1000000-0000-4000-8000-000000000011");
    private static final UUID ADMIN_X_MEMBERSHIP = UUID.fromString("f1000000-0000-4000-8000-000000000021");
    private static final UUID VICTIM_Y_USER = UUID.fromString("f1000000-0000-4000-8000-000000000012");
    private static final UUID VICTIM_Y_MEMBERSHIP = UUID.fromString("f1000000-0000-4000-8000-000000000022");
    private static final UUID COLLEAGUE_X_USER = UUID.fromString("f1000000-0000-4000-8000-000000000013");
    private static final UUID COLLEAGUE_X_MEMBERSHIP = UUID.fromString("f1000000-0000-4000-8000-000000000023");

    @BeforeEach
    void seedTwoDisjointTenants() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                + "main_email, address_json) VALUES "
                + "(?, 'Tenant X LTDA', 'Tenant X', 'FX000000000001', 'tenant-x-repro', 'ACTIVE', 'LEGAL_ENTITY', "
                + "'tenant-x-repro@example.invalid', '{}'::jsonb), "
                + "(?, 'Tenant Y LTDA', 'Tenant Y', 'FY000000000001', 'tenant-y-repro', 'ACTIVE', 'LEGAL_ENTITY', "
                +                 "'tenant-y-repro@example.invalid', '{}'::jsonb)",
                TENANT_X, TENANT_Y);
        // ADR-022 rev.3: unblocking a membership now provisions its personal folder in the same
        // transaction, so the fixture tenant needs its physical root (the root every real tenant is
        // born with since BE-04).
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', '/', 0, FALSE), "
                        + "(?, ?, NULL, 'ROOT', 'Raiz', '/', 0, FALSE)",
                UUID.randomUUID(), TENANT_X, UUID.randomUUID(), TENANT_Y);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                + "(?, 'tenant-x-admin-repro@example.invalid', 'Tenant X Admin', 'ACTIVE'), "
                + "(?, 'victim-y-repro@example.invalid', 'Tenant Y Victim', 'ACTIVE'), "
                + "(?, 'tenant-x-colleague-repro@example.invalid', 'Tenant X Colleague', 'ACTIVE')",
                ADMIN_X_USER, VICTIM_Y_USER, COLLEAGUE_X_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES "
                + "(?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE')",
                ADMIN_X_MEMBERSHIP, TENANT_X, ADMIN_X_USER,
                VICTIM_Y_MEMBERSHIP, TENANT_Y, VICTIM_Y_USER,
                COLLEAGUE_X_MEMBERSHIP, TENANT_X, COLLEAGUE_X_USER);
        grantRole(ADMIN_X_MEMBERSHIP, "COMPANY_ADMIN");
        grantRole(VICTIM_Y_MEMBERSHIP, "COMPANY_ADMIN");
        grantRole(COLLEAGUE_X_MEMBERSHIP, "COMPANY_MEMBER");

        assertThat(victimStatus()).isEqualTo("ACTIVE");
        assertThat(victimMembershipCount()).isZero();
    }

    private void grantRole(UUID companyUserId, String roleCode) {
        UUID roleId = jdbcTemplate.queryForObject("SELECT id FROM role WHERE code = ?", UUID.class, roleCode);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) VALUES (?, ?)",
                companyUserId, roleId);
    }

    /** The victim app_user has no membership in tenant X: it is a pure cross-tenant target. */
    private int victimMembershipCount() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE user_id = ? AND company_id = ? AND status = 'ACTIVE'",
                Integer.class, VICTIM_Y_USER, TENANT_X);
    }

    private String victimStatus() {
        return jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, VICTIM_Y_USER);
    }

    private String membershipStatus(UUID companyUserId) {
        return jdbcTemplate.queryForObject("SELECT status FROM company_user WHERE id = ?",
                String.class, companyUserId);
    }

    private long revocationEventCount() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-revocation'", Long.class);
    }

    private String companyAdminOfTenantX() {
        return bearerForCompany(ADMIN_X_USER, TENANT_X, ADMIN_X_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String platformAdmin() {
        return bearerForCompany(ADMIN_X_USER, TENANT_X, ADMIN_X_MEMBERSHIP, "PLATFORM_ADMIN");
    }

    // ------------------------------------------------------------------ the breach, now refused

    @Test
    @DisplayName("COMPANY_ADMIN -> block-global is 403 and the global status is untouched in the database")
    void whenCompanyAdminBlocksGlobal_then403AndDatabaseUntouched() throws Exception {
        String before = victimStatus();

        mockMvc.perform(post("/internal/users/" + VICTIM_Y_USER + "/block-global")
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"cross-tenant\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        assertThat(victimStatus())
                .as("app_user.status must not be written by a refused block-global")
                .isEqualTo(before)
                .isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("COMPANY_ADMIN -> unblock-global is 403 and the global status is untouched in the database")
    void whenCompanyAdminUnblocksGlobal_then403AndDatabaseUntouched() throws Exception {
        jdbcTemplate.update("UPDATE app_user SET status = 'BLOCKED_GLOBAL' WHERE id = ?", VICTIM_Y_USER);
        assertThat(victimStatus()).isEqualTo("BLOCKED_GLOBAL");

        mockMvc.perform(post("/internal/users/" + VICTIM_Y_USER + "/unblock-global")
                        .header("Authorization", companyAdminOfTenantX()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        assertThat(victimStatus())
                .as("app_user.status must not be written by a refused unblock-global")
                .isEqualTo("BLOCKED_GLOBAL");
    }

    @Test
    @DisplayName("the refusal happens BEFORE any write: no row is touched and no event is published")
    void whenCompanyAdminBlocked_thenNoWriteAndNoEventPublished() throws Exception {
        jdbcTemplate.update("UPDATE app_user SET status = 'BLOCKED_GLOBAL', updated_at = now() WHERE id = ?",
                VICTIM_Y_USER);
        java.sql.Timestamp stampBefore = jdbcTemplate.queryForObject(
                "SELECT updated_at FROM app_user WHERE id = ?", java.sql.Timestamp.class, VICTIM_Y_USER);
        long eventsBefore = revocationEventCount();

        mockMvc.perform(post("/internal/users/" + VICTIM_Y_USER + "/unblock-global")
                        .header("Authorization", companyAdminOfTenantX()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/internal/users/" + VICTIM_Y_USER + "/block-global")
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        java.sql.Timestamp stampAfter = jdbcTemplate.queryForObject(
                "SELECT updated_at FROM app_user WHERE id = ?", java.sql.Timestamp.class, VICTIM_Y_USER);
        assertThat(stampAfter)
                .as("updated_at untouched proves the UPDATE statement never ran")
                .isEqualTo(stampBefore);
        assertThat(victimStatus()).isEqualTo("BLOCKED_GLOBAL");
        assertThat(revocationEventCount())
                .as("no domain event may be published by a refused request")
                .isEqualTo(eventsBefore);
    }

    // ------------------------------------------------------------------ the platform still works

    @Test
    @DisplayName("PLATFORM_ADMIN -> block-global still succeeds and the database reflects it")
    void whenPlatformAdminBlocksGlobal_thenSuccessAndDatabaseChanged() throws Exception {
        mockMvc.perform(post("/internal/users/" + VICTIM_Y_USER + "/block-global")
                        .header("Authorization", platformAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"platform\"}"))
                .andExpect(status().isNoContent());

        assertThat(victimStatus())
                .as("the platform must keep the capability the fix is not allowed to take away")
                .isEqualTo("BLOCKED_GLOBAL");
    }

    @Test
    @DisplayName("PLATFORM_ADMIN -> unblock-global still succeeds and the database reflects it")
    void whenPlatformAdminUnblocksGlobal_thenSuccessAndDatabaseChanged() throws Exception {
        jdbcTemplate.update("UPDATE app_user SET status = 'BLOCKED_GLOBAL' WHERE id = ?", VICTIM_Y_USER);

        mockMvc.perform(post("/internal/users/" + VICTIM_Y_USER + "/unblock-global")
                        .header("Authorization", platformAdmin()))
                .andExpect(status().isNoContent());

        assertThat(victimStatus()).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("PLATFORM_ADMIN keeps both endpoints: block then unblock round-trips through the database")
    void whenPlatformAdminRoundTrips_thenBothEndsWriteThrough() throws Exception {
        mockMvc.perform(post("/internal/users/" + VICTIM_Y_USER + "/block-global")
                        .header("Authorization", platformAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent());
        assertThat(victimStatus()).isEqualTo("BLOCKED_GLOBAL");

        mockMvc.perform(post("/internal/users/" + VICTIM_Y_USER + "/unblock-global")
                        .header("Authorization", platformAdmin()))
                .andExpect(status().isNoContent());
        assertThat(victimStatus()).isEqualTo("ACTIVE");
    }

    // ------------------------------------------------------------------ the grant was NOT narrowed

    @Test
    @DisplayName("USER_BLOCK on company-users is intact: COMPANY_ADMIN still blocks a member of its OWN tenant")
    void whenCompanyAdminBlocksOwnTenantMember_thenStillAllowed() throws Exception {
        assertThat(membershipStatus(COLLEAGUE_X_MEMBERSHIP)).isEqualTo("ACTIVE");

        mockMvc.perform(post("/internal/company-users/" + COLLEAGUE_X_MEMBERSHIP + "/block")
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"in tenant\"}"))
                .andExpect(status().isOk());

        assertThat(membershipStatus(COLLEAGUE_X_MEMBERSHIP))
                .as("USER_BLOCK must keep granting the tenant-scoped block to COMPANY_ADMIN")
                .isEqualTo("BLOCKED");

        mockMvc.perform(post("/internal/company-users/" + COLLEAGUE_X_MEMBERSHIP + "/unblock")
                        .header("Authorization", companyAdminOfTenantX()))
                .andExpect(status().isOk());
        assertThat(membershipStatus(COLLEAGUE_X_MEMBERSHIP)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("PLATFORM_ADMIN keeps USER_BLOCK on the tenant-scoped company-user block too")
    void whenPlatformAdminBlocksCompanyUser_thenStillAllowed() throws Exception {
        mockMvc.perform(post("/internal/company-users/" + COLLEAGUE_X_MEMBERSHIP + "/block")
                        .header("Authorization", platformAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        assertThat(membershipStatus(COLLEAGUE_X_MEMBERSHIP)).isEqualTo("BLOCKED");
    }

    @Test
    @DisplayName("COMPANY_ADMIN still cannot touch another tenant's company_user (unchanged tenancy)")
    void whenCompanyAdminBlocksOtherTenantMember_thenStillRefused() throws Exception {
        assertThat(membershipStatus(VICTIM_Y_MEMBERSHIP)).isEqualTo("ACTIVE");

        mockMvc.perform(post("/internal/company-users/" + VICTIM_Y_MEMBERSHIP + "/block")
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());

        assertThat(membershipStatus(VICTIM_Y_MEMBERSHIP)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("the refused global block leaves the tenancy of the victim membership intact")
    void whenGlobalBlockRefused_thenNoCrossTenantSideEffectOnMembership() throws Exception {
        mockMvc.perform(post("/internal/users/" + VICTIM_Y_USER + "/block-global")
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        assertThat(membershipStatus(VICTIM_Y_MEMBERSHIP)).isEqualTo("ACTIVE");
        assertThat(victimMembershipCount()).isZero();
    }
}
