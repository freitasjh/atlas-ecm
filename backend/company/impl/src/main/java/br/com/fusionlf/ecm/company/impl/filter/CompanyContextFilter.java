package br.com.fusionlf.ecm.company.impl.filter;

import br.com.fusionlf.ecm.company.impl.context.CompanyContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.UUID;

@Component
public class CompanyContextFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(CompanyContextFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            String cid = request.getHeader("X-Company-Id");
            if (cid == null || cid.isBlank()) {
                cid = extractCompanyIdFromJwt();
            }
            if (cid != null && !cid.isBlank()) {
                try {
                    CompanyContext.setCurrentCompanyId(UUID.fromString(cid.trim()));
                } catch (IllegalArgumentException e) {
                    log.warn("Invalid X-Company-Id / companyId claim value: {}", cid);
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            CompanyContext.clear();
        }
    }

    private String extractCompanyIdFromJwt() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null || auth.getPrincipal() == null) {
                return null;
            }
            Object principal = auth.getPrincipal();
            Method getClaim = null;
            try {
                getClaim = principal.getClass().getMethod("getClaim", String.class);
            } catch (NoSuchMethodException ignored) {
                return null;
            }
            Object claim = getClaim.invoke(principal, "companyId");
            if (claim != null) {
                return claim.toString();
            }
            claim = getClaim.invoke(principal, "company_id");
            if (claim != null) {
                return claim.toString();
            }
        } catch (Exception e) {
            log.debug("Unable to extract companyId from JWT", e);
        }
        return null;
    }
}
