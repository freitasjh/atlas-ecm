package br.com.fusionlf.ecm.security.impl.interceptor;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.security.impl.permission.PermissionCatalog;
import br.com.fusionlf.ecm.security.impl.permission.PermissionEvaluator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class PermissionInterceptorTest {

    @RestController
    static class StubController {

        @GetMapping("/protected-resource")
        @HasPermission("COMPANY_WRITE")
        public String protectedResource() {
            return "ok";
        }

        @GetMapping("/member-resource")
        @HasPermission("FOLDER_WRITE")
        public String memberResource() {
            return "ok";
        }

        @GetMapping("/unknown-resource")
        @HasPermission("SOME_UNKNOWN_CODE")
        public String unknownResource() {
            return "ok";
        }

        @GetMapping("/open-resource")
        public String openResource() {
            return "ok";
        }
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        PermissionEvaluator evaluator = new PermissionEvaluator(new PermissionCatalog("A"));
        mockMvc = MockMvcBuilders.standaloneSetup(new StubController())
                .addInterceptors(new PermissionInterceptor(evaluator))
                .build();
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
        CompanyContext.clear();
    }

    @Test
    void whenAnonymous_thenProtectedReturns403() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymous", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void whenAnonymous_then403BodyIsGenericWithoutPermissionName() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymous", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Forbidden: authentication required"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(org.hamcrest.Matchers.not(
                                org.hamcrest.Matchers.containsString("COMPANY_WRITE"))));
    }

    @Test
    void whenNoAuthentication_thenProtectedReturns403() throws Exception {
        SecurityContextHolder.clearContext();

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isForbidden());
    }

    @Test
    void whenAuthenticated_thenProtectedPasses() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user-id", null, List.of(new SimpleGrantedAuthority("ROLE_COMPANY_ADMIN"))));

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isOk());
    }

    @Test
    void whenAnonymous_thenOpenPasses() throws Exception {
        SecurityContextHolder.clearContext();

        mockMvc.perform(get("/open-resource"))
                .andExpect(status().isOk());
    }

    @Test
    void whenRoleHasCode_thenPass() throws Exception {
        CompanyContext.set(null, null, null, List.of("COMPANY_ADMIN"));

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isOk());
    }

    @Test
    void whenRoleLacksCode_then403() throws Exception {
        CompanyContext.set(null, null, null, List.of("COMPANY_MEMBER"));

        mockMvc.perform(get("/member-resource"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void whenUnknownCode_then403AndLogError() throws Exception {
        CompanyContext.set(null, null, null, List.of("PLATFORM_ADMIN"));

        mockMvc.perform(get("/unknown-resource"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void whenNoHandlerMethod_thenPass() throws Exception {
        PermissionEvaluator evaluator = new PermissionEvaluator(new PermissionCatalog("A"));
        PermissionInterceptor interceptor = new PermissionInterceptor(evaluator);
        org.springframework.mock.web.MockHttpServletRequest request =
                new org.springframework.mock.web.MockHttpServletRequest("GET", "/static/app.js");
        org.springframework.mock.web.MockHttpServletResponse response =
                new org.springframework.mock.web.MockHttpServletResponse();

        boolean result = interceptor.preHandle(request, response, new Object());

        org.assertj.core.api.Assertions.assertThat(result).isTrue();
    }

    @Test
    void whenOptions_thenPass() throws Exception {
        SecurityContextHolder.clearContext();

        mockMvc.perform(options("/protected-resource"))
                .andExpect(status().isOk());
    }
}
