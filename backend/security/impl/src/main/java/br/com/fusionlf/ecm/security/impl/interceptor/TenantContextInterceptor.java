package br.com.fusionlf.ecm.security.impl.interceptor;

import br.com.fusionlf.ecm.commons.api.tenant.TenantResolver;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

/**
 * Fail-closed tenant guard for {@link TenantScoped} routes (ADR-015).
 *
 * <p>Runs after {@code PermissionInterceptor}: when a tenant-scoped handler is
 * reached without a resolved company context, it answers a uniform 404 and never
 * invokes the handler. Applies to every role without exception.</p>
 */
@Component
public class TenantContextInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(TenantContextInterceptor.class);

    private final TenantResolver tenantResolver;

    public TenantContextInterceptor(TenantResolver tenantResolver) {
        this.tenantResolver = tenantResolver;
    }

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request,
                             @NonNull HttpServletResponse response,
                             @NonNull Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        if (!isTenantScoped(handlerMethod)) {
            return true;
        }
        if (tenantResolver.getCurrentCompanyId() != null) {
            return true;
        }
        log.warn("Uniform 404: tenant-scoped route without company context method={} {}",
                request.getMethod(), request.getRequestURI());
        response.setStatus(HttpStatus.NOT_FOUND.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        String body = "{\"message\":\"Resource not found\",\"status\":404}";
        response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        return false;
    }

    private boolean isTenantScoped(HandlerMethod handlerMethod) {
        if (AnnotatedElementUtils.hasAnnotation(handlerMethod.getMethod(), TenantScoped.class)) {
            return true;
        }
        return AnnotatedElementUtils.hasAnnotation(handlerMethod.getBeanType(), TenantScoped.class);
    }
}
