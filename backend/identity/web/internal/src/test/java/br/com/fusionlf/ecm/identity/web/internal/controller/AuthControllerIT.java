package br.com.fusionlf.ecm.identity.web.internal.controller;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.exception.AccountLockedException;
import br.com.fusionlf.ecm.identity.api.exception.InvalidCredentialsException;
import br.com.fusionlf.ecm.identity.api.exception.TenantBlockedException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import br.com.fusionlf.ecm.identity.web.internal.dto.LoginDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AuthControllerIT {

    @Mock
    private AuthService authService;

    private MockMvc mockMvc;

    private ObjectMapper objectMapper;

    @RestControllerAdvice
    static class GlobalExceptionHandler {

        @ExceptionHandler(BaseException.class)
        public ResponseEntity<?> handleBase(BaseException ex) {
            HttpStatus status = ex.getHttpStatus() != null ? ex.getHttpStatus() : HttpStatus.INTERNAL_SERVER_ERROR;
            return ResponseEntity.status(status).body(java.util.Map.of("message", ex.getMessage(), "status", status.value()));
        }

        @ExceptionHandler(MethodArgumentNotValidException.class)
        public ResponseEntity<?> handleValidation(MethodArgumentNotValidException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(java.util.Map.of("message", "validation error"));
        }

        @ExceptionHandler(ConstraintViolationException.class)
        public ResponseEntity<?> handleConstraint(ConstraintViolationException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(java.util.Map.of("message", ex.getMessage()));
        }
    }

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        AuthController controller = new AuthController(authService);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(converter)
                .build();

        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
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
    @DisplayName("POST /internal/auth/logout -> 204")
    void whenLogout_thenReturn204() throws Exception {
        mockMvc.perform(post("/internal/auth/logout"))
                .andExpect(status().isNoContent());
    }
}
