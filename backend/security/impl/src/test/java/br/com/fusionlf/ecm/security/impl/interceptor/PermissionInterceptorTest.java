package br.com.fusionlf.ecm.security.impl.interceptor;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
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

        @GetMapping("/open-resource")
        public String openResource() {
            return "ok";
        }
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new StubController())
                .addInterceptors(new PermissionInterceptor())
                .build();
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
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
}
