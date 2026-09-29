package br.com.fusionlf.ecm.security.impl.interceptor;

import br.com.fusionlf.atlas.ecm.security.api.auth.AuthenticatedPrincipal;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MustChangePasswordInterceptorTest {

    private final MustChangePasswordInterceptor interceptor = new MustChangePasswordInterceptor();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(boolean mcp, String... roles) {
        AuthenticatedPrincipal principal = new AuthenticatedPrincipal("user-id", "company-id", "cu-id", List.of(roles), mcp);
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private MockHttpServletRequest request(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod(method);
        request.setRequestURI(uri);
        return request;
    }

    @Test
    void whenNoMcp_thenAllowAnyRoute() throws Exception {
        authenticate(false, "COMPANY_ADMIN");

        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request("GET", "/internal/company-users/filter"), response, new Object())).isTrue();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @Test
    void whenMcp_thenBlockProtectedRoute() throws Exception {
        authenticate(true, "COMPANY_MEMBER");

        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request("GET", "/internal/company-users/filter"), response, new Object())).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("PASSWORD_CHANGE_REQUIRED");
    }

    @Test
    void whenMcp_thenAllowChangePassword() throws Exception {
        authenticate(true, "COMPANY_MEMBER");

        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request("POST", "/internal/auth/change-password"), response, new Object())).isTrue();
    }

    @Test
    void whenMcp_thenAllowMe() throws Exception {
        authenticate(true, "COMPANY_MEMBER");

        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request("GET", "/internal/users/me"), response, new Object())).isTrue();
    }

    @Test
    void whenMcp_thenAllowLoginAndLogout() throws Exception {
        authenticate(true, "COMPANY_MEMBER");

        assertThat(interceptor.preHandle(request("POST", "/internal/auth/login"), new MockHttpServletResponse(), new Object())).isTrue();
        assertThat(interceptor.preHandle(request("POST", "/internal/auth/logout"), new MockHttpServletResponse(), new Object())).isTrue();
    }

    @Test
    void whenPlatformAdmin_thenExemptEvenWithMcp() throws Exception {
        authenticate(true, "PLATFORM_ADMIN");

        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request("GET", "/internal/company-users/filter"), response, new Object())).isTrue();
    }

    @Test
    void whenUnauthenticated_thenPassThrough() throws Exception {
        SecurityContextHolder.clearContext();

        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request("GET", "/internal/company-users/filter"), response, new Object())).isTrue();
    }
}
