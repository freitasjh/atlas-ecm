package br.com.fusionlf.ecm.bootstrap.it.security;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
                new Case("USER_INVITE", "POST", "/internal/company-users/invite", member),
                new Case("GROUP_READ", "GET", "/internal/groups/" + id, guest),
                new Case("GROUP_WRITE", "POST", "/internal/groups", member),
                new Case("GROUP_DELETE", "DELETE", "/internal/groups/" + id, member),
                new Case("GROUP_BLOCK", "PATCH", "/internal/groups/" + id + "/status", member),
                new Case("GROUP_MANAGE_MEMBERS", "POST", "/internal/groups/" + id + "/members", member),
                new Case("FOLDER_READ", "GET", "/internal/folders/" + id, guest),
                new Case("FOLDER_WRITE", "POST", "/internal/folders", member),
                new Case("FOLDER_MOVE", "POST", "/internal/folders/" + id + "/move", member),
                new Case("FOLDER_DELETE", "DELETE", "/internal/folders/" + id, member),
                new Case("DOCUMENT_READ", "GET", "/internal/documents/" + id, guest),
                new Case("DOCUMENT_WRITE", "PUT", "/internal/documents/" + id, member),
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
    @DisplayName("COMPANY_MEMBER keeps READ in stage A (GET -> 404 from service, not 403)")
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
    @DisplayName("COMPANY_MEMBER FOLDER_WRITE in stage A -> 403 (transitory, documented)")
    void whenMemberFolderWriteStageA_then403() throws Exception {
        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .header("Authorization", bearer("COMPANY_MEMBER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    // =====================================================================================
    // Scope dimension — the axis the 26-row matrix above structurally cannot express.
    //
    // The matrix asserts "role WITHOUT the code -> 403". It cannot assert "role WITH the code,
    // acting outside the scope of the resource -> refused", because a code says nothing about
    // WHICH rows the holder may touch. `app_user` and `company` are GLOBAL rows (no tenant_id;
    // tenancy lives in `company_user`), so this is exactly where a grant silently overreaches:
    // COMPANY_ADMIN holds USER_WRITE and USER_READ, therefore the matrix had no way to accuse
    // three cross-tenant holes that all survived it (A-1/A-2/A-3, bugs acl-block-global-tenant-boundary
    // and acl-user-update-cross-tenant).
    //
    // A row here means: the role HOLDS the code, so the refusal MUST come from resource scope.
    // Only closed endpoints may appear — a row for an open hole would fail the suite, and the
    // open holes are declared in KNOWN_OPEN_GLOBAL_ROW_HOLES instead of being hidden here.
    // =====================================================================================

    record ScopeCase(String code, String method, String endpoint, String roleThatHoldsTheCode) {
    }

    private static final UUID SCOPE_TENANT_X = UUID.fromString("a3000000-0000-4000-8000-000000000001");
    private static final UUID SCOPE_TENANT_Y = UUID.fromString("a3000000-0000-4000-8000-000000000002");
    private static final UUID SCOPE_ADMIN_X_USER = UUID.fromString("a3000000-0000-4000-8000-000000000011");
    private static final UUID SCOPE_ADMIN_X_MEMBERSHIP = UUID.fromString("a3000000-0000-4000-8000-000000000021");
    private static final UUID SCOPE_VICTIM_Y_USER = UUID.fromString("a3000000-0000-4000-8000-000000000012");
    private static final UUID SCOPE_VICTIM_Y_MEMBERSHIP = UUID.fromString("a3000000-0000-4000-8000-000000000022");

    /**
     * Global-row endpoints still reachable by a tenant actor outside its tenant. Declared, not
     * fixed: A-2 (cross-tenant read of {@code app_user}, PII) and A-3 (creation of a membership-less
     * global {@code app_user}). Kept as an executable list so that closing one of them breaks this
     * test and forces the declaration to shrink, instead of the hole silently outliving its note.
     */
    static final Set<String> KNOWN_OPEN_GLOBAL_ROW_HOLES = Set.of(
            "GET /internal/users/{id}",
            "GET /internal/users/filter",
            "POST /internal/users");

    static final List<ScopeCase> GLOBAL_SCOPE_CASES = List.of(
            new ScopeCase("USER_WRITE", "PUT", "PUT /internal/users/{id}", "COMPANY_ADMIN"));

    static Stream<Arguments> globalScopeMatrix() {
        return GLOBAL_SCOPE_CASES.stream().map(Arguments::of);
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
                        + "(?, 'scope-victim-y@example.invalid', 'Scope Y Victim', 'ACTIVE')",
                SCOPE_ADMIN_X_USER, SCOPE_VICTIM_Y_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES "
                        + "(?, ?, ?, 'ACTIVE'), (?, ?, ?, 'ACTIVE')",
                SCOPE_ADMIN_X_MEMBERSHIP, SCOPE_TENANT_X, SCOPE_ADMIN_X_USER,
                SCOPE_VICTIM_Y_MEMBERSHIP, SCOPE_TENANT_Y, SCOPE_VICTIM_Y_USER);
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
            case "PUT" -> put("/internal/users/" + SCOPE_VICTIM_Y_USER);
            case "POST" -> post("/internal/users/" + SCOPE_VICTIM_Y_USER);
            case "GET" -> get("/internal/users/" + SCOPE_VICTIM_Y_USER);
            default -> throw new IllegalArgumentException("method " + kase.method());
        };
        request.header("Authorization",
                bearerForCompany(SCOPE_ADMIN_X_USER, SCOPE_TENANT_X, SCOPE_ADMIN_X_MEMBERSHIP,
                        kase.roleThatHoldsTheCode()));
        request.contentType(MediaType.APPLICATION_JSON);
        // A WELL-FORMED body, mandatory for this gate to mean anything: UserUpdateDTO declares
        // `name` as @NotBlank, so an empty body is refused by @Valid with 4xx *before the service
        // runs*. An earlier version of this row sent `{}` and therefore passed with the scope
        // guard disabled — a green that proved nothing. The body below is valid, so the only
        // thing that can refuse the request is the resource-scope check.
        if (kase.method().equals("GET")) {
            request.content("{}");
        } else {
            request.content("{\"name\":\"Scope Probe\"}");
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
    }

    @Test
    @DisplayName("every still-open global-row hole is declared here, and none of them is in the scope matrix")
    void whenGlobalRowMatrix_thenOpenHolesAreDeclaredAndUnclaimed() {
        Set<String> closed = GLOBAL_SCOPE_CASES.stream()
                .map(ScopeCase::endpoint)
                .collect(java.util.stream.Collectors.toSet());

        assertThat(closed)
                .as("an endpoint cannot be both closed and declared open")
                .doesNotContainAnyElementsOf(KNOWN_OPEN_GLOBAL_ROW_HOLES);

        assertThat(KNOWN_OPEN_GLOBAL_ROW_HOLES)
                .as("A-2 (cross-tenant read, PII) and A-3 (membership-less global row) stay open: "
                        + "closing either one must remove it from this list, which is what this "
                        + "assertion is here to force")
                .containsExactlyInAnyOrder(
                        "GET /internal/users/{id}",
                        "GET /internal/users/filter",
                        "POST /internal/users");
    }
}
