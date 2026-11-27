package br.com.fusionlf.ecm.document.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentLockCheckoutDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentLockForceUnlockDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentLockResponseDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** BE-06: the HTTP surface is a contract; assert the exact routes, L1 codes and wire fields. */
class DocumentLockWebContractTest {

    private static final Set<String> ALLOWED_PARAMS = Set.of("documentId", "request", "lockToken",
            "comment", "file", "metadataJson", "versionKind");

    @Test
    @DisplayName("five /internal routes with exact L1 and no /v1 segment")
    void routesAndPermissionsAreExact() {
        Class<?> controller = DocumentLockControllerV1.class;
        assertThat(controller.getAnnotation(RestController.class)).isNotNull();
        assertThat(controller.getAnnotation(TenantScoped.class)).isNotNull();
        assertThat(controller.getAnnotation(Validated.class)).isNotNull();
        assertThat(controller.getAnnotation(RequestMapping.class).value()).containsExactly("/internal/documents/{documentId}");

        assertRoute("getLock", GetMapping.class, "/lock", "DOCUMENT_READ");
        assertRoute("checkOut", PostMapping.class, "/check-out", "DOCUMENT_WRITE");
        assertRoute("discard", DeleteMapping.class, "/lock", "DOCUMENT_WRITE");
        assertRoute("checkIn", PostMapping.class, "/check-in", "DOCUMENT_WRITE");
        assertRoute("forceUnlock", PostMapping.class, "/force-unlock", "DOCUMENT_WRITE");

        for (String route : List.of("getLock", "checkOut", "discard", "checkIn", "forceUnlock")) {
            Method method = method(route);
            assertThat(Arrays.stream(method.getParameterAnnotations()).flatMap(Arrays::stream)
                    .filter(a -> a instanceof RequestParam).count())
                    .as("no client-supplied companyId, holder or baseVersionId on " + route)
                    .isLessThanOrEqualTo(5);
            assertThat(Arrays.stream(method.getParameterAnnotations()).flatMap(Arrays::stream)
                    .filter(a -> a instanceof RequestParam)
                    .map(a -> ((RequestParam) a).value())
                    .filter(name -> !name.isEmpty())
                    .toList()).allSatisfy(name -> assertThat(ALLOWED_PARAMS).contains(name));
        }
    }

    @Test
    @DisplayName("GET /lock response exposes exactly the nine approved fields")
    void responseFieldsAreExact() {
        Set<String> fields = Arrays.stream(DocumentLockResponseDTO.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertThat(fields).containsExactlyInAnyOrder("documentId", "companyId", "lockToken",
                "holderCompanyUserId", "baseVersionId", "comment", "acquiredAt", "expiresAt", "expired");
        assertThat(fields).doesNotContain("reason", "email", "holderName", "companyName");
    }

    @Test
    @DisplayName("input DTOs validate only client-owned fields; check-in params are optional and service-validated")
    void inputsAreValidated() {
        Field checkoutComment = field(DocumentLockCheckoutDTO.class, "comment");
        assertThat(checkoutComment.getAnnotation(Size.class).max()).isEqualTo(1000);
        Field forceReason = field(DocumentLockForceUnlockDTO.class, "reason");
        assertThat(forceReason.getAnnotation(Size.class).max()).isEqualTo(255);

        Method checkIn = method("checkIn");
        assertThat(paramAnnotations(checkIn, 1)).contains(RequestParam.class)
                .doesNotContain(NotNull.class);
        assertThat(paramAnnotations(checkIn, 2)).contains(RequestParam.class)
                .doesNotContain(NotBlank.class);
        assertThat(requestParam(checkIn, 1).required()).isFalse();
        assertThat(requestParam(checkIn, 2).required()).isFalse();
        assertThat(paramAnnotations(method("checkOut"), 1)).contains(Valid.class, ModelAttribute.class);
        assertThat(paramAnnotations(method("forceUnlock"), 1)).contains(Valid.class, ModelAttribute.class);
    }

    private static void assertRoute(String methodName, Class<? extends Annotation> mapping,
                                    String path, String permission) {
        Method method = method(methodName);
        Annotation route = method.getAnnotation(mapping);
        assertThat(route).as(methodName + " must carry " + mapping.getSimpleName()).isNotNull();
        assertThat((String[]) invokeValue(route)).containsExactly(path);
        assertThat(method.getAnnotation(HasPermission.class).value()).isEqualTo(permission);
    }

    private static Object invokeValue(Annotation annotation) {
        try {
            return annotation.annotationType().getMethod("value").invoke(annotation);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Method method(String name) {
        return Arrays.stream(DocumentLockControllerV1.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
    }

    private static Field field(Class<?> type, String name) {
        try {
            return type.getDeclaredField(name);
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Class<? extends Annotation>> paramAnnotations(Method method, int index) {
        return Arrays.stream(method.getParameterAnnotations()[index]).map(Annotation::annotationType).toList();
    }

    private static RequestParam requestParam(Method method, int index) {
        return Arrays.stream(method.getParameterAnnotations()[index])
                .filter(a -> a instanceof RequestParam).map(a -> (RequestParam) a).findFirst().orElseThrow();
    }
}
