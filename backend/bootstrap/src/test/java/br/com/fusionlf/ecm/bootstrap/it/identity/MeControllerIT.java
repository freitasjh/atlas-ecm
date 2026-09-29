package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.api.domain.CurrentUser;
import br.com.fusionlf.ecm.identity.api.exception.TenantAccessDeniedException;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (C12/BE-11b): real Spring context,
 * filter chain and MockMvc, with the service collaborator mocked.
 */
class MeControllerIT extends AbstractIT {

    @MockitoBean
    private AuthService authService;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUpMapper() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
    }

    @Test
    @DisplayName("GET /internal/users/me -> 200 projection without hash")
    void whenMe_thenReturn200() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(new CurrentUser(userId, "u@example.com", "User", companyId, true, List.of("COMPANY_ADMIN")))
                .when(authService).me(any(), any());

        mockMvc.perform(get("/internal/users/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId.toString()))
                .andExpect(jsonPath("$.email").value("u@example.com"))
                .andExpect(jsonPath("$.companyId").value(companyId.toString()))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.roles[0]").value("COMPANY_ADMIN"));
    }

    @Test
    @DisplayName("GET /internal/users/me cross-tenant -> 403")
    void whenMeDenied_thenReturn403() throws Exception {
        doThrow(new TenantAccessDeniedException("No membership"))
                .when(authService).me(any(), any());

        mockMvc.perform(get("/internal/users/me"))
                .andExpect(status().isForbidden());
    }
}
