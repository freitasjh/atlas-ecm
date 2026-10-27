package br.com.fusionlf.ecm.bootstrap.it.security;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.security.impl.permission.PermissionCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class L1EnforcementIT extends AbstractIT {

    @RestController
    @RequestMapping("/l1-probe")
    static class ProbeController {

        @GetMapping("/unknown-code")
        @HasPermission("L1_UNKNOWN_PROBE_CODE")
        public String unknown() {
            return "ok";
        }
    }

    @TestConfiguration
    static class ProbeConfig {

        @Bean
        ProbeController probeController() {
            return new ProbeController();
        }
    }

    static final Set<String> ALLOWLIST = Set.of(
            "/internal/auth",
            "/internal/registrations",
            "/internal/company-users/accept");

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    record Case(String code, String method, String path, String lackingRole) {
    }

    static Stream<Arguments> matrix25() {
        String id = UUID.randomUUID().toString();
        String member = "COMPANY_MEMBER";
        String guest = "GUEST";
        return Stream.of(
                new Case("COMPANY_READ", "GET", "/internal/companies/" + id, guest),
                new Case("COMPANY_WRITE", "POST", "/internal/companies", member),
                new Case("COMPANY_SUSPEND", "PATCH", "/internal/companies/" + id + "/status", member),
                new Case("USER_READ", "GET", "/internal/users/" + id, guest),
                new Case("USER_WRITE", "PUT", "/internal/company-users/" + id, member),
                new Case("USER_BLOCK", "POST", "/internal/company-users/" + id + "/block", member),
                // global block acts on app_user, a row with no tenant: a COMPANY_ADMIN lacks it
                new Case("USER_BLOCK_GLOBAL", "POST", "/internal/users/" + id + "/block-global", "COMPANY_ADMIN"),
                // creating a membership-less app_user is global by nature too (A-3)
                new Case("USER_CREATE_GLOBAL", "POST", "/internal/users", "COMPANY_ADMIN"),
                new Case("USER_INVITE", "POST", "/internal/company-users/invite", member),
                new Case("GROUP_READ", "GET", "/internal/groups/" + id, guest),
                new Case("GROUP_WRITE", "POST", "/internal/groups", member),
                new Case("GROUP_DELETE", "DELETE", "/internal/groups/" + id, member),
                new Case("GROUP_BLOCK", "PATCH", "/internal/groups/" + id + "/status", member),
                new Case("GROUP_MANAGE_MEMBERS", "POST", "/internal/groups/" + id + "/members", member),
                new Case("FOLDER_READ", "GET", "/internal/folders/" + id, guest),
                new Case("FOLDER_WRITE", "POST", "/internal/folders", guest),
                new Case("FOLDER_MOVE", "POST", "/internal/folders/" + id + "/move", guest),
                new Case("FOLDER_DELETE", "DELETE", "/internal/folders/" + id, member),
                new Case("DOCUMENT_READ", "GET", "/internal/documents/" + id, guest),
                new Case("DOCUMENT_WRITE", "PUT", "/internal/documents/" + id, guest),
                new Case("DOCUMENT_DELETE", "DELETE", "/internal/documents/" + id, member),
                new Case("DOCUMENT_PUBLISH", "PATCH", "/internal/documents/" + id + "/status", member),
                new Case("DOCUMENT_VERSION_RESTORE", "POST",
                        "/internal/documents/" + id + "/versions/1/restore", member),
                new Case("TYPE_READ", "GET", "/internal/types/" + id, guest),
                new Case("TYPE_WRITE", "POST", "/internal/types", member),
                new Case("TYPE_BLOCK", "PATCH", "/internal/types/" + id + "/status", member),
                new Case("TYPE_DELETE", "DELETE", "/internal/types/" + id, member))
                .map(Arguments::of);
    }

    @ParameterizedTest(name = "{0} without code -> 403")
    @MethodSource("matrix25")
    @DisplayName("L1 matrix: role without the code -> 403")
    void whenRoleLacksCode_then403(Case kase) throws Exception {
        var request = switch (kase.method()) {
            case "GET" -> get(kase.path());
            case "POST" -> post(kase.path()).contentType(MediaType.APPLICATION_JSON).content("{}");
            case "PUT" -> put(kase.path()).contentType(MediaType.APPLICATION_JSON).content("{}");
            case "PATCH" -> patch(kase.path()).contentType(MediaType.APPLICATION_JSON).content("{}");
            case "DELETE" -> delete(kase.path());
            default -> throw new IllegalArgumentException("method " + kase.method());
        };
        request.header("Authorization", bearer(kase.lackingRole()));

        mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("role with the code passes L1 (COMPANY_ADMIN GET -> 404 from service, not 403)")
    void whenRoleHasCode_then200() throws Exception {
        UUID companyId = UUID.randomUUID();
        mockMvc.perform(get("/internal/companies/" + companyId)
                        .header("Authorization", bearerForCompany(companyId, "COMPANY_ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("COMPANY_MEMBER keeps READ under the default stage B (GET -> 404 from service, not 403)")
    void whenMemberReads_thenNot403() throws Exception {
        UUID companyId = UUID.randomUUID();
        mockMvc.perform(get("/internal/companies/" + companyId)
                        .header("Authorization", bearerForCompany(companyId, "COMPANY_MEMBER")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("unknown permission code -> 403 fail-closed")
    void whenUnknownCode_then403() throws Exception {
        mockMvc.perform(get("/l1-probe/unknown-code")
                        .header("Authorization", bearer("PLATFORM_ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("every /internal/** route carries @HasPermission or is allowlisted")
    void whenInternalEndpointWithoutHasPermission_thenFail() {
        Set<String> unguarded = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry
                : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handlerMethod = entry.getValue();
            for (String pattern : entry.getKey().getPatternValues()) {
                if (!isGuarded(handlerMethod, pattern, ALLOWLIST)) {
                    unguarded.add(entry.getKey() + " -> " + pattern);
                }
            }
        }

        assertThat(unguarded)
                .as("every /internal/** route must carry @HasPermission or be allowlisted")
                .isEmpty();
    }

    @Test
    @DisplayName("sweep detects unannotated handler; allowlist is honored")
    void whenAllowlistedPublic_thenIgnored() throws NoSuchMethodException {
        HandlerMethod leak = new HandlerMethod(new UnguardedHandler(),
                UnguardedHandler.class.getMethod("leak"));
        HandlerMethod login = new HandlerMethod(new UnguardedHandler(),
                UnguardedHandler.class.getMethod("leak"));

        assertThat(isGuarded(leak, "/internal/leak", Set.of())).isFalse();
        assertThat(isGuarded(login, "/internal/auth/login", ALLOWLIST)).isTrue();
        assertThat(isGuarded(login, "/other/leak", Set.of())).isTrue();
    }

    static boolean isGuarded(HandlerMethod handlerMethod, String pattern, Set<String> allowlist) {
        if (pattern == null || !pattern.startsWith("/internal/")) {
            return true;
        }
        if (allowlist.contains(pattern)) {
            return true;
        }
        if (allowlist.stream().anyMatch(entry -> pattern.startsWith(entry + "/"))
                || allowlist.stream().anyMatch(entry -> pattern.equals(entry))) {
            return true;
        }
        return AnnotatedElementUtils.hasAnnotation(handlerMethod.getMethod(), HasPermission.class)
                || AnnotatedElementUtils.hasAnnotation(handlerMethod.getBeanType(), HasPermission.class);
    }

    static class UnguardedHandler {
        public String leak() {
            return "leak";
        }
    }

    @Test
    @DisplayName("PLATFORM_ADMIN without grant in client scope -> 404 (no L2 bypass)")
    void whenPlatformAdminWithoutGrant_then404() throws Exception {
        UUID platformCompany = UUID.randomUUID();
        mockMvc.perform(get("/internal/folders/" + UUID.randomUUID())
                        .header("Authorization", bearerForCompany(platformCompany, "PLATFORM_ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("PLATFORM_SUPPORT in client scope: READ -> 404")
    void whenPlatformSupportContentAccess_then404() throws Exception {
        mockMvc.perform(get("/internal/folders/" + UUID.randomUUID())
                        .header("Authorization", bearerForCompany(UUID.randomUUID(), "PLATFORM_SUPPORT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("PLATFORM_SUPPORT WRITE -> 403 by L1 (no write code)")
    void whenPlatformSupportWrite_then403() throws Exception {
        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .header("Authorization", bearer("PLATFORM_SUPPORT")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("COMPANY_MEMBER FOLDER_WRITE under default stage B -> 400 from application validation, not L1 403")
    void whenMemberFolderWriteDefaultStage_then400FromApplication() throws Exception {
        String body = mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .header("Authorization", bearer("COMPANY_MEMBER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("the answer must not be the L1 deny literal: L1 approved FOLDER_WRITE for the member")
                .doesNotContain("{\"message\":\"Forbidden: authentication required\",\"status\":403}");
    }

    // =====================================================================================
    // Scope dimension — the axis the 26-row matrix above structurally cannot express.
    //
    // The matrix asserts "role WITHOUT the code -> 403". It cannot assert "role WITH the code,
    // acting outside the scope of the resource -> refused", because a code says nothing about
    // WHICH rows the holder may touch. `app_user` and `company` are GLOBAL rows (no tenant_id;
    // tenancy lives in `company_user`), so this is exactly where a grant silently overreaches:
    // COMPANY_ADMIN holds USER_READ/USER_WRITE, therefore the matrix had no way to accuse
    // three cross-tenant holes that all survived it (A-1/A-2/A-3, bugs
    // acl-block-global-tenant-boundary, acl-user-update-cross-tenant and acl-global-row-scope).
    //
    // There are exactly two ways to close a global-row endpoint, and they are different axes:
    //
    //   CATALOG  — the code is narrowed to the platform, which denies the whole OPERATION. Right
    //              only when the operation is global by nature (a global block, creating a
    //              membership-less global row).
    //   ROW      — `GlobalRowScope` (commons/impl) decides the ROW, with one refusal shape for
    //              "out of scope" and "absent", fail-closed on an unresolved tenant.
    //
    // Anything else is an open hole, and an open hole is declared below. This table is the
    // machine-checked statement of "which of the two closes this endpoint", so a new endpoint
    // cannot be added without choosing: the sweep below fails on any pattern of these three
    // controllers that is not classified.
    // =====================================================================================

    /** How an endpoint of a global-row context is closed. */
    enum Guard {
        /** {@code GlobalRowScope} refuses out-of-scope reads/writes with the "absent" answer. */
        REFUSED_404,
        /** A list: the query is narrowed to the caller's tenant, and the platform keeps the global one. */
        SCOPED_200,
        /** The catalog code is platform-only, so the operation never runs for a tenant role. */
        CATALOG_403,
        /** The endpoint reads the CALLER's own row out of the context; it takes no target id. */
        OWN_ROW,
        /** Declared open below. */
        OPEN
    }

    private record ScopeCase(String code, String method, String pattern, Guard guard) {
        String endpoint() {
            return method + " " + pattern;
        }
    }

    private static final UUID SCOPE_TENANT_X = UUID.fromString("a3000000-0000-4000-8000-000000000001");
    private static final UUID SCOPE_TENANT_Y = UUID.fromString("a3000000-0000-4000-8000-000000000002");
    private static final UUID SCOPE_ADMIN_X_USER = UUID.fromString("a3000000-0000-4000-8000-000000000011");
    private static final UUID SCOPE_ADMIN_X_MEMBERSHIP = UUID.fromString("a3000000-0000-4000-8000-000000000021");
    private static final UUID SCOPE_VICTIM_Y_USER = UUID.fromString("a3000000-0000-4000-8000-000000000012");
    private static final UUID SCOPE_VICTIM_Y_MEMBERSHIP = UUID.fromString("a3000000-0000-4000-8000-000000000022");
    private static final UUID SCOPE_COLLEAGUE_X_USER = UUID.fromString("a3000000-0000-4000-8000-000000000013");
    private static final UUID SCOPE_COLLEAGUE_X_MEMBERSHIP = UUID.fromString("a3000000-0000-4000-8000-000000000023");
    private static final UUID SCOPE_MISSING = UUID.fromString("a3000000-0000-4000-8000-0000000000ff");

    /**
     * The slug that really belongs to tenant Y, and the one that really does not exist. Both
     * constants exist so the probe below and {@link #scopePath(String)} cannot drift apart again:
     * an earlier version of the probe hard-coded a slug the seed never creates, both of its
     * requests then fell into the SAME absent path, and the entry reported OPEN by accident —
     * blind to the very guard it claimed to be probing.
     */
    private static final String SLUG_OF_TENANT_Y = "scope-y";
    private static final String SLUG_ABSENT = "no-such-slug-a3";

    /**
     * Every endpoint of {@code UserController}, {@code MeController} and
     * {@code CompanyController}, with the mechanism that closes it. The sweep
     * {@link #whenEveryGlobalRowEndpointIsClassified_thenNoUndeclaredOne} fails if a pattern is
     * missing from this table, so "a new endpoint has to choose" is enforced by the build and not
     * by a reviewer's memory. The behavioural proof of each row lives in {@code GlobalRowScopeIT},
     * {@code GlobalUserUpdateTenantBoundaryIT} and {@code GlobalBlockTenantBoundaryIT}, against a
     * real filter chain and a real database.
     */
    static final List<ScopeCase> GLOBAL_SCOPE_CASES = List.of(
            new ScopeCase("USER_CREATE_GLOBAL", "POST", "/internal/users", Guard.CATALOG_403),
            new ScopeCase("USER_READ", "GET", "/internal/users/{id}", Guard.REFUSED_404),
            new ScopeCase("USER_WRITE", "PUT", "/internal/users/{id}", Guard.REFUSED_404),
            new ScopeCase("USER_READ", "GET", "/internal/users/filter", Guard.SCOPED_200),
            new ScopeCase("USER_READ", "GET", "/internal/users/me", Guard.OWN_ROW),
            new ScopeCase("USER_BLOCK_GLOBAL", "POST", "/internal/users/{id}/block-global", Guard.CATALOG_403),
            new ScopeCase("USER_BLOCK_GLOBAL", "POST", "/internal/users/{id}/unblock-global", Guard.CATALOG_403),
            new ScopeCase("COMPANY_WRITE", "POST", "/internal/companies", Guard.OPEN),
            new ScopeCase("COMPANY_READ", "GET", "/internal/companies/{id}", Guard.REFUSED_404),
            new ScopeCase("COMPANY_READ", "GET", "/internal/companies/by-slug/{slug}", Guard.OPEN),
            new ScopeCase("COMPANY_WRITE", "PUT", "/internal/companies/{id}", Guard.REFUSED_404),
            // the code itself is platform-only, so the operation never runs for a tenant role
            new ScopeCase("COMPANY_SUSPEND", "PATCH", "/internal/companies/{id}/status", Guard.CATALOG_403),
            new ScopeCase("COMPANY_READ", "GET", "/internal/companies/filter", Guard.SCOPED_200));

    /**
     * Global-row endpoints still reachable by a tenant actor, declared rather than hidden.
     *
     * <p>Every entry carries a non-blank {@code reason} — an entry without one is a hole nobody
     * can triage — and, more importantly, a <b>probe</b> that must still reproduce the hole. An
     * entry whose probe stops reproducing it fails this suite and has to be removed, which is the
     * property that makes the list shrink instead of lying: closing A-2 and A-3 deleted three
     * entries, and a fourth grafia declared here would be a hole nobody declared.</p>
     */
    record OpenGlobalRowHole(String endpoint, String reason, CrossTenantProbe probe) {
    }

    @FunctionalInterface
    interface CrossTenantProbe {
        /**
         * Performs the probe and returns what it OBSERVED, as a verdict starting with
         * {@code OPEN} (the hole is still there) or {@code CLOSED} (it is not). A verdict string
         * rather than a boolean on purpose: when this row goes red, the message then says what
         * the probe actually saw instead of only that the truth changed.
         */
        String observe() throws Exception;
    }

    private final List<OpenGlobalRowHole> knownOpenGlobalRowHoles = List.of(
            new OpenGlobalRowHole(
                    "POST /internal/companies",
                    "COMPANY_WRITE is granted to COMPANY_ADMIN, and `company` is a GLOBAL row: a "
                            + "tenant admin can POST /internal/companies and create a whole new "
                            + "tenant (measured HTTP 201 with the row in the database). Not fixed "
                            + "here: the only correct form is to decide whether a tenant admin may "
                            + "provision tenants at all, which is a product decision, and narrowing "
                            + "COMPANY_WRITE would also take COMPANY_ADMIN's own-tenant update away. "
                            + "Same family as A-3, other context.",
                    () -> {
                        seedTwoDisjointTenantsForScope();
                        // A VALID cnpj (the `Document` value object checks the digits), or the
                        // probe is refused with 400 and the hole looks closed when it is not. The
                        // database is truncated by the seed above, so one fixed document is enough.
                        String document = "12345678000195";
                        var result = mockMvc.perform(post("/internal/companies")
                                        .header("Authorization", companyAdminOfTenantX())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"legalName\":\"Probe LTDA\",\"tradeName\":\"Probe Scope\","
                                                + "\"document\":\"" + document + "\",\"type\":\"LEGAL_ENTITY\","
                                                // mainEmail is NOT NULL in the schema and NOT @NotBlank in the DTO,
                                                // so without it the probe is refused by a constraint violation
                                                // (reported, misleadingly, as "Tenant root provisioning failed")
                                                // and the hole looks closed when it is not.
                                                + "\"mainEmail\":\"probe-scope@example.invalid\"}"))
                                .andReturn();
                        int status = result.getResponse().getStatus();
                        int rows = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM company WHERE document = ?", Integer.class, document);
                        return (status == 201 && rows > 0 ? "OPEN" : "CLOSED")
                                + " (POST /internal/companies -> HTTP " + status
                                + ", body=" + result.getResponse().getContentAsString()
                                + ", company rows with that document=" + rows + ")";
                    }),
            new OpenGlobalRowHole(
                    "GET /internal/companies/by-slug/{slug}",
                    "The scope guard is there and refuses (it was 403 WITH the probed id, now 404 "
                            + "without it), but the absent path of THIS endpoint answers a different "
                            + "literal, so the pair 'exists in another tenant' / 'no such slug' is still "
                            + "distinguishable: measured 403 vs 404 before, two different 404 bodies after. "
                            + "The P1 of this endpoint (any member reading another tenant's company) is "
                            + "CLOSED — see TD-GLOBALROW-BYSLUG-NO-GUARD, now 'MECANISMO FECHADO'. What is "
                            + "declared here is only the residual: two literals in the same endpoint, which "
                            + "is TD-GLOBALROW-TWO-ANTIORACLE-LITERALS. Closing it means one literal for the "
                            + "whole company context, which belongs to that batch.",
                    () -> {
                        seedTwoDisjointTenantsForScope();
                        return probeBySlugPair();
                    }));

    private String companyAdminOfTenantX() {
        return bearerForCompany(SCOPE_ADMIN_X_USER, SCOPE_TENANT_X, SCOPE_ADMIN_X_MEMBERSHIP, "COMPANY_ADMIN");
    }

    /**
     * The probe behind the {@code by-slug} entry, split out so it can <b>assert</b> what it is
     * measuring instead of only narrating it.
     *
     * <p><b>Why this method exists.</b> The probe used to ask for {@code scope-y-a3}, a slug the
     * seed never creates, so BOTH of its requests fell into the same {@code orElseThrow} of
     * {@code CompanyServiceImpl.findBySlug} and never reached {@code requireCompanyWithinCallerTenant}
     * — the guard this batch added. The two 404s differed only because the absent path echoes the
     * slug it was given, so {@code distinguishable} was true and the verdict was {@code OPEN} by
     * accident. Deleting the guard changed nothing the probe could see: a probe blind to the fix
     * is worse than no probe, because it certifies a hole it never touched.</p>
     *
     * <p><b>What it proves now</b>, before it reports anything:</p>
     * <ol>
     *   <li>the probed slug really belongs to tenant Y and the caller really is tenant X
     *       (asserted against the database, so a fixture that stops seeding the row fails here
     *       instead of silently turning both probes into absent ones again);</li>
     *   <li>the out-of-scope answer is the <b>guard's</b>, not the absent path's — both are 404, so
     *       the status alone cannot tell them apart, and the discriminator is that the guard's
     *       answer carries no slug while the absent one echoes the slug back. A probe that cannot
     *       name which path produced the answer is measuring the wrong thing, so it asserts it.</li>
     * </ol>
     */
    private String probeBySlugPair() throws Exception {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company WHERE slug = ? AND id = ?", Integer.class,
                SLUG_OF_TENANT_Y, SCOPE_TENANT_Y))
                .as("the probed slug must REALLY be tenant Y's row: a slug the seed does not create "
                        + "sends both probes down the absent path and this probe goes blind to the guard")
                .isOne();

        var outOfScope = mockMvc.perform(get("/internal/companies/by-slug/" + SLUG_OF_TENANT_Y)
                        .header("Authorization", companyAdminOfTenantX()))
                .andReturn().getResponse();
        var absent = mockMvc.perform(get("/internal/companies/by-slug/" + SLUG_ABSENT)
                        .header("Authorization", companyAdminOfTenantX()))
                .andReturn().getResponse();

        String outOfScopeBody = outOfScope.getContentAsString();
        String absentBody = absent.getContentAsString();

        // Which PATH produced the out-of-scope answer. Its status is 404 AND the absent path's is
        // 404 too, so the status alone cannot tell the two apart; the discriminator is that the
        // guard's answer echoes no slug (its supplier is the fixed COMPANY_NOT_FOUND literal,
        // CompanyServiceImpl:52) while the absent path echoes the slug back (:235). Asserting it is
        // what turns "the pair looks different" into "the pair comes from the two paths it claims to"
        // — and it is the assertion that goes red when the guard is deleted, because then the row
        // of tenant Y is served at 200 with its own slug in the body.
        assertThat(outOfScope.getStatus())
                .as("the guard's exact status: a validation error must never stand in for the scope check")
                .isEqualTo(404);
        assertThat(outOfScopeBody)
                .as("the out-of-scope answer must come from the GUARD, which echoes no slug: if it "
                        + "carries the slug, both probes fell into the absent path and this entry is "
                        + "certifying a hole it never reached")
                .doesNotContain(SLUG_OF_TENANT_Y);

        // Deliberately NOT asserted that the absent answer echoes its slug. That is the very defect
        // this entry declares, so asserting it would make a FUTURE unification of the two literals
        // throw here instead of reporting CLOSED — and CLOSED is what has to happen: it is what
        // forces the declaration to be deleted. Both bodies go into the verdict instead, so whoever
        // reads the failure can see which path produced what.
        boolean distinguishable = outOfScope.getStatus() != absent.getStatus()
                || !outOfScopeBody.equals(absentBody);
        return (distinguishable ? "OPEN" : "CLOSED")
                + " (out-of-scope(guard) -> HTTP " + outOfScope.getStatus() + " " + outOfScopeBody
                + " | absent(orElseThrow) -> HTTP " + absent.getStatus() + " " + absentBody + ")";
    }

    static Stream<Arguments> globalScopeMatrix() {
        return GLOBAL_SCOPE_CASES.stream()
                .filter(kase -> kase.guard() == Guard.REFUSED_404)
                .map(Arguments::of);
    }

    private void seedTwoDisjointTenantsForScope() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                + "main_email, address_json) VALUES "
                + "(?, 'Scope X LTDA', 'Scope X', 'FX-A3000001', 'scope-x', 'ACTIVE', 'LEGAL_ENTITY', "
                + "'sx@example.invalid', '{}'::jsonb), "
                + "(?, 'Scope Y LTDA', 'Scope Y', 'FY-A3000001', 'scope-y', 'ACTIVE', 'LEGAL_ENTITY', "
                + "'sy@example.invalid', '{}'::jsonb)",
                SCOPE_TENANT_X, SCOPE_TENANT_Y);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES "
                        + "(?, 'scope-admin-x@example.invalid', 'Scope X Admin', 'ACTIVE'), "
                        + "(?, 'scope-victim-y@example.invalid', 'Scope Y Victim', 'ACTIVE'), "
                        + "(?, 'scope-colleague-x@example.invalid', 'Scope X Colleague', 'ACTIVE')",
                SCOPE_ADMIN_X_USER, SCOPE_VICTIM_Y_USER, SCOPE_COLLEAGUE_X_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES "
                        + "(?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE')",
                SCOPE_ADMIN_X_MEMBERSHIP, SCOPE_TENANT_X, SCOPE_ADMIN_X_USER,
                SCOPE_VICTIM_Y_MEMBERSHIP, SCOPE_TENANT_Y, SCOPE_VICTIM_Y_USER,
                SCOPE_COLLEAGUE_X_MEMBERSHIP, SCOPE_TENANT_X, SCOPE_COLLEAGUE_X_USER);
        UUID adminRole = jdbcTemplate.queryForObject(
                "SELECT id FROM role WHERE code = 'COMPANY_ADMIN'", UUID.class);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) VALUES (?, ?)",
                SCOPE_ADMIN_X_MEMBERSHIP, adminRole);
    }

    @ParameterizedTest(name = "{2}: {3} HOLDS {0} yet is refused out of scope")
    @MethodSource("globalScopeMatrix")
    @DisplayName("L1 scope matrix: role WITH the code, acting outside the resource scope -> refused")
    void whenRoleHoldsCodeButActsOutOfScope_thenRefusedAndNothingWritten(ScopeCase kase) throws Exception {
        seedTwoDisjointTenantsForScope();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE user_id = ? AND company_id = ?",
                Integer.class, SCOPE_VICTIM_Y_USER, SCOPE_TENANT_X))
                .as("the target must really be outside the caller's tenant")
                .isZero();

        var request = switch (kase.method()) {
            case "PUT" -> put(scopePath(kase.pattern()));
            case "POST" -> post(scopePath(kase.pattern()));
            case "PATCH" -> patch(scopePath(kase.pattern()));
            case "GET" -> get(scopePath(kase.pattern()));
            default -> throw new IllegalArgumentException("method " + kase.method());
        };
        request.header("Authorization", companyAdminOfTenantX());
        request.contentType(MediaType.APPLICATION_JSON);
        // A WELL-FORMED body, mandatory for this gate to mean anything: UserUpdateDTO declares
        // `name` as @NotBlank, so an empty body is refused by @Valid with 4xx *before the service
        // runs*. An earlier version of this row sent `{}` and therefore passed with the scope
        // guard disabled — a green that proved nothing. The body below is valid, so the only
        // thing that can refuse the request is the resource-scope check.
        if (kase.method().equals("GET")) {
            request.content("{}");
        } else {
            request.content(scopeBody(kase.pattern()));
        }

        mockMvc.perform(request)
                // the exact status of a scope refusal, not merely "some 4xx": a validation error
                // must never be able to stand in for the scope check this row exists to prove
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        assertThat(jdbcTemplate.queryForObject("SELECT name FROM app_user WHERE id = ?",
                String.class, SCOPE_VICTIM_Y_USER))
                .as("a refusal must leave the global row exactly as it was")
                .isEqualTo("Scope Y Victim");
        assertThat(jdbcTemplate.queryForObject("SELECT trade_name FROM company WHERE id = ?",
                String.class, SCOPE_TENANT_Y))
                .as("a refusal must leave the other tenant's company row exactly as it was")
                .isEqualTo("Scope Y");
    }

    /** Replaces the path variable of a pattern with a target that is really out of scope. */
    private static String scopePath(String pattern) {
        if (pattern.contains("{id}")) {
            return pattern.replace("{id}", SCOPE_VICTIM_Y_USER.toString());
        }
        if (pattern.contains("{slug}")) {
            // the SAME constant the by-slug probe uses: the two literals living in one file is how
            // the probe ended up asking for a slug nobody seeds
            return pattern.replace("{slug}", SLUG_OF_TENANT_Y);
        }
        return pattern;
    }

    /**
     * A valid body for the write rows, so @Valid can never be what refuses them. The company shape
     * declares `document` as @NotBlank AND the `Document` value object validates the CPF/CNPJ
     * check digits, so an earlier version of this helper sent "FY-A3000001" and the row answered
     * 400 -- a validation error standing in for the scope check the row exists to prove.
     * 12345678000195 is a well-known valid CNPJ.
     */
    private static String scopeBody(String pattern) {
        if (pattern.startsWith("/internal/companies")) {
            return "{\"legalName\":\"Scope Y LTDA\",\"tradeName\":\"Hijacked\","
                    + "\"document\":\"12345678000195\"}";
        }
        return "{\"name\":\"Scope Probe\"}";
    }

    // ------------------------------------------------------------------ the executable open list

    @ParameterizedTest(name = "still open: {0}")
    @MethodSource("knownOpenGlobalRowHoles")
    @DisplayName("every declared open hole is still open, and still has a reason")
    void whenDeclaredOpenHole_thenItStillReproducesAndHasAReason(OpenGlobalRowHole hole) throws Exception {
        assertThat(hole.reason())
                .as("an entry without a reason is a hole nobody can triage")
                .isNotBlank();
        assertThat(hole.endpoint())
                .as("an entry must name the endpoint it is about")
                .isNotBlank();
        String observed = hole.probe().observe();
        assertThat(observed)
                .as("%s is declared open but its probe observed CLOSED: the hole is closed, so the "
                        + "declaration must be deleted and the endpoint moved to GLOBAL_SCOPE_CASES. "
                        + "Probe said: %s", hole.endpoint(), observed)
                .startsWith("OPEN");
    }

    Stream<Arguments> knownOpenGlobalRowHoles() {
        return knownOpenGlobalRowHoles.stream().map(Arguments::of);
    }

    @Test
    @DisplayName("an endpoint is never both closed and declared open")
    void whenEndpointIsBothClosedAndOpen_thenFail() {
        Set<String> open = knownOpenGlobalRowHoles.stream()
                .map(OpenGlobalRowHole::endpoint)
                .collect(java.util.stream.Collectors.toSet());
        Set<String> openButClosed = GLOBAL_SCOPE_CASES.stream()
                .filter(kase -> kase.guard() != Guard.OPEN)
                .map(ScopeCase::endpoint)
                .filter(open::contains)
                .collect(java.util.stream.Collectors.toSet());

        assertThat(openButClosed).isEmpty();
        assertThat(open)
                .as("every OPEN row of the classification table must appear in the open list, or the "
                        + "table is claiming a hole nobody declared")
                .containsAll(GLOBAL_SCOPE_CASES.stream()
                        .filter(kase -> kase.guard() == Guard.OPEN)
                        .map(ScopeCase::endpoint)
                        .toList());
    }

    @Test
    @DisplayName("closing a hole shrinks the list: no closed endpoint may be declared open")
    void whenListIsStale_thenFail() {
        Set<String> open = knownOpenGlobalRowHoles.stream()
                .map(OpenGlobalRowHole::endpoint)
                .collect(java.util.stream.Collectors.toSet());

        assertThat(open)
                .as("A-2 (GET /internal/users/{id} and /filter) and A-3 (POST /internal/users) were "
                        + "closed by acl-global-row-scope; if any of them is back here, one of the "
                        + "two fixes was undone")
                .doesNotContain("GET /internal/users/{id}",
                        "GET /internal/users/filter",
                        "POST /internal/users");
    }

    // ------------------------------------------------------------------ the sweep

    @Test
    @DisplayName("every endpoint of users/companies is classified, so a new one must choose")
    void whenEveryGlobalRowEndpointIsClassified_thenNoUndeclaredOne() {
        Set<String> declared = GLOBAL_SCOPE_CASES.stream().map(ScopeCase::endpoint)
                .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
        Set<String> live = globalRowEndpointPatterns();

        assertThat(live)
                .as("these endpoints of UserController / MeController / CompanyController exist in "
                        + "the running application but are not classified in GLOBAL_SCOPE_CASES: a new "
                        + "endpoint has to pick CATALOG_403 (the operation is global) or the row guard "
                        + "(which rows the holder may touch) — nothing in the code used to say which")
                .isSubsetOf(declared);
        assertThat(declared)
                .as("these entries of GLOBAL_SCOPE_CASES do not match any live endpoint: the "
                        + "declaration drifted from the application")
                .isSubsetOf(live);
    }

    /** Every pattern mapped by the three controllers that reach a global row. */
    private Set<String> globalRowEndpointPatterns() {
        Set<Class<?>> controllers = Set.of(
                br.com.fusionlf.ecm.identity.web.internal.controller.UserController.class,
                br.com.fusionlf.ecm.identity.web.internal.controller.MeController.class,
                br.com.fusionlf.ecm.company.web.internal.controller.CompanyController.class);
        Set<String> patterns = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handlerMethod = entry.getValue();
            if (!controllers.contains(handlerMethod.getBeanType())) {
                continue;
            }
            for (String pattern : entry.getKey().getPatternValues()) {
                for (org.springframework.web.bind.annotation.RequestMethod method
                        : entry.getKey().getMethodsCondition().getMethods()) {
                    patterns.add(method.name() + " " + pattern);
                }
            }
        }
        return patterns;
    }
}
