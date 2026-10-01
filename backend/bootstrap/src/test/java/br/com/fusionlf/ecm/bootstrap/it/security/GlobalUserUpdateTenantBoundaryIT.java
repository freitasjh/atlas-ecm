package br.com.fusionlf.ecm.bootstrap.it.security;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.sql.Timestamp;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * acl-user-update-cross-tenant (A-1) — {@code PUT /internal/users/{id}}.
 *
 * <p>{@code app_user} is a <b>GLOBAL</b> row: it has no {@code tenant_id}, the tenancy lives in
 * {@code company_user}. {@code UserController} is {@code @TenantScoped} at the class level, but
 * that only demands a <em>resolved</em> {@code company_id} — it never checks that the target
 * belongs to that tenant. {@code UserServiceImpl.update} then resolved the target with a bare
 * {@code repository.findById(id)}, so a {@code COMPANY_ADMIN} of tenant X renamed an
 * {@code app_user} whose only membership was in tenant Y: measured at HTTP 200 with the row
 * changed in the database.</p>
 *
 * <p>Every verdict here is read from {@code app_user} / {@code company_user} in the database
 * through {@code JdbcTemplate} — never from the HTTP response body, never from a mocked
 * service.</p>
 */
class GlobalUserUpdateTenantBoundaryIT extends AbstractIT {

