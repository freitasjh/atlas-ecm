package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.api.domain.CompanyOption;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.exception.AccountLockedException;
import br.com.fusionlf.ecm.identity.api.exception.InvalidCredentialsException;
import br.com.fusionlf.ecm.identity.api.exception.TenantAccessDeniedException;
import br.com.fusionlf.ecm.identity.api.exception.TenantBlockedException;
import br.com.fusionlf.ecm.identity.api.exception.TenantRequiredException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import br.com.fusionlf.ecm.identity.web.internal.dto.LoginDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-11a login pilot: real context + real filter chain; the public login
 * endpoint needs no token and the service collaborator is mocked.
 */
class AuthControllerIT extends AbstractIT {

    @MockitoBean
    private AuthService authService;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
    }

    private LoginDTO validLogin() {
        LoginDTO dto = new LoginDTO();
        dto.setEmail("u@example.com");
        dto.setPassword("Secret123");
        dto.setCompanyId(UUID.randomUUID());
        return dto;
    }

    @Test
    @DisplayName("POST /internal/auth/login -> 200 JWT")
    void whenLogin_thenReturn200() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(new LoginToken("jwt-token", "Bearer", 900L, userId, companyId, List.of("COMPANY_ADMIN")))
                .when(authService).login(any(), any(), any(), any());

        LoginDTO dto = validLogin();
        dto.setCompanyId(companyId);

        mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("jwt-token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.companyId").value(companyId.toString()));
    }

    @Test
    @DisplayName("POST /internal/auth/login wrong pwd -> 401")
    void whenLoginWrongPassword_thenReturn401() throws Exception {
        doThrow(new InvalidCredentialsException())
                .when(authService).login(any(), any(), any(), any());

        mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validLogin())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /internal/auth/login blocked tenant -> 403")
    void whenLoginTenantBlocked_thenReturn403() throws Exception {
        doThrow(new TenantBlockedException())
                .when(authService).login(any(), any(), any(), any());

        mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validLogin())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /internal/auth/login locked -> 423")
    void whenLoginLocked_thenReturn423() throws Exception {
        doThrow(new AccountLockedException(900L))
                .when(authService).login(any(), any(), any(), any());

        mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validLogin())))
                .andExpect(status().isLocked());
    }

    @Test
    @DisplayName("POST /internal/auth/login rate limited -> 429")
    void whenLoginRateLimited_thenReturn429() throws Exception {
        doThrow(new TooManyRequestsException(60L))
                .when(authService).login(any(), any(), any(), any());

        mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validLogin())))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("POST /internal/auth/login invalid email -> 400")
    void whenLoginInvalidEmail_thenReturn400() throws Exception {
        LoginDTO dto = validLogin();
        dto.setEmail("bad");

        mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /internal/auth/login multi-tenant -> 300 with companies[]")
    void whenLoginMultiTenant_thenReturn300WithCompanies() throws Exception {
        UUID companyA = UUID.randomUUID();
        UUID companyB = UUID.randomUUID();
        doThrow(new TenantRequiredException(List.of(
                        CompanyOption.of(companyA, CompanyUserStatus.ACTIVE),
                        CompanyOption.of(companyB, CompanyUserStatus.ACTIVE))))
                .when(authService).login(any(), any(), any(), any());

        LoginDTO dto = validLogin();
        dto.setCompanyId(null);

        mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isMultipleChoices())
                .andExpect(jsonPath("$.companies").isArray())
                .andExpect(jsonPath("$.companies.length()").value(2))
                .andExpect(jsonPath("$.companies[0].id").isNotEmpty())
                .andExpect(jsonPath("$.companies[0].status").value("ACTIVE"));
    }

    @Test
    @DisplayName("POST /internal/auth/login no membership -> 403 generic")
    void whenLoginWithoutMembership_thenReturn403() throws Exception {
        doThrow(new TenantAccessDeniedException("No active membership for user"))
                .when(authService).login(any(), any(), any(), any());

        LoginDTO dto = validLogin();
        dto.setCompanyId(null);

        mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /internal/auth/logout -> 204")
    void whenLogout_thenReturn204() throws Exception {
        mockMvc.perform(post("/internal/auth/logout"))
                .andExpect(status().isNoContent());
    }
}
