package br.com.fusionlf.ecm.identity.web.internal.controller;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.exception.InviteExpiredException;
import br.com.fusionlf.ecm.identity.api.exception.InviteNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.TenantAccessDeniedException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.identity.web.internal.dto.InviteAcceptDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.InviteDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class CompanyUserControllerIT {

    @Mock
    private CompanyUserService companyUserService;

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
        objectMapper.disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        objectMapper.disable(com.fasterxml.jackson.databind.SerializationFeature.FAIL_ON_EMPTY_BEANS);
        com.fasterxml.jackson.databind.module.SimpleModule pageModule = new com.fasterxml.jackson.databind.module.SimpleModule();
        pageModule.addSerializer(Page.class, new com.fasterxml.jackson.databind.JsonSerializer<Page>() {
            @Override
            public void serialize(Page value, com.fasterxml.jackson.core.JsonGenerator gen,
                                  com.fasterxml.jackson.databind.SerializerProvider serializers) throws java.io.IOException {
                gen.writeStartObject();
                gen.writeObjectField("content", value.getContent());
                gen.writeNumberField("totalElements", value.getTotalElements());
                gen.writeEndObject();
            }
        });
        objectMapper.registerModule(pageModule);

        CompanyUserController controller = new CompanyUserController(companyUserService);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(converter)
                .setCustomArgumentResolvers(new org.springframework.data.web.PageableHandlerMethodArgumentResolver())
                .build();
    }

    private CompanyUser fakeDomain(UUID id, UUID companyId) {
        CompanyUser cu = new CompanyUser();
        cu.setId(id);
        cu.setCompanyId(companyId);
        cu.setUserId(UUID.randomUUID());
        cu.setStatus(CompanyUserStatus.PENDING_INVITE);
        cu.setInviteExpiresAt(LocalDateTime.now().plusHours(72));
        return cu;
    }

    private InviteDTO validInvite() {
        InviteDTO dto = new InviteDTO();
        dto.setCompanyId(UUID.randomUUID());
        dto.setEmail("guest@example.com");
        dto.setName("Guest");
        dto.setRoleIds(List.of("COMPANY_MEMBER"));
        return dto;
    }

    @Test
    @DisplayName("POST /internal/company-users/invite -> 201")
    void whenInvite_thenReturn201() throws Exception {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        doReturn(new CompanyUserService.InviteResult(fakeDomain(id, companyId), "a".repeat(64)))
                .when(companyUserService).invite(any(), any(), any(), any(), any());

        InviteDTO dto = validInvite();
        dto.setCompanyId(companyId);

        mockMvc.perform(post("/internal/company-users/invite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    @DisplayName("POST /internal/company-users/invite duplicate -> 409")
    void whenInviteDuplicate_thenReturn409() throws Exception {
        doThrow(new UserAlreadyExistsException("guest@example.com", "c1"))
                .when(companyUserService).invite(any(), any(), any(), any(), any());

        mockMvc.perform(post("/internal/company-users/invite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validInvite())))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("POST /internal/company-users/accept -> 200")
    void whenAccept_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        CompanyUser active = fakeDomain(id, UUID.randomUUID());
        active.setStatus(CompanyUserStatus.ACTIVE);
        active.setInviteTokenHash(null);
        doReturn(active).when(companyUserService).accept(any(), any());

        InviteAcceptDTO dto = new InviteAcceptDTO();
        dto.setToken("a".repeat(64));
        dto.setPassword("Secret123");

        mockMvc.perform(post("/internal/company-users/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("POST /internal/company-users/accept expired -> 410")
    void whenAcceptExpired_thenReturn410() throws Exception {
        doThrow(new InviteExpiredException())
                .when(companyUserService).accept(any(), any());

        InviteAcceptDTO dto = new InviteAcceptDTO();
        dto.setToken("a".repeat(64));
        dto.setPassword("Secret123");

        mockMvc.perform(post("/internal/company-users/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isGone());
    }

    @Test
    @DisplayName("POST /internal/company-users/accept invalid -> 404")
    void whenAcceptInvalid_thenReturn404() throws Exception {
        doThrow(new InviteNotFoundException())
                .when(companyUserService).accept(any(), any());

        InviteAcceptDTO dto = new InviteAcceptDTO();
        dto.setToken("a".repeat(64));
        dto.setPassword("Secret123");

        mockMvc.perform(post("/internal/company-users/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST /internal/company-users/accept bad token -> 400")
    void whenAcceptBadToken_thenReturn400() throws Exception {
        InviteAcceptDTO dto = new InviteAcceptDTO();
        dto.setToken("not-hex");
        dto.setPassword("Secret123");

        mockMvc.perform(post("/internal/company-users/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /internal/company-users/{id} cross-tenant -> 403 IDOR")
    void whenFindByIdCrossTenant_thenReturn403() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new TenantAccessDeniedException())
                .when(companyUserService).findById(id);

        mockMvc.perform(get("/internal/company-users/" + id))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /internal/company-users/filter -> 200 isolation")
    void whenFilter_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        Page<CompanyUser> page = new PageImpl<>(List.of(fakeDomain(id, UUID.randomUUID())));
        doReturn(page).when(companyUserService).findByCompanyId(any(), any(), any(), any());

        mockMvc.perform(get("/internal/company-users/filter").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()));
    }

    @Test
    @DisplayName("POST /internal/company-users/{id}/block -> 200")
    void whenBlock_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        CompanyUser blocked = fakeDomain(id, UUID.randomUUID());
        blocked.setStatus(CompanyUserStatus.BLOCKED);
        doReturn(blocked).when(companyUserService).block(any(), any());

        mockMvc.perform(post("/internal/company-users/" + id + "/block")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"violation\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
    }

    @Test
    @DisplayName("DELETE /internal/company-users/{id} -> 204")
    void whenRemove_thenReturn204() throws Exception {
        mockMvc.perform(delete("/internal/company-users/" + UUID.randomUUID()))
                .andExpect(status().isNoContent());
    }
}
