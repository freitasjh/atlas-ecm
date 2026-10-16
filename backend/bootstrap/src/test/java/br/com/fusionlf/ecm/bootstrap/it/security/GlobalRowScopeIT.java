package br.com.fusionlf.ecm.bootstrap.it.security;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * acl-global-row-scope (A-2 + A-3 + the unified scope guard) — {@code /internal/users/**} and
 * {@code /internal/companies/**}.
 *
 * <p><b>app_user</b> and <b>company</b> are GLOBAL rows: neither carries a {@code tenant_id};
 * the tenancy lives in {@code company_user} (for a person) and in the caller's own
 * {@code company_id} claim (for a company). Measured before the fix, with tokens minted by the
 * product itself and every verdict read back out of the database:</p>
 * <ul>
 *   <li>A-2: {@code COMPANY_ADMIN(X)} read the whole DTO — name, e-mail, username, status,
 *       createdAt — of an {@code app_user} whose only membership was in tenant Y, at HTTP 200;
 *       and {@code GET /internal/users/filter} paged the entire global table.</li>
 *   <li>A-3: {@code COMPANY_ADMIN(X)} created an {@code app_user} with <b>zero</b> memberships
 *       at HTTP 201 — a global row no tenant can see and nobody but the platform can manage.</li>
 *   <li>grafia 3: {@code checkIdor} answered <b>403 with the probed id</b> instead of the 404
 *       anti-oracle, and did not raise at all when the caller had no tenant context.</li>
 * </ul>
 *
 * <p>Every assertion here is either a status + a <b>field-by-field</b> check that no PII escaped,
 * or a read straight out of {@code app_user} / {@code company_user} / {@code company}. A test that
 * merely asserted "not 200" would pass with a validation error, so none does.</p>
 */
class GlobalRowScopeIT extends AbstractIT {

    private static final UUID TENANT_X = UUID.fromString("b3000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_Y = UUID.fromString("b3000000-0000-4000-8000-000000000002");
    private static final UUID ADMIN_X_USER = UUID.fromString("b3000000-0000-4000-8000-000000000011");
    private static final UUID ADMIN_X_MEMBERSHIP = UUID.fromString("b3000000-0000-4000-8000-000000000021");
    private static final UUID VICTIM_Y_USER = UUID.fromString("b3000000-0000-4000-8000-000000000012");
    private static final UUID COLLEAGUE_X_USER = UUID.fromString("b3000000-0000-4000-8000-000000000013");
    private static final UUID COLLEAGUE_X_MEMBERSHIP = UUID.fromString("b3000000-0000-4000-8000-000000000023");
    private static final UUID MULTI_USER = UUID.fromString("b3000000-0000-4000-8000-000000000014");
    private static final UUID ORPHAN_USER = UUID.fromString("b3000000-0000-4000-8000-000000000015");
    private static final UUID MISSING = UUID.fromString("b3000000-0000-4000-8000-0000000000ff");

    private static final String VICTIM_NAME = "Victim Y Confidential Name";
    private static final String VICTIM_EMAIL = "b3-victim-y@example.invalid";
    private static final String VICTIM_USERNAME = "b3_victim_y";
    private static final String ORPHAN_EMAIL = "b3-orphan@example.invalid";

    @BeforeEach
    void seedTwoDisjointTenants() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                + "main_email, address_json) VALUES "
                + "(?, 'Scope X LTDA', 'Scope X Confidential', 'FX-B3000001', 'scope-x-b3', 'ACTIVE', "
                + "'LEGAL_ENTITY', 'sx-b3@example.invalid', '{}'::jsonb), "
                + "(?, 'Scope Y LTDA', 'Scope Y Confidential', 'FY-B3000001', 'scope-y-b3', 'ACTIVE', "
                +                 "'LEGAL_ENTITY', 'sy-b3@example.invalid', '{}'::jsonb)",
                TENANT_X, TENANT_Y);
        // ADR-022 rev.3: creating a member provisions its personal folder in the same transaction, so
        // the fixture tenants need their physical root (born with every real tenant since BE-04).
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', '/', 0, FALSE), "
                        + "(?, ?, NULL, 'ROOT', 'Raiz', '/', 0, FALSE)",
                UUID.randomUUID(), TENANT_X, UUID.randomUUID(), TENANT_Y);
        jdbcTemplate.update("INSERT INTO app_user (id, email, username, name, status) VALUES "
                        + "(?, 'b3-admin-x@example.invalid', 'b3_admin_x', 'Scope X Admin', 'ACTIVE'), "
                        + "(?, ?, ?, ?, 'ACTIVE'), "
                        + "(?, 'b3-colleague-x@example.invalid', 'b3_colleague_x', 'Scope X Colleague', 'ACTIVE'), "
                        + "(?, 'b3-multi@example.invalid', 'b3_multi', 'Multi Tenant Person', 'ACTIVE'), "
                        + "(?, ?, 'b3_orphan', 'No Membership Person', 'ACTIVE')",
                ADMIN_X_USER, VICTIM_Y_USER, VICTIM_EMAIL, VICTIM_USERNAME, VICTIM_NAME,
                COLLEAGUE_X_USER, MULTI_USER, ORPHAN_USER, ORPHAN_EMAIL);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES "
                        + "(?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE')",
                ADMIN_X_MEMBERSHIP, TENANT_X, ADMIN_X_USER,
                COLLEAGUE_X_MEMBERSHIP, TENANT_X, COLLEAGUE_X_USER,
                UUID.fromString("b3000000-0000-4000-8000-000000000024"), TENANT_X, MULTI_USER);
        grantRole(ADMIN_X_MEMBERSHIP, "COMPANY_ADMIN");
        grantRole(COLLEAGUE_X_MEMBERSHIP, "COMPANY_MEMBER");
        grantRole(UUID.fromString("b3000000-0000-4000-8000-000000000024"), "COMPANY_MEMBER");

        // the fixture is only meaningful if these three are really out of X's reach
        assertThat(membershipsOf(VICTIM_Y_USER, TENANT_X)).isZero();
        assertThat(membershipsOf(ORPHAN_USER, TENANT_X)).isZero();
        assertThat(membershipsOf(ORPHAN_USER)).isZero();
        assertThat(membershipsOf(MULTI_USER)).isEqualTo(1);
    }

    private void grantRole(UUID companyUserId, String roleCode) {
        UUID roleId = jdbcTemplate.queryForObject("SELECT id FROM role WHERE code = ?", UUID.class, roleCode);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) VALUES (?, ?)",
                companyUserId, roleId);
    }

    // ------------------------------------------------------------------ database probes

    private int membershipsOf(UUID userId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE user_id = ?", Integer.class, userId);
    }

    private int membershipsOf(UUID userId, UUID companyId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE user_id = ? AND company_id = ?",
                Integer.class, userId, companyId);
    }

    private int appUsersNamed(String email) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE email = ?", Integer.class, email);
    }

    // ------------------------------------------------------------------ tokens

    private String companyAdminOfX() {
        return bearerForCompany(ADMIN_X_USER, TENANT_X, ADMIN_X_MEMBERSHIP, "COMPANY_ADMIN");
    }

    /** PLATFORM_ADMIN on the very same membership, so only the role differs from the attacker. */
    private String platformAdmin() {
        return bearerForCompany(ADMIN_X_USER, TENANT_X, ADMIN_X_MEMBERSHIP, "PLATFORM_ADMIN");
    }

    /**
     * PLATFORM_SUPPORT on the very same membership and the very same tenant as
     * {@link #platformAdmin()} — so the ONLY difference between the two callers is the role.
     *
     * <p>The {@code company_id} claim is <b>not optional</b> here. {@code UserController} is
     * {@code @TenantScoped}, so a PLATFORM_SUPPORT token without a company would be refused by
     * {@code TenantContextInterceptor} <b>before the service runs</b> — and a test that proved its
     * refusal in the interceptor would go green with the service guard deleted, which is the trap
     * this class exists to avoid. Carrying the claim forces the request through the interceptor so
     * the only thing that can refuse it is {@code GlobalRowScope}.</p>
     */
    private String platformSupport() {
        return bearerForCompany(ADMIN_X_USER, TENANT_X, ADMIN_X_MEMBERSHIP, "PLATFORM_SUPPORT");
    }

    /** A token with a COMPANY_ADMIN role and NO company_id — the fail-open shape. */
    private String companyAdminWithoutCompany() {
        return bearerWithoutCompany("COMPANY_ADMIN");
    }

    // ==================================================== PLATFORM_SUPPORT: a DECLARED narrowing
    //
    // PLATFORM_SUPPORT was ALSO narrowed by this batch, and for a long time nobody declared it.
    //
    //   PermissionCatalog:87 — the `read` set includes PLATFORM_SUPPORT, so it holds USER_READ.
    //   GlobalRowScope:62   — isPlatformScope() is true only for PLATFORM_ADMIN, so PLATFORM_SUPPORT
    //                          falls into POSSESSION, not platform reach.
    //
    // Before acl-global-row-scope, `findById` had NO guard at all: a PLATFORM_SUPPORT token read
    // any `app_user` in the system at HTTP 200. It is now 404 without a membership of its own — the
    // same narrowing a COMPANY_ADMIN got, and the same reason: `app_user` is a global row and
    // PLATFORM_ADMIN is the operator of a global row, PLATFORM_SUPPORT is not.
    //
    // These rows pin it in BOTH directions. The negative ones (the narrowing) and the positive ones
    // (the capability that must survive) are asserted by the same fixture, so neither can be
    // satisfied by accident: a test that only refused would pass with the endpoint broken for
    // everybody, and a test that only allowed would pass with the hole wide open.
    //
    // The mutation that must turn them red: widening `isPlatformScope()` to accept PLATFORM_SUPPORT.

    @Test
    @DisplayName("PLATFORM_SUPPORT (narrowing): does NOT read an app_user of another tenant -> 404")
    void whenPlatformSupportReadsUserOfOtherTenant_then404AndNoFieldLeaks() throws Exception {
        String body = mockMvc.perform(get("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", platformSupport()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("field by field: PLATFORM_SUPPORT narrowing is only real if NO field leaks")
                .doesNotContain(VICTIM_NAME)
                .doesNotContain(VICTIM_EMAIL)
                .doesNotContain(VICTIM_USERNAME)
                .doesNotContain(VICTIM_Y_USER.toString())
                .doesNotContain("ACTIVE");
    }

    @Test
    @DisplayName("PLATFORM_SUPPORT (narrowing): the filter is scoped to its own tenant, not global")
    void whenPlatformSupportFilters_thenOnlyItsOwnTenantMembers() throws Exception {
        int globalTotal = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM app_user", Integer.class);
        int tenantTotal = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT user_id) FROM company_user WHERE company_id = ?", Integer.class, TENANT_X);
        assertThat(tenantTotal).as("the fixture must really have a non-global tenant").isLessThan(globalTotal);

        String body = mockMvc.perform(get("/internal/users/filter?size=100")
                        .header("Authorization", platformSupport()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(tenantTotal))
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("a user of another tenant, or of no tenant, must not appear in the page")
                .doesNotContain(VICTIM_EMAIL)
                .doesNotContain(ORPHAN_EMAIL)
                .contains("b3-colleague-x@example.invalid");
    }

    @Test
    @DisplayName("PLATFORM_SUPPORT (capability preserved): still reads a member of its OWN tenant -> 200")
    void whenPlatformSupportReadsMemberOfOwnTenant_then200() throws Exception {
        mockMvc.perform(get("/internal/users/" + COLLEAGUE_X_USER)
                        .header("Authorization", platformSupport()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(COLLEAGUE_X_USER.toString()))
                .andExpect(jsonPath("$.email").value("b3-colleague-x@example.invalid"));
    }

    @Test
    @DisplayName("PLATFORM_SUPPORT (capability preserved): the filter still lists its own members")
    void whenPlatformSupportFilters_thenOwnTenantMembersAreListed() throws Exception {
        int tenantTotal = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT user_id) FROM company_user WHERE company_id = ?", Integer.class, TENANT_X);

        mockMvc.perform(get("/internal/users/filter?size=100")
                        .header("Authorization", platformSupport()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(tenantTotal))
                .andExpect(jsonPath("$.page.totalElements").value(tenantTotal));
    }

    @Test
    @DisplayName("PLATFORM_SUPPORT is the ONLY difference: PLATFORM_ADMIN keeps global reach on the same rows")
    void whenOnlyTheRoleDiffers_thenPlatformAdminStillReadsGlobally() throws Exception {
        // the same user, the same membership, the same tenant — only the role differs, so a green
        // PLATFORM_SUPPORT refusal cannot be an artefact of the token or of the fixture
        mockMvc.perform(get("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", platformAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(VICTIM_Y_USER.toString()));

        mockMvc.perform(get("/internal/users/" + ORPHAN_USER)
                        .header("Authorization", platformAdmin()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("PLATFORM_SUPPORT still holds USER_READ: the refusal is the row guard, not L1")
    void whenPlatformSupportCallsUsersRead_thenItIsNotRefusedByTheCatalog() throws Exception {
        // If PLATFORM_SUPPORT ever loses USER_READ, every PLATFORM_SUPPORT row above would still be
        // green — it would just be answering 403 from the interceptor. This row reads a member of
        // its OWN tenant and demands 200, which only the code in the catalog can grant.
        mockMvc.perform(get("/internal/users/" + COLLEAGUE_X_USER)
                        .header("Authorization", platformSupport()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("anti-oracle for PLATFORM_SUPPORT: cross-tenant is byte-identical to 'does not exist'")
    void whenPlatformSupportCrossTenantRead_thenByteIdenticalToMissing() throws Exception {
        var crossTenant = mockMvc.perform(get("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", platformSupport()))
                .andExpect(status().isNotFound())
                .andReturn();
        var missing = mockMvc.perform(get("/internal/users/" + MISSING)
                        .header("Authorization", platformSupport()))
                .andExpect(status().isNotFound())
                .andReturn();

        assertThat(crossTenant.getResponse().getStatus()).isEqualTo(404);
        assertThat(missing.getResponse().getStatus()).isEqualTo(404);
        assertThat(crossTenant.getResponse().getContentAsString())
                .as("the narrowing is only worth having if the refusal does not disclose existence")
                .isEqualTo(missing.getResponse().getContentAsString());
    }

    // ================================================================== A-2: read by id

    @Test
    @DisplayName("A-2: COMPANY_ADMIN of X reading a user of tenant Y is 404 and leaks no field")
    void whenCompanyAdminReadsUserOfOtherTenant_then404AndNoFieldLeaks() throws Exception {
        String body = mockMvc.perform(get("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("field by field, not merely 'the response is not 200': every one of these is PII")
                .doesNotContain(VICTIM_NAME)
                .doesNotContain(VICTIM_EMAIL)
                .doesNotContain(VICTIM_USERNAME)
                .doesNotContain(VICTIM_Y_USER.toString())
                .doesNotContain("ACTIVE");
    }

    @Test
    @DisplayName("A-2: a user with no membership in any tenant is refused for a COMPANY_ADMIN")
    void whenTargetHasNoMembershipAtAll_thenRefused() throws Exception {
        String body = mockMvc.perform(get("/internal/users/" + ORPHAN_USER)
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(ORPHAN_EMAIL);
    }

    @Test
    @DisplayName("A-2 CONTROL: the same fixture returns 200 for a member of X's own tenant")
    void whenCompanyAdminReadsMemberOfOwnTenant_then200() throws Exception {
        mockMvc.perform(get("/internal/users/" + COLLEAGUE_X_USER)
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(COLLEAGUE_X_USER.toString()))
                .andExpect(jsonPath("$.email").value("b3-colleague-x@example.invalid"));
    }

    @Test
    @DisplayName("A-2 CONTROL: PLATFORM_ADMIN keeps global reach over app_user")
    void whenPlatformAdminReadsUserOfAnotherTenant_then200() throws Exception {
        mockMvc.perform(get("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", platformAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(VICTIM_Y_USER.toString()));

        mockMvc.perform(get("/internal/users/" + ORPHAN_USER)
                        .header("Authorization", platformAdmin()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("anti-oracle: cross-tenant read is byte-identical to 'does not exist'")
    void whenCrossTenantRead_thenByteIdenticalToMissing() throws Exception {
        var crossTenant = mockMvc.perform(get("/internal/users/" + VICTIM_Y_USER)
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isNotFound())
                .andReturn();
        var missing = mockMvc.perform(get("/internal/users/" + MISSING)
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isNotFound())
                .andReturn();

        assertThat(crossTenant.getResponse().getStatus())
                .as("the exact status, not merely 4xx: a validation error must not stand in")
                .isEqualTo(404);
        assertThat(missing.getResponse().getStatus()).isEqualTo(404);
        assertThat(crossTenant.getResponse().getContentAsString())
                .as("a body that differs between 'exists elsewhere' and 'does not exist' is the oracle")
                .isEqualTo(missing.getResponse().getContentAsString());
    }

    // ================================================================== A-2: the filter

    @Test
    @DisplayName("A-2: the filter is scoped to the caller's tenant and the total is exact")
    void whenFilter_thenOnlyTenantMembersAndExactTotal() throws Exception {
        long distinctMembersOfX = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT user_id) FROM company_user WHERE company_id = ?",
                Long.class, TENANT_X);
        assertThat(distinctMembersOfX).isEqualTo(3);

        String body = mockMvc.perform(get("/internal/users/filter?size=100")
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value((int) distinctMembersOfX))
                .andExpect(jsonPath("$.page.totalElements").value((int) distinctMembersOfX))
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("a member of another tenant, or of no tenant, must not appear in the page")
                .doesNotContain(VICTIM_EMAIL)
                .doesNotContain(ORPHAN_EMAIL)
                .contains("b3-colleague-x@example.invalid");
    }

    @Test
    @DisplayName("A-2 CONTROL: PLATFORM_ADMIN keeps the global list")
    void whenPlatformAdminFilters_thenGlobalListSurvives() throws Exception {
        int total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM app_user", Integer.class);

        String body = mockMvc.perform(get("/internal/users/filter?size=100")
                        .header("Authorization", platformAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(total))
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("the platform is the operator of the global row; narrowing this list is a regression")
                .contains(VICTIM_EMAIL);
    }

    // ================================================================== A-3: create

    @Test
    @DisplayName("A-3: a tenant actor cannot create a membership-less global app_user")
    void whenCompanyAdminCreatesGlobalUser_thenRefusedAndNoRowWritten() throws Exception {
        String email = "b3-created-by-tenant-x@example.invalid";
        assertThat(appUsersNamed(email)).isZero();

        mockMvc.perform(post("/internal/users")
                        .header("Authorization", companyAdminOfX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Created By Tenant X\",\"email\":\"" + email
                                + "\",\"password\":\"Repro@123456\"}"))
                .andExpect(status().isForbidden());

        assertThat(appUsersNamed(email))
                .as("a refused create must leave no row behind, in the database and not only in the body")
                .isZero();
    }

    @Test
    @DisplayName("A-3 CONTROL: PLATFORM_ADMIN keeps creating global app_user rows")
    void whenPlatformAdminCreatesGlobalUser_then201AndRowWritten() throws Exception {
        String email = "b3-created-by-platform@example.invalid";

        mockMvc.perform(post("/internal/users")
                        .header("Authorization", platformAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Created By Platform\",\"email\":\"" + email
                                + "\",\"password\":\"Repro@123456\"}"))
                .andExpect(status().isCreated());

        assertThat(appUsersNamed(email)).isOne();
    }

    @Test
    @DisplayName("A-3 NEIGHBOUR: the tenant-scoped creation path is untouched for a COMPANY_ADMIN")
    void whenCompanyAdminCreatesTenantMember_then201WithMembership() throws Exception {
        String email = "b3-tenant-scoped@example.invalid";

        mockMvc.perform(post("/internal/company-users")
                        .header("Authorization", companyAdminOfX())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Tenant Scoped Person\",\"email\":\"" + email
                                + "\",\"roleIds\":[\"COMPANY_MEMBER\"]}"))
                .andExpect(status().isCreated());

        assertThat(appUsersNamed(email))
                .as("the capability that must survive the A-3 refusal: add a person to MY company")
                .isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user cu JOIN app_user u ON u.id = cu.user_id "
                        + "WHERE u.email = ? AND cu.company_id = ?", Integer.class, email, TENANT_X))
                .isOne();
    }

    // ================================================================== grafia 3 in company

    @Test
    @DisplayName("grafia 3: cross-tenant company read is 404 without the id, not 403 with it")
    void whenCompanyAdminReadsOtherTenantCompany_then404WithoutId() throws Exception {
        String body = mockMvc.perform(get("/internal/companies/" + TENANT_Y)
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("the refused row's own fields and its id must not appear")
                .doesNotContain(TENANT_Y.toString())
                .doesNotContain("Scope Y Confidential")
                .doesNotContain("Scope Y LTDA")
                .doesNotContain("FY-B3000001");
    }

    @Test
    @DisplayName("grafia 3 CONTROL: a COMPANY_ADMIN still reads its OWN company, and the DB agrees")
    void whenCompanyAdminReadsOwnCompany_then200() throws Exception {
        mockMvc.perform(get("/internal/companies/" + TENANT_X)
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(TENANT_X.toString()));
        assertThat(jdbcTemplate.queryForObject("SELECT trade_name FROM company WHERE id = ?",
                String.class, TENANT_X)).isEqualTo("Scope X Confidential");
    }

    @Test
    @DisplayName("grafia 3 CONTROL: PLATFORM_ADMIN keeps global reach over the company table")
    void whenPlatformAdminReadsOtherTenantCompany_then200() throws Exception {
        mockMvc.perform(get("/internal/companies/" + TENANT_Y)
                        .header("Authorization", platformAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("scope-y-b3"));
    }

    @Test
    @DisplayName("the helper fails CLOSED: a token with no company_id is refused on /companies")
    void whenNoTenantContext_thenRefusedInsteadOfAccepted() throws Exception {
        // CompanyController is NOT @TenantScoped (it is allowlisted in the TenantScopedRouteSweep),
        // so the ONLY thing standing between a company-less token and a global row is the guard
        // inside the service. Before the fix checkIdor did not raise when companyId was null:
        // measured at HTTP 200 with the company row of another tenant in the body.
        mockMvc.perform(get("/internal/companies/" + TENANT_Y)
                        .header("Authorization", companyAdminWithoutCompany()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/internal/companies/" + TENANT_X)
                        .header("Authorization", companyAdminWithoutCompany()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("anti-oracle in the company context: cross-tenant is byte-identical to missing")
    void whenCrossTenantCompanyRead_thenByteIdenticalToMissing() throws Exception {
        var crossTenant = mockMvc.perform(get("/internal/companies/" + TENANT_Y)
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isNotFound())
                .andReturn();
        var missing = mockMvc.perform(get("/internal/companies/" + MISSING)
                        .header("Authorization", companyAdminOfX()))
                .andExpect(status().isNotFound())
                .andReturn();

        assertThat(crossTenant.getResponse().getStatus()).isEqualTo(404);
        assertThat(missing.getResponse().getStatus()).isEqualTo(404);
        assertThat(crossTenant.getResponse().getContentAsString())
                .isEqualTo(missing.getResponse().getContentAsString());
    }
}
