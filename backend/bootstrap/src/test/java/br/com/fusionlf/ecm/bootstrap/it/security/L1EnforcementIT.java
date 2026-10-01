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
}
