package br.com.fusionlf.ecm.security.impl.interceptor;

import br.com.fusionlf.ecm.commons.api.tenant.TenantResolver;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantContextInterceptorTest {

    @RestController
    static class StubController {

        @GetMapping("/scoped")
        @TenantScoped
        public String scoped() {
            return "ok";
        }

        @GetMapping("/unscoped")
        public String unscoped() {
            return "ok";
        }
    }

    private static final class StubResolver implements TenantResolver {

        private UUID companyId;

        StubResolver(UUID companyId) {
            this.companyId = companyId;
        }

        @Override
        public UUID getCurrentCompanyId() {
            return companyId;
        }

        @Override
        public UUID getCurrentUserId() {
            return null;
        }

        @Override
        public UUID getCurrentCompanyUserId() {
            return null;
        }

        @Override
        public List<String> getCurrentRoles() {
            return List.of();
        }
    }

    @Test
    void whenScopedWithoutCompany_then404Uniform() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new StubController())
                .addInterceptors(new TenantContextInterceptor(new StubResolver(null)))
                .build();

        mockMvc.perform(get("/scoped"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }

    @Test
    void whenScopedWithCompany_thenPasses() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new StubController())
                .addInterceptors(new TenantContextInterceptor(new StubResolver(UUID.randomUUID())))
                .build();

        mockMvc.perform(get("/scoped")).andExpect(status().isOk());
    }

    @Test
    void whenUnscopedWithoutCompany_thenPasses() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new StubController())
                .addInterceptors(new TenantContextInterceptor(new StubResolver(null)))
                .build();

        mockMvc.perform(get("/unscoped")).andExpect(status().isOk());
    }

    @Test
    void whenHandlerIsNotHandlerMethod_thenPassThrough() throws Exception {
        TenantContextInterceptor interceptor = new TenantContextInterceptor(new StubResolver(null));

        boolean result = interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), "raw");

        assertThat(result).isTrue();
    }
}
