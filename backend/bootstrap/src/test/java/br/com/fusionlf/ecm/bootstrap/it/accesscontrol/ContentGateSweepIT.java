package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B6.2 anti-forgetting gate (MT-B6.2-02).
 *
 * <p>Proves the structural half of C4 ({@code L1} always, {@code L2} always, no parallel path)
 * that no behavioral test can observe:</p>
 * <ul>
 *   <li>every ACL internal route is {@link TenantScoped} and carries {@link HasPermission};</li>
 *   <li>every content route carries {@link HasPermission} (L1);</li>
 *   <li>no controller injects a repository, an implementation class or the {@link AclGate}, so L2
 *       can only be reached through a service;</li>
 *   <li>every content service implementation does hold the {@link AclGate} collaborator;</li>
 *   <li>both permission controllers share a single collaborator, so folder and document rules
 *       cannot diverge.</li>
 * </ul>
 */
class ContentGateSweepIT extends AbstractIT {

    private static final String ACL_ROUTE_PREFIX = "/internal/folders/{id}/permissions";
    private static final String DOCUMENT_ACL_ROUTE_PREFIX = "/internal/documents/{id}/permissions";
    private static final List<String> CONTENT_PREFIXES =
            List.of("/internal/folders", "/internal/documents");
    private static final List<String> CONTENT_SERVICES = List.of(
            "br.com.fusionlf.ecm.document.impl.service.FolderServiceImpl",
            "br.com.fusionlf.ecm.document.impl.service.DocumentServiceImpl",
            "br.com.fusionlf.ecm.document.impl.service.DocumentVersionServiceImpl");
    private static final List<String> PERMISSION_CONTROLLERS = List.of(
            "br.com.fusionlf.ecm.accesscontrol.web.internal.controller.NodePermissionController",
            "br.com.fusionlf.ecm.accesscontrol.web.internal.controller.DocumentPermissionController");

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    @DisplayName("every ACL internal route is @TenantScoped and carries L1")
    void whenAclInternalRoutes_thenAllTenantScopedAndGuarded() {
        Set<String> failures = new TreeSet<>();
        int aclRoutes = 0;
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handler = entry.getValue();
            for (String pattern : entry.getKey().getPatternValues()) {
                if (!isAclPermissionRoute(pattern)) {
                    continue;
                }
                aclRoutes++;
                if (!hasTenantScope(handler) || !hasL1(handler)) {
                    failures.add(pattern + " -> tenant=" + hasTenantScope(handler) + " l1=" + hasL1(handler));
                }
            }
        }

