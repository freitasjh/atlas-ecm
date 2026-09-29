package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.exception.InvalidCredentialsException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import br.com.fusionlf.ecm.identity.web.internal.dto.ChangePasswordDTO;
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
 * Migrated from per-controller mock setup (BE-11b). Auth is provided by the IT's
 * default real JWT; the service collaborator is mocked.
 */
class ChangePasswordControllerIT extends AbstractIT {

    @MockitoBean
    private AuthService authService;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
    }

    private ChangePasswordDTO validDto() {
        ChangePasswordDTO dto = new ChangePasswordDTO();
        dto.setOldPassword("Atlas@123");
        dto.setNewPassword("N3w@Pass9");
        dto.setConfirmPassword("N3w@Pass9");
        return dto;
    }

    @Test
    @DisplayName("POST /internal/auth/change-password -> 200 new JWT")
    void whenChangePassword_thenReturn200() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(new LoginToken("new-jwt", "Bearer", 900L, userId, companyId, List.of("COMPANY_MEMBER")))
                .when(authService).changePassword(any(), any(), any(), any(), any(), any(), any());

        mockMvc.perform(post("/internal/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validDto())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new-jwt"));
    }

    @Test
    @DisplayName("POST /internal/auth/change-password wrong old -> 401")
    void whenChangePasswordWrongOld_thenReturn401() throws Exception {
        doThrow(new InvalidCredentialsException("Current password is incorrect"))
                .when(authService).changePassword(any(), any(), any(), any(), any(), any(), any());

        mockMvc.perform(post("/internal/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validDto())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /internal/auth/change-password inactive -> 403")
    void whenChangePasswordInactive_thenReturn403() throws Exception {
        doThrow(new UserInactiveException())
                .when(authService).changePassword(any(), any(), any(), any(), any(), any(), any());

        mockMvc.perform(post("/internal/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validDto())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /internal/auth/change-password blank -> 400")
    void whenChangePasswordBlank_thenReturn400() throws Exception {
        ChangePasswordDTO dto = new ChangePasswordDTO();

        mockMvc.perform(post("/internal/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }
}
