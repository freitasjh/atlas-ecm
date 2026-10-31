package br.com.fusionlf.ecm.metadata.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RBAC matrix for document type management.
 *
 * <p>Standalone MockMvc bypasses the security filter chain, so 401/403 at
 * runtime cannot be exercised here — the auth gate is the
 * {@code @HasPermission} annotation itself, asserted present on every
 * endpoint below. Runtime 401 is enforced by the JwtAuthenticationFilter in
 * front of these controllers; permission values are consumed by the future
 * access-control module. T3 OR contract: full update requires TYPE_WRITE
 * (PUT), status-only requires TYPE_BLOCK (PATCH /status).
 */
class DocumentTypeSecurityIT {

    private static final Map<String, String> EXPECTED = Map.of(
            "create", "TYPE_WRITE",
            "filter", "TYPE_READ",
            "findById", "TYPE_READ",
            "update", "TYPE_WRITE",
            "patchStatus", "TYPE_BLOCK",
            "delete", "TYPE_DELETE",
            "addField", "TYPE_WRITE",
            "removeField", "TYPE_WRITE",
            "updateField", "TYPE_WRITE");

    @Test
    @DisplayName("whenEndpointsMapped_thenHasPermissionPresentOnAll")
    void whenEndpointsMapped_thenHasPermissionPresentOnAll() {
        for (Map.Entry<String, String> entry : EXPECTED.entrySet()) {
            Method method = findMethod(entry.getKey());
            HasPermission annotation = method.getAnnotation(HasPermission.class);
            assertThat(annotation)
                    .as("method %s must carry @HasPermission", entry.getKey())
                    .isNotNull();
            assertThat(annotation.value())
                    .as("method %s permission", entry.getKey())
                    .isEqualTo(entry.getValue());
        }
    }

    @Test
    @DisplayName("whenT3Contract_thenPutWriteAndPatchBlock")
    void whenT3Contract_thenPutWriteAndPatchBlock() {
        assertThat(findMethod("update").getAnnotation(HasPermission.class).value())
                .isEqualTo("TYPE_WRITE");
        assertThat(findMethod("patchStatus").getAnnotation(HasPermission.class).value())
                .isEqualTo("TYPE_BLOCK");
    }

    private Method findMethod(String name) {
        for (Method method : DocumentTypeController.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return method;
            }
        }
        throw new IllegalStateException("method not found: " + name);
    }
}
