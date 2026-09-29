package br.com.fusionlf.atlas.ecm.impl.filter;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class CompanyContextFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(CompanyContextFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
                UUID companyId = resolveCompanyId(auth);
                UUID userId = resolveUserId(auth);
                UUID companyUserId = resolveCompanyUserId(auth);
                List<String> roles = resolveRoles(auth);
                if (companyId != null || userId != null || companyUserId != null || !roles.isEmpty()) {
                    CompanyContext.set(companyId, userId, companyUserId, roles);
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            CompanyContext.clear();
        }
    }

    private UUID resolveCompanyId(Authentication auth) {
        String cid = extractTokenAttribute(auth, "company_id");
        if (cid == null || cid.isBlank()) {
            cid = extractTokenAttribute(auth, "companyId");
        }
        if (cid == null || cid.isBlank()) {
            cid = extractClaimAsString(auth, "company_id");
        }
        if (cid == null || cid.isBlank()) {
            cid = extractClaimAsString(auth, "companyId");
        }
        if (cid == null || cid.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(cid.trim());
        } catch (IllegalArgumentException e) {
            log.warn("Invalid company_id claim value: {}", cid);
            return null;
        }
    }

    private UUID resolveUserId(Authentication auth) {
        String sub = auth.getName();
        UUID fromSub = tryParseUuid(sub);
        if (fromSub != null) {
            return fromSub;
        }
        String uid = extractClaimAsString(auth, "user_id");
        if (uid == null || uid.isBlank()) {
            uid = extractClaimAsString(auth, "userId");
        }
        if (uid == null || uid.isBlank()) {
            uid = extractSubject(auth);
        }
        UUID parsed = tryParseUuid(uid);
        if (parsed == null && uid != null && !uid.isBlank()) {
            log.warn("Invalid sub / user_id claim value: {}", uid);
        }
        return parsed;
    }

    private UUID resolveCompanyUserId(Authentication auth) {
        String cu = extractClaimAsString(auth, "company_user_id");
        if (cu == null || cu.isBlank()) {
            cu = extractClaimAsString(auth, "companyUserId");
        }
        return tryParseUuid(cu);
    }

    private List<String> resolveRoles(Authentication auth) {
        List<String> fromClaim = extractArrayClaim(auth, "roles");
        if (!fromClaim.isEmpty()) {
            return fromClaim;
        }
        if (auth.getAuthorities() != null) {
            Collection<? extends GrantedAuthority> authorities = auth.getAuthorities();
            List<String> roles = new ArrayList<>(authorities.size());
            for (GrantedAuthority ga : authorities) {
                if (ga != null && ga.getAuthority() != null && !ga.getAuthority().isBlank()) {
                    roles.add(normalizeRole(ga.getAuthority()));
                }
            }
            return roles;
        }
        return List.of();
    }

    private String normalizeRole(String authority) {
        if (authority.startsWith("ROLE_")) {
            return authority.substring("ROLE_".length());
        }
        return authority;
    }

    private UUID tryParseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private String extractTokenAttribute(Authentication auth, String name) {
        try {
            Method getTokenAttributes = auth.getClass().getMethod("getTokenAttributes");
            Object attrs = getTokenAttributes.invoke(auth);
            if (attrs instanceof Map<?, ?> map) {
                Object value = map.get(name);
                return value == null ? null : value.toString();
            }
        } catch (NoSuchMethodException ignored) {
        } catch (Exception e) {
            log.debug("Unable to extract token attribute {} from authentication", name, e);
        }
        return null;
    }

    private Object principal(Authentication auth) {
        try {
            return auth.getPrincipal();
        } catch (Exception e) {
            log.debug("Unable to read authentication principal", e);
            return null;
        }
    }

    private String extractClaimAsString(Authentication auth, String name) {
        try {
            Object p = principal(auth);
            if (p == null) {
                return null;
            }
            Method getClaim;
            try {
                getClaim = p.getClass().getMethod("getClaim", String.class);
            } catch (NoSuchMethodException e) {
                return null;
            }
            Object claim = getClaim.invoke(p, name);
            if (claim == null) {
                return null;
            }
            try {
                Method asString = claim.getClass().getMethod("asString");
                Object value = asString.invoke(claim);
                if (value != null) {
                    return value.toString();
                }
                return null;
            } catch (NoSuchMethodException ignored) {
            }
            return claim.toString();
        } catch (Exception e) {
            log.debug("Unable to extract claim {} from authentication", name, e);
            return null;
        }
    }

    private List<String> extractArrayClaim(Authentication auth, String name) {
        try {
            Object p = principal(auth);
            if (p == null) {
                return List.of();
            }
            Method getClaim;
            try {
                getClaim = p.getClass().getMethod("getClaim", String.class);
            } catch (NoSuchMethodException e) {
                return List.of();
            }
            Object claim = getClaim.invoke(p, name);
            if (claim == null) {
                return List.of();
            }
            if (claim instanceof Collection<?> collection) {
                List<String> result = new ArrayList<>(collection.size());
                for (Object item : collection) {
                    if (item != null) {
                        result.add(item.toString());
                    }
                }
                return result;
            }
            try {
                Method asList = claim.getClass().getMethod("asList", Class.class);
                Object value = asList.invoke(claim, String.class);
                if (value instanceof List<?> list) {
                    List<String> result = new ArrayList<>(list.size());
                    for (Object item : list) {
                        if (item != null) {
                            result.add(item.toString());
                        }
                    }
                    return result;
                }
            } catch (NoSuchMethodException ignored) {
            }
            return List.of();
        } catch (Exception e) {
            log.debug("Unable to extract array claim {} from authentication", name, e);
            return List.of();
        }
    }

    private String extractSubject(Authentication auth) {
        try {
            Object p = principal(auth);
            if (p == null) {
                return null;
            }
            if (p instanceof String s) {
                return s;
            }
            try {
                Method getSubject = p.getClass().getMethod("getSubject");
                Object value = getSubject.invoke(p);
                return value == null ? null : value.toString();
            } catch (NoSuchMethodException e) {
                return null;
            }
        } catch (Exception e) {
            log.debug("Unable to extract subject from authentication", e);
            return null;
        }
    }
}