        assertThat(aclRoutes).as("P1-P8 must stay mapped").isEqualTo(8);
        assertThat(failures).as("every ACL internal route must be @TenantScoped with L1").isEmpty();
    }

    @Test
    @DisplayName("every content route carries L1")
    void whenContentRoutes_thenAllGuarded() {
        Set<String> unguarded = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handler = entry.getValue();
            for (String pattern : entry.getKey().getPatternValues()) {
                if (isContentRoute(pattern) && !hasL1(handler)) {
                    unguarded.add(pattern);
                }
            }
        }

        assertThat(unguarded).as("every content route must carry @HasPermission").isEmpty();
    }

    @Test
    @DisplayName("no controller injects a repository, an impl class or the AclGate")
    void whenControllers_thenNoRepositoryNoGateNoImpl() throws ClassNotFoundException {
        Set<String> leaks = new TreeSet<>();
        for (Class<?> controller : controllerTypes()) {
            Set<Class<?>> dependencies = collaboratorTypes(controller);
            for (Class<?> dependency : dependencies) {
                String typeName = dependency.getName();
                if (AclGate.class.isAssignableFrom(dependency)
                        || typeName.contains(".repository.")
                        || typeName.contains(".impl.")) {
                    leaks.add(controller.getSimpleName() + " -> " + typeName);
                }
            }
        }

        assertThat(leaks).as("controllers must reach persistence and L2 only through services").isEmpty();
    }

    @Test
    @DisplayName("every content service implementation holds the AclGate collaborator")
    void whenContentServices_thenAllHoldTheGate() throws ClassNotFoundException {
        Set<String> withoutGate = new TreeSet<>();
        for (String service : CONTENT_SERVICES) {
            Class<?> type = Class.forName(service);
            if (collaboratorTypes(type).stream().noneMatch(AclGate.class::isAssignableFrom)) {
                withoutGate.add(service);
            }
        }

        assertThat(withoutGate).as("L2 must be reachable inside every content service").isEmpty();
    }

    @Test
    @DisplayName("folder and document permission controllers share one collaborator")
    void whenPermissionControllers_thenSameCollaborators() throws ClassNotFoundException {
        Set<Class<?>> folder = collaboratorTypes(Class.forName(PERMISSION_CONTROLLERS.get(0)));
        Set<Class<?>> document = collaboratorTypes(Class.forName(PERMISSION_CONTROLLERS.get(1)));

        assertThat(folder).as("duplicated rules between the two controllers are a contract break")
                .isEqualTo(document)
                .contains(Class.forName("br.com.fusionlf.ecm.accesscontrol.web.internal.controller."
                        + "PermissionEndpointSupport"));
    }

    @Test
    @DisplayName("no permission controller declares an ACL rule of its own")
    void whenPermissionControllers_thenNoInlineAclRule() throws ClassNotFoundException {
        for (String controller : PERMISSION_CONTROLLERS) {
            Class<?> type = Class.forName(controller);
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertThat(constructor.getParameterCount())
                        .as("%s must only receive the shared collaborator", controller).isEqualTo(1);
            }
            for (Field field : type.getDeclaredFields()) {
                if (field.isSynthetic() || java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                assertThat(field.getType().getName())
                        .as("%s must not hold a collaborator other than the shared one", controller)
                        .endsWith("PermissionEndpointSupport");
            }
        }
    }

    @Test
    @DisplayName("sweep is able to fail: unannotated and gate-holding handlers are detected")
    void whenUnclassifiedHandler_thenSweepDetectsIt() throws NoSuchMethodException {
        HandlerMethod unguarded = new HandlerMethod(new UnguardedHandler(),
                UnguardedHandler.class.getMethod("leak"));
        HandlerMethod scoped = new HandlerMethod(new ScopedHandler(),
                ScopedHandler.class.getMethod("scoped"));
        HandlerMethod leaking = new HandlerMethod(new GateLeakingHandler(null),
                GateLeakingHandler.class.getMethod("leak"));

        assertThat(hasL1(unguarded)).isFalse();
        assertThat(hasL1(scoped)).isTrue();
        assertThat(hasTenantScope(unguarded)).isFalse();
        assertThat(isAclPermissionRoute(ACL_ROUTE_PREFIX)).isTrue();
        assertThat(isContentRoute("/internal/folders")).isTrue();
        assertThat(isContentRoute("/internal/companies")).isFalse();
        assertThat(collaboratorTypes(leaking.getBeanType()))
                .anyMatch(AclGate.class::isAssignableFrom);
    }

    private Set<Class<?>> controllerTypes() {
        Set<Class<?>> controllers = new java.util.LinkedHashSet<>();
        for (HandlerMethod handler : handlerMapping.getHandlerMethods().values()) {
            controllers.add(handler.getBeanType());
        }
        return controllers;
    }

    private Set<Class<?>> collaboratorTypes(Class<?> type) {
        Set<Class<?>> types = new java.util.LinkedHashSet<>();
        for (Field field : type.getDeclaredFields()) {
            if (!field.isSynthetic() && !java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                types.add(field.getType());
            }
        }
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            for (Class<?> parameter : constructor.getParameterTypes()) {
                types.add(parameter);
            }
        }
        return types;
    }

    private boolean isAclPermissionRoute(String pattern) {
        return pattern != null && (pattern.startsWith(ACL_ROUTE_PREFIX)
                || pattern.startsWith(DOCUMENT_ACL_ROUTE_PREFIX));
    }

    private boolean isContentRoute(String pattern) {
        if (pattern == null) {
            return false;
        }
        return CONTENT_PREFIXES.stream().anyMatch(prefix -> pattern.equals(prefix)
                || pattern.startsWith(prefix + "/") || pattern.startsWith(prefix + "{"));
    }

    private boolean hasL1(HandlerMethod handler) {
        return AnnotatedElementUtils.hasAnnotation(handler.getMethod(), HasPermission.class)
                || AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), HasPermission.class);
    }

    private boolean hasTenantScope(HandlerMethod handler) {
        return AnnotatedElementUtils.hasAnnotation(handler.getMethod(), TenantScoped.class)
                || AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), TenantScoped.class);
    }

    static class UnguardedHandler {
        public String leak() {
            return "leak";
        }
    }

    @TenantScoped
    static class ScopedHandler {
        @HasPermission("FOLDER_READ")
        public String scoped() {
            return "ok";
        }
    }

    static class GateLeakingHandler {
        private final AclGate gate;

        GateLeakingHandler(AclGate gate) {
            this.gate = gate;
        }

        public String leak() {
            return gate.toString();
        }
    }
}
