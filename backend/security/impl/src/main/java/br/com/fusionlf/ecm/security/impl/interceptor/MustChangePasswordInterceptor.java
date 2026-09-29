package br.com.fusionlf.ecm.security.impl.interceptor;

import br.com.fusionlf.atlas.ecm.security.api.auth.AuthenticatedPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.Set;

@Component
public class MustChangePasswordInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(MustChangePasswordInterceptor.class);

    static final String CODE = "PASSWORD_CHANGE_REQUIRED";

    private static final Set<String> ALLOWLIST = Set.of(
            "POST /internal/auth/login",
            "POST /internal/auth/change-password",
            "GET /internal/users/me",
            "POST /internal/auth/logout");

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request,
                             @NonNull HttpServletResponse response,
                             @NonNull Object handler) throws Exception {
        AuthenticatedPrincipal principal = currentPrincipal();
        if (principal == null) {
            return true;
        }
        if (principal.getRoles().contains("PLATFORM_ADMIN")) {
            return true;
        }
        if (!principal.isMustChangePassword()) {
            return true;
        }
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isBlank() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        if (!path.startsWith("/internal/")) {
            return true;
        }
        String key = request.getMethod() + " " + path;
        if (ALLOWLIST.contains(key)) {
            return true;
        }
        log.warn("Blocked must-change-password access to {}", key);
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        String body = "{\"code\":\"" + CODE + "\",\"message\":\"Password change required\",\"status\":403}";
        response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        return false;
    }

    private AuthenticatedPrincipal currentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof AuthenticatedPrincipal authenticated) {
            return authenticated;
        }
        return null;
    }
}
