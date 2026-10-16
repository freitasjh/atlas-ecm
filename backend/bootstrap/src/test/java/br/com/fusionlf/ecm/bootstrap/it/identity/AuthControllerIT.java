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
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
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

    /**
     * T-05 / BUG-02 (D-14): the wire body of a rejected login carries only the literal declared by
     * the exception class itself - never an internal sentence, an exception/class name or a
     * persistence detail. Asserted on the raw body.
     *
     * <p>What these tests actually pin (A-02 correction): (a) the status the exception class
     * carries, and (b) that the echoed body is the class's own declared literal. They do <b>not</b>
     * prove that the handler censors anything: {@code handleBase} returns {@code ex.getMessage()}
     * ({@code GlobalExceptionHandler.java:205}) and these mocks throw the standard-constructor
     * exceptions, whose literal <em>is</em> the asserted one - so a handler that kept echoing
     * {@code ex.getMessage()} would produce this same body and none of these tests could fail
     * because of it. That handler echo is the accepted remainder (option (b)); they would fail only
     * if the class literal or the class status changed.</p>
     *
     * <p>RK-06 limit, declared: this IT mocks {@code authService}, so it proves the handler and the
     * wire contract - not the message the service builds. That half is proven in
     * {@code AuthServiceImplTest} / {@code AuthServiceImplSecurityLogTest}; the pair is the proof.</p>
     */
    private void assertNoInternalDetail(String body) {
        assertThat(body)
                .doesNotContain("Login failed")
                .doesNotContain("Membership status")
                .doesNotContain("Exception")
                .doesNotContain("SQL")
                .doesNotContain("com.fusionlf");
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
    @DisplayName("POST /internal/auth/login wrong pwd -> 401 with the generic literal")
    void whenLoginWrongPassword_thenReturn401() throws Exception {
        doThrow(new InvalidCredentialsException())
                .when(authService).login(any(), any(), any(), any());

        String body = mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validLogin())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andReturn().getResponse().getContentAsString();

        assertNoInternalDetail(body);
    }

    @Test
    @DisplayName("POST /internal/auth/login blocked tenant -> 403 with the generic literal")
    void whenLoginTenantBlocked_thenReturn403() throws Exception {
        doThrow(new TenantBlockedException())
                .when(authService).login(any(), any(), any(), any());

        String body = mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validLogin())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("User blocked in this tenant"))
                .andReturn().getResponse().getContentAsString();

        assertNoInternalDetail(body);
    }

    @Test
    @DisplayName("POST /internal/auth/login locked -> 423")
    void whenLoginLocked_thenReturn423() throws Exception {
        doThrow(new AccountLockedException(900L))
                .when(authService).login(any(), any(), any(), any());

        String body = mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validLogin())))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.message").value("Account locked due to too many failed attempts"))
                .andReturn().getResponse().getContentAsString();

        assertNoInternalDetail(body);
    }

    @Test
    @DisplayName("POST /internal/auth/login rate limited -> 429")
    void whenLoginRateLimited_thenReturn429() throws Exception {
        doThrow(new TooManyRequestsException("Too many login attempts", 60L))
                .when(authService).login(any(), any(), any(), any());

        String body = mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validLogin())))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Too many login attempts"))
                .andReturn().getResponse().getContentAsString();

        assertNoInternalDetail(body);
    }

    /**
     * T-06 anti-oracle - <b>channel half only</b> (A-01 correction): the mock throws the same
     * exception for <em>any</em> request, so neither of the two failure branches of the service is
     * exercised here and this test cannot tell "unknown e-mail" apart from "wrong password". What
     * it proves is a real but weaker property: <b>the 401 does not reflect the request</b> - it
     * would fail if the body echoed the request payload (e.g. the e-mail). Branch convergence is
     * proven at the source, with the real service, in
     * {@code AuthServiceImplTest.whenCredentialFails_thenUnknownEmailAndWrongPasswordAreIndistinguishable}.
     *
     * <p>T-06's literal wording asked for response equality "with the real service" and allowed the
     * substitution only if the module's IT could not host it. That premise was not verified, so
     * this is a <b>declared limit, not a fulfilled requirement</b>. The fallback is registered in
     * {@code TASKS.md} §7 for the cycle's {@code VERIFY.md} (not yet written; created in B4).</p>
     */
    @Test
    @DisplayName("T-06 (channel half): the 401 does not reflect the request; branch convergence is proven in AuthServiceImplTest")
    void whenCredentialFailure_thenResponsesAreIndistinguishable() throws Exception {
        doThrow(new InvalidCredentialsException())
                .when(authService).login(any(), any(), any(), any());

        LoginDTO unknownEmail = validLogin();
        unknownEmail.setEmail("missing@example.com");

        MvcResult missingEmail = mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unknownEmail)))
                .andReturn();
        MvcResult wrongPassword = mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validLogin())))
                .andReturn();

        assertThat(missingEmail.getResponse().getStatus())
                .as("same 401 for both requests - the mock threw for any request, so this is what "
                        + "it evidences: the status does not depend on the request")
                .isEqualTo(wrongPassword.getResponse().getStatus())
                .isEqualTo(401);
        assertThat(missingEmail.getResponse().getContentAsString())
                .as("same body - the class literal, independent of the request payload")
                .isEqualTo(wrongPassword.getResponse().getContentAsString());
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