    private static final UUID TENANT_X = UUID.fromString("a2000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_Y = UUID.fromString("a2000000-0000-4000-8000-000000000002");
    private static final UUID ADMIN_X_USER = UUID.fromString("a2000000-0000-4000-8000-000000000011");
    private static final UUID ADMIN_X_MEMBERSHIP = UUID.fromString("a2000000-0000-4000-8000-000000000021");
    private static final UUID ADMIN_Y_USER = UUID.fromString("a2000000-0000-4000-8000-000000000012");
    private static final UUID ADMIN_Y_MEMBERSHIP = UUID.fromString("a2000000-0000-4000-8000-000000000022");
    private static final UUID VICTIM_Y_USER = UUID.fromString("a2000000-0000-4000-8000-000000000013");
    private static final UUID VICTIM_Y_MEMBERSHIP = UUID.fromString("a2000000-0000-4000-8000-000000000023");
    private static final UUID COLLEAGUE_X_USER = UUID.fromString("a2000000-0000-4000-8000-000000000014");
    private static final UUID COLLEAGUE_X_MEMBERSHIP = UUID.fromString("a2000000-0000-4000-8000-000000000024");
    private static final UUID SHARED_USER = UUID.fromString("a2000000-0000-4000-8000-000000000015");
    private static final UUID SHARED_X_MEMBERSHIP = UUID.fromString("a2000000-0000-4000-8000-000000000025");
    private static final UUID SHARED_Y_MEMBERSHIP = UUID.fromString("a2000000-0000-4000-8000-000000000026");
    private static final UUID ORPHAN_USER = UUID.fromString("a2000000-0000-4000-8000-000000000016");
    private static final UUID MISSING_USER = UUID.fromString("a2000000-0000-4000-8000-0000000000ff");

    @BeforeEach
    void seedTwoDisjointTenants() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                + "main_email, address_json) VALUES "
                + "(?, 'Tenant X LTDA', 'Tenant X', 'FX-A2000001', 'tenant-x-a1', 'ACTIVE', 'LEGAL_ENTITY', "
                + "'x-a1@example.invalid', '{}'::jsonb), "
                + "(?, 'Tenant Y LTDA', 'Tenant Y', 'FY-A2000001', 'tenant-y-a1', 'ACTIVE', 'LEGAL_ENTITY', "
                + "'y-a1@example.invalid', '{}'::jsonb)",
                TENANT_X, TENANT_Y);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                        + "(?, 'a1-admin-x@example.invalid', 'Tenant X Admin', 'ACTIVE'), "
                        + "(?, 'a1-admin-y@example.invalid', 'Tenant Y Admin', 'ACTIVE'), "
                        + "(?, 'a1-victim-y@example.invalid', 'Victim Admin', 'ACTIVE'), "
                        + "(?, 'a1-colleague-x@example.invalid', 'Tenant X Colleague', 'ACTIVE'), "
                        + "(?, 'a1-shared@example.invalid', 'Shared Person', 'ACTIVE'), "
                        + "(?, 'a1-orphan@example.invalid', 'No Membership Person', 'ACTIVE')",
                ADMIN_X_USER, ADMIN_Y_USER, VICTIM_Y_USER, COLLEAGUE_X_USER, SHARED_USER, ORPHAN_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES "
                        + "(?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE'), "
                        + "(?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE')",
                ADMIN_X_MEMBERSHIP, TENANT_X, ADMIN_X_USER,
                ADMIN_Y_MEMBERSHIP, TENANT_Y, ADMIN_Y_USER,
                VICTIM_Y_MEMBERSHIP, TENANT_Y, VICTIM_Y_USER,
                COLLEAGUE_X_MEMBERSHIP, TENANT_X, COLLEAGUE_X_USER,
                SHARED_X_MEMBERSHIP, TENANT_X, SHARED_USER,
                SHARED_Y_MEMBERSHIP, TENANT_Y, SHARED_USER);
        grantRole(ADMIN_X_MEMBERSHIP, "COMPANY_ADMIN");
        grantRole(ADMIN_Y_MEMBERSHIP, "COMPANY_ADMIN");
        grantRole(VICTIM_Y_MEMBERSHIP, "COMPANY_MEMBER");
        grantRole(COLLEAGUE_X_MEMBERSHIP, "COMPANY_MEMBER");
        grantRole(SHARED_X_MEMBERSHIP, "COMPANY_MEMBER");
        grantRole(SHARED_Y_MEMBERSHIP, "COMPANY_MEMBER");

        // the fixture is only meaningful if the target really is out of X's reach
        assertThat(activeMembershipsOf(VICTIM_Y_USER, TENANT_X))
                .as("the victim must have no membership in tenant X")
                .isZero();
        assertThat(activeMembershipsOf(ORPHAN_USER, TENANT_X)).isZero();
        assertThat(totalActiveMembershipsOf(ORPHAN_USER)).isZero();
    }

    private void grantRole(UUID companyUserId, String roleCode) {
        UUID roleId = jdbcTemplate.queryForObject("SELECT id FROM role WHERE code = ?", UUID.class, roleCode);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) VALUES (?, ?)",
                companyUserId, roleId);
    }

    // ------------------------------------------------------------------ database probes

    private int activeMembershipsOf(UUID userId, UUID companyId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE user_id = ? AND company_id = ? AND status = 'ACTIVE'",
                Integer.class, userId, companyId);
    }

    private int totalActiveMembershipsOf(UUID userId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE user_id = ? AND status = 'ACTIVE'",
                Integer.class, userId);
    }

    private String nameOf(UUID userId) {
        return jdbcTemplate.queryForObject("SELECT name FROM app_user WHERE id = ?", String.class, userId);
    }

    private Timestamp stampOf(UUID userId) {
        return jdbcTemplate.queryForObject("SELECT updated_at FROM app_user WHERE id = ?",
                Timestamp.class, userId);
    }

    // ------------------------------------------------------------------ tokens

    private String companyAdminOfTenantX() {
        return bearerForCompany(ADMIN_X_USER, TENANT_X, ADMIN_X_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String companyAdminOfTenantY() {
        return bearerForCompany(ADMIN_Y_USER, TENANT_Y, ADMIN_Y_MEMBERSHIP, "COMPANY_ADMIN");
    }

    /** PLATFORM_ADMIN on the very same membership, so only the role differs from the attacker. */
    private String platformAdmin() {
        return bearerForCompany(ADMIN_X_USER, TENANT_X, ADMIN_X_MEMBERSHIP, "PLATFORM_ADMIN");
    }

    private void rename(String token, UUID userId, String newName) throws Exception {
        mockMvc.perform(put("/internal/users/" + userId)
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + newName + "\"}"))
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ the breach, now refused

    @Test
    @DisplayName("COMPANY_ADMIN of X renaming a user of tenant Y is 404 and app_user.name is untouched")
    void whenCompanyAdminRenamesVictimOfOtherTenant_then404AndDatabaseUntouched() throws Exception {
        assertThat(nameOf(VICTIM_Y_USER)).isEqualTo("Victim Admin");

        mockMvc.perform(put("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"HIJACKED-BY-TENANT-X\"}"))
                .andExpect(status().isNotFound());

        assertThat(nameOf(VICTIM_Y_USER))
                .as("app_user.name must not be written by a refused cross-tenant rename")
                .isEqualTo("Victim Admin");
    }

    @Test
    @DisplayName("a target with NO membership in any tenant is refused for a COMPANY_ADMIN")
    void whenTargetHasNoMembershipAtAll_thenRefused() throws Exception {
        assertThat(totalActiveMembershipsOf(ORPHAN_USER)).isZero();

        mockMvc.perform(put("/internal/users/" + ORPHAN_USER)
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"HIJACKED-ORPHAN\"}"))
                .andExpect(status().isNotFound());

        assertThat(nameOf(ORPHAN_USER)).isEqualTo("No Membership Person");
    }

    @Test
    @DisplayName("the refusal happens BEFORE any write: updated_at never moves")
    void whenCrossTenantRenameRefused_thenNoWriteAtAll() throws Exception {
        Timestamp stampBefore = stampOf(VICTIM_Y_USER);

        mockMvc.perform(put("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"SHOULD-NOT-APPLY\"}"))
                .andExpect(status().isNotFound());

        assertThat(stampOf(VICTIM_Y_USER))
                .as("an UPDATE that ran, even writing the same value, would move updated_at")
                .isEqualTo(stampBefore);
        assertThat(nameOf(VICTIM_Y_USER)).isEqualTo("Victim Admin");
    }

    // ------------------------------------------------------------------ anti-oracle

    @Test
    @DisplayName("cross-tenant refusal is byte-identical to 'does not exist': no existence oracle")
    void whenCrossTenant_thenResponseIndistinguishableFromMissing() throws Exception {
        String crossTenant = mockMvc.perform(put("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"probe\"}"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        String missing = mockMvc.perform(put("/internal/users/" + MISSING_USER)
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"probe\"}"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(crossTenant)
                .as("a 404 whose body names the existing row would let a tenant enumerate other tenants")
                .isEqualTo(missing);
        assertThat(nameOf(VICTIM_Y_USER))
                .as("neither probe may have written anything")
                .isEqualTo("Victim Admin");
    }

    // ------------------------------------------------------------------ the legitimate path survives

    @Test
    @DisplayName("COMPANY_ADMIN of X still renames a member of its OWN tenant, and the DB shows it")
    void whenCompanyAdminRenamesMemberOfOwnTenant_then200AndDatabaseChanged() throws Exception {
        assertThat(activeMembershipsOf(COLLEAGUE_X_USER, TENANT_X)).isPositive();

        rename(companyAdminOfTenantX(), COLLEAGUE_X_USER, "Colleague Renamed By X");

        assertThat(nameOf(COLLEAGUE_X_USER))
                .as("the in-tenant rename is the capability the fix must not take away")
                .isEqualTo("Colleague Renamed By X");
    }

    @Test
    @DisplayName("a person who belongs to SEVERAL tenants is updatable by ANY of them")
    void whenTargetBelongsToSeveralTenants_thenUpdatableFromEither() throws Exception {
        assertThat(totalActiveMembershipsOf(SHARED_USER))
                .as("the fixture must really be multi-tenant")
                .isEqualTo(2);

        rename(companyAdminOfTenantX(), SHARED_USER, "Renamed By Tenant X");
        assertThat(nameOf(SHARED_USER)).isEqualTo("Renamed By Tenant X");

        rename(companyAdminOfTenantY(), SHARED_USER, "Renamed By Tenant Y");
        assertThat(nameOf(SHARED_USER))
                .as("an over-strict filter would break exactly here: the second tenant")
                .isEqualTo("Renamed By Tenant Y");
    }

    @Test
    @DisplayName("COMPANY_ADMIN of Y still renames its own member, the victim included")
    void whenOwningTenantRenamesItsOwnMember_then200AndDatabaseChanged() throws Exception {
        rename(companyAdminOfTenantY(), VICTIM_Y_USER, "Renamed By Owning Tenant Y");

        assertThat(nameOf(VICTIM_Y_USER)).isEqualTo("Renamed By Owning Tenant Y");
    }

    // ------------------------------------------------------------------ the platform keeps global reach

    @Test
    @DisplayName("PLATFORM_ADMIN keeps global reach over app_user, another tenant included")
    void whenPlatformAdminRenamesUserOfAnotherTenant_then200AndDatabaseChanged() throws Exception {
        rename(platformAdmin(), VICTIM_Y_USER, "Renamed By Platform");

        assertThat(nameOf(VICTIM_Y_USER))
                .as("USER_BLOCK_GLOBAL already reserved global reach on app_user to the platform")
                .isEqualTo("Renamed By Platform");
    }

    @Test
    @DisplayName("PLATFORM_ADMIN can still fix an app_user that belongs to no tenant at all")
    void whenPlatformAdminRenamesOrphan_then200AndDatabaseChanged() throws Exception {
        assertThat(totalActiveMembershipsOf(ORPHAN_USER)).isZero();

        rename(platformAdmin(), ORPHAN_USER, "Fixed By Platform");

        assertThat(nameOf(ORPHAN_USER)).isEqualTo("Fixed By Platform");
    }

    // ------------------------------------------------------------------ neighbours were not narrowed

    @Test
    @DisplayName("the tenant-scoped company-user update is untouched and still writes app_user.name")
    void whenTenantScopedUpdate_thenStillAllowedAndStillWritesGlobalName() throws Exception {
        mockMvc.perform(put("/internal/company-users/" + COLLEAGUE_X_MEMBERSHIP)
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed Through Company User\"}"))
                .andExpect(status().isOk());

        assertThat(nameOf(COLLEAGUE_X_USER))
                .as("PUT /internal/company-users/{id} is the tenant-scoped path and must keep working")
                .isEqualTo("Renamed Through Company User");
    }

    @Test
    @DisplayName("the tenant-scoped path still refuses another tenant's membership, unchanged")
    void whenTenantScopedUpdateOnOtherTenant_thenStillRefused() throws Exception {
        mockMvc.perform(put("/internal/company-users/" + VICTIM_Y_MEMBERSHIP)
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hijacked\"}"))
                .andExpect(status().isNotFound());

        assertThat(nameOf(VICTIM_Y_USER)).isEqualTo("Victim Admin");
    }

    @Test
    @DisplayName("a refused rename leaves the victim's tenancy exactly as it was")
    void whenCrossTenantRenameRefused_thenNoCrossTenantSideEffectOnMembership() throws Exception {
        mockMvc.perform(put("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", companyAdminOfTenantX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hijacked\"}"))
                .andExpect(status().isNotFound());

        assertThat(activeMembershipsOf(VICTIM_Y_USER, TENANT_X)).isZero();
        assertThat(totalActiveMembershipsOf(VICTIM_Y_USER))
                .as("the victim is not adopted into, nor evicted from, any tenant")
                .isEqualTo(1);
    }
}