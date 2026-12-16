package br.com.fusionlf.ecm.bootstrap.it;

import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BE-45 anti-forgetting gate: every {@code /internal/**} route must be
 * {@link TenantScoped} or explicitly allowlisted (management plane, auth,
 * public registrations/accept, self user). A new unclassified route fails the
 * build — same spirit as the {@code @HasPermission} sweep.
 */
class TenantScopedRouteSweepIT extends AbstractIT {

    /**
     * Routes intentionally outside the tenant guard: management plane
     * (company registration), authentication, public onboarding and the
     * authenticated self endpoint. The retention purge ({@code /internal/
     * audit/retention/**}) and legal-hold ({@code /internal/audit/
     * legal-holds/**}) surfaces are platform-tenantless by design (F1/F2):
     * a global/tenant-wide actor's JWT may carry no company claim, so the
     * guard cannot run at the boundary — tenant scope is enforced inside
     * the services (anti-oracle 404 / platform-admin 403). The LGPD erasure
     * surface ({@code /internal/users/{userId}/erasure-requests/**}) is the
     * same case (C-11/ADR-002): erasure is GLOBAL over an app_user id, the
     * actor is a tenantless PLATFORM_ADMIN, and the platform-only
     * {@code USER_ERASE} code plus the confirm-time subject check decide scope
     * before/inside the service — never a tenant claim at this boundary.
     */
    static final Set<String> ALLOWLIST = Set.of(
            "/internal/companies",
            "/internal/registrations",
            "/internal/auth",
            "/internal/company-users/accept",
            "/internal/users/me",
            "/internal/audit/retention",
            "/internal/audit/legal-holds",
            "/internal/users/{userId}/erasure-requests");

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    @DisplayName("every /internal/** route is @TenantScoped or allowlisted")
    void whenSweepingInternalRoutes_thenAllClassified() {
        Set<String> unclassified = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handlerMethod = entry.getValue();
            for (String pattern : entry.getKey().getPatternValues()) {
                if (!isClassified(handlerMethod, pattern, ALLOWLIST)) {
                    unclassified.add(entry.getKey() + " -> " + pattern);
                }
            }
        }

        assertThat(unclassified)
                .as("every /internal/** route must be @TenantScoped or in the allowlist")
                .isEmpty();
    }

    @Test
    @DisplayName("sweep is able to fail: unannotated /internal route is detected")
    void whenUnclassifiedHandler_thenSweepDetectsIt() throws NoSuchMethodException {
        HandlerMethod handlerMethod = new HandlerMethod(new UnclassifiedHandler(),
                UnclassifiedHandler.class.getMethod("leak"));

        assertThat(isClassified(handlerMethod, "/internal/leak", Set.of())).isFalse();
        assertThat(isClassified(handlerMethod, "/internal/leak", Set.of("/internal/leak"))).isTrue();
        assertThat(isClassified(handlerMethod, "/public/leak", Set.of())).isTrue();
    }

    @Test
    @DisplayName("sweep accepts annotated /internal route")
    void whenClassifiedHandler_thenSweepAccepts() throws NoSuchMethodException {
        HandlerMethod handlerMethod = new HandlerMethod(new ClassifiedHandler(),
                ClassifiedHandler.class.getMethod("scoped"));

        assertThat(isClassified(handlerMethod, "/internal/scoped", Set.of())).isTrue();
    }

    static boolean isClassified(HandlerMethod handlerMethod, String pattern, Set<String> allowlist) {
        if (pattern == null || !pattern.startsWith("/internal/")) {
            return true;
        }
        if (allowlist.contains(pattern)) {
            return true;
        }
        if (allowlist.stream().anyMatch(entry -> pattern.startsWith(entry + "/"))) {
            return true;
        }
        return AnnotatedElementUtils.hasAnnotation(handlerMethod.getMethod(), TenantScoped.class)
                || AnnotatedElementUtils.hasAnnotation(handlerMethod.getBeanType(), TenantScoped.class);
    }

    /** Plain classes (no Spring stereotype) to avoid accidental component scan. */
    static class UnclassifiedHandler {
        public String leak() {
            return "leak";
        }
    }

    @TenantScoped
    static class ClassifiedHandler {
        public String scoped() {
            return "ok";
        }
    }
}
