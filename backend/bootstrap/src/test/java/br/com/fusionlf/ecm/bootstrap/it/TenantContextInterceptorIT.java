package br.com.fusionlf.ecm.bootstrap.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-45 — {@code TenantContextInterceptor} fail-closed behavior: a route marked
 * {@code @TenantScoped} reached without a company context answers a uniform 404
 * for every role, including {@code PLATFORM_ADMIN}.
 */
class TenantContextInterceptorIT extends AbstractIT {

    @Test
    @DisplayName("tenant-scoped route without company context -> uniform 404")
    void whenNoCompanyContext_then404() throws Exception {
        mockMvc.perform(get("/internal/types/filter")
                        .header("Authorization", bearerWithoutCompany("PLATFORM_ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }

    @Test
    @DisplayName("tenant-scoped route with company context passes the guard")
    void whenCompanyContext_thenGuardPasses() throws Exception {
        mockMvc.perform(get("/internal/types/filter")
                        .header("Authorization", bearerForCompany(UUID.randomUUID(), "COMPANY_ADMIN")))
                .andExpect(status().isOk());
    }
}
