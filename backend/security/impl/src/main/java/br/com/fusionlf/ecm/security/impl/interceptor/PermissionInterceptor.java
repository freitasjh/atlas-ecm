package br.com.fusionlf.ecm.security.impl.interceptor;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.security.impl.permission.PermissionEvaluator;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Component
public class PermissionInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(PermissionInterceptor.class);

    private final PermissionEvaluator evaluator;

    public PermissionInterceptor(PermissionEvaluator evaluator) {
        this.evaluator = evaluator;
    }

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request,
                             @NonNull HttpServletResponse response,
                             @NonNull Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        HasPermission required = handlerMethod.getMethodAnnotation(HasPermission.class);
        if (required == null) {
            required = handlerMethod.getBeanType().getAnnotation(HasPermission.class);
        }
        if (required == null) {
            return true;
        }
        String code = required.value();
        if (!evaluator.isKnownCode(code)) {
            log.error("Denying request with unknown permission code={} uri={}",
                    code, request.getRequestURI());
            deny(response, request.getRequestURI(), code);
            return false;
        }
        if (evaluator.isAllowed(currentRoles(), code)) {
            return true;
        }
        deny(response, request.getRequestURI(), code);
        return false;
    }

    private List<String> currentRoles() {
        List<String> contextRoles = CompanyContext.getCurrentRoles();
        if (contextRoles != null && !contextRoles.isEmpty()) {
            return contextRoles;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return List.of();
        }
        Collection<? extends GrantedAuthority> authorities = auth.getAuthorities();
        if (authorities == null || authorities.isEmpty()) {
            return List.of();
        }
        List<String> roles = new ArrayList<>(authorities.size());
        for (GrantedAuthority authority : authorities) {
            if (authority != null && authority.getAuthority() != null
                    && !authority.getAuthority().isBlank()) {
                roles.add(authority.getAuthority());
            }
        }
        return roles;
    }

    private void deny(HttpServletResponse response, String uri, String code) throws Exception {
        log.warn("Forbidden: access to {} required permission={}", uri, code);
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        String body = "{\"message\":\"Forbidden: authentication required\",\"status\":403}";
        response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
    }
}
