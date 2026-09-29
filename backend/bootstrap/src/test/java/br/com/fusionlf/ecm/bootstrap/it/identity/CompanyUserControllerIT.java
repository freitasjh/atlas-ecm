package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.exception.InviteExpiredException;
import br.com.fusionlf.ecm.identity.api.exception.InviteNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.TenantAccessDeniedException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.identity.web.internal.controller.CompanyUserController;
import br.com.fusionlf.ecm.identity.web.internal.dto.InviteAcceptDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.InviteDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (BE-11b): real context + filter chain.
 * {@code CompanyContext} is populated by {@code CompanyContextFilter} from the
 * IT's default JWT, so the manual ThreadLocal setup is no longer needed.
 */
class CompanyUserControllerIT extends AbstractIT {

    @MockitoBean
    private CompanyUserService companyUserService;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .disable(com.fasterxml.jackson.databind.SerializationFeature.FAIL_ON_EMPTY_BEANS);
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

    private br.com.fusionlf.ecm.identity.api.domain.User fakeUser(UUID id, String email, String name) {
        br.com.fusionlf.ecm.identity.api.domain.User user = new br.com.fusionlf.ecm.identity.api.domain.User();
        user.setId(id);
        user.setEmail(br.com.fusionlf.ecm.commons.api.vo.Email.of(email));
        user.setName(name);
        return user;
    }

    @Test
    @DisplayName("GET /internal/company-users/{id} without company context -> 404 uniform")
    void whenNoCompanyContext_then404() throws Exception {
        mockMvc.perform(get("/internal/company-users/" + UUID.randomUUID())
                        .header("Authorization", bearerWithoutCompany("PLATFORM_ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("POST /internal/company-users must not use @Validated+JsonNode (500 regression D2)")
    void whenControllerSignature_thenNoValidatedNorJsonNode() throws Exception {
        org.junit.jupiter.api.Assertions.assertNull(
                CompanyUserController.class.getAnnotation(org.springframework.validation.annotation.Validated.class),
                "CompanyUserController must not carry @Validated: it breaks JsonNode/Map body conversion with 500");
        java.lang.reflect.Method create = CompanyUserController.class.getMethod("create", java.util.Map.class);
        org.junit.jupiter.api.Assertions.assertNotNull(create);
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

    @Test
    @DisplayName("POST /internal/company-users -> 201 direct member")
    void whenCreateDirect_thenReturn201() throws Exception {
        UUID id = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyUser created = fakeDomain(id, companyId);
        created.setStatus(CompanyUserStatus.ACTIVE);
        created.setMustChangePassword(true);
        created.setUserId(userId);
        created.setInviteExpiresAt(null);
        doReturn(created).when(companyUserService)
                .createDirectMember(any(), any(), any(), any(), any());
        doReturn(fakeUser(userId, "ana@example.com", "Ana"))
                .when(companyUserService).resolveUser(userId);

        mockMvc.perform(post("/internal/company-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ana\",\"email\":\"ana@example.com\",\"roleIds\":[\"COMPANY_MEMBER\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.name").value("Ana"))
                .andExpect(jsonPath("$.email").value("ana@example.com"));
    }

    @Test
    @DisplayName("POST /internal/company-users with companyId -> 400")
    void whenCreateDirectWithCompanyId_thenReturn400() throws Exception {
        mockMvc.perform(post("/internal/company-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyId\":\"" + UUID.randomUUID() + "\",\"name\":\"Ana\",\"email\":\"ana@example.com\",\"roleIds\":[\"COMPANY_MEMBER\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /internal/company-users duplicate -> 409")
    void whenCreateDirectDuplicate_thenReturn409() throws Exception {
        doThrow(new UserAlreadyExistsException("ana@example.com", "c1"))
                .when(companyUserService).createDirectMember(any(), any(), any(), any(), any());

        mockMvc.perform(post("/internal/company-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ana\",\"email\":\"ana@example.com\",\"roleIds\":[\"COMPANY_MEMBER\"]}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("POST /internal/company-users invalid email -> 400")
    void whenCreateDirectInvalidEmail_thenReturn400() throws Exception {
        mockMvc.perform(post("/internal/company-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ana\",\"email\":\"not-an-email\",\"roleIds\":[\"COMPANY_MEMBER\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PUT /internal/company-users/{id} -> 200 without password change")
    void whenUpdate_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        CompanyUser updated = fakeDomain(id, UUID.randomUUID());
        updated.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(updated).when(companyUserService).update(any(), any(), any());

        mockMvc.perform(put("/internal/company-users/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New Name\",\"roleIds\":[\"COMPANY_ADMIN\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    @DisplayName("PUT /internal/company-users/{id} removing last admin -> 409 LAST_COMPANY_ADMIN_REQUIRED")
    void whenRemovingLastActiveAdmin_thenReturn409() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new br.com.fusionlf.ecm.identity.api.exception.LastCompanyAdminRequiredException())
                .when(companyUserService).update(any(), any(), any());

        mockMvc.perform(put("/internal/company-users/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleIds\":[\"COMPANY_MEMBER\"]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("PUT /internal/company-users/{id} assigning PLATFORM role -> 400")
    void whenAssigningPlatformRole_thenReturn400() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new br.com.fusionlf.ecm.commons.api.exceptions.DomainException(
                        "PLATFORM roles cannot be granted via direct membership: PLATFORM_ADMIN"))
                .when(companyUserService).update(any(), any(), any());

        mockMvc.perform(put("/internal/company-users/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleIds\":[\"PLATFORM_ADMIN\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("PUT /internal/company-users/{id} cross-tenant -> 403")
    void whenUpdateCrossTenant_thenReturn403() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new TenantAccessDeniedException())
                .when(companyUserService).update(any(), any(), any());

        mockMvc.perform(put("/internal/company-users/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New Name\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /internal/company-users/{id} -> 200 with member data")
    void whenFindById_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CompanyUser domain = fakeDomain(id, UUID.randomUUID());
        domain.setStatus(CompanyUserStatus.ACTIVE);
        domain.setUserId(userId);
        doReturn(domain).when(companyUserService).findById(id);
        doReturn(fakeUser(userId, "ana@example.com", "Ana"))
                .when(companyUserService).resolveUser(userId);

        mockMvc.perform(get("/internal/company-users/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.name").value("Ana"));
    }

    @Test
    @DisplayName("GET /internal/company-users/filter -> 200 without inviteExpiresAt")
    void whenFilter_thenHideInviteExpiry() throws Exception {
        UUID userId = UUID.randomUUID();
        CompanyUser domain = fakeDomain(UUID.randomUUID(), UUID.randomUUID());
        domain.setStatus(CompanyUserStatus.ACTIVE);
        domain.setUserId(userId);
        Page<CompanyUser> page = new PageImpl<>(List.of(domain));
        doReturn(page).when(companyUserService).findByCompanyId(any(), any(), any(), any());
        doReturn(java.util.Map.of(userId, fakeUser(userId, "ana@example.com", "Ana")))
                .when(companyUserService).resolveUsersByIds(any());

        mockMvc.perform(get("/internal/company-users/filter").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Ana"))
                .andExpect(jsonPath("$.content[0].inviteExpiresAt").doesNotExist());
    }

    @Test
    @DisplayName("GET /internal/company-users/filter size>100 -> 200 capped at 100")
    void whenFilterOversized_thenReturn200Capped() throws Exception {
        UUID userId = UUID.randomUUID();
        CompanyUser domain = fakeDomain(UUID.randomUUID(), UUID.randomUUID());
        domain.setStatus(CompanyUserStatus.ACTIVE);
        domain.setUserId(userId);
        Page<CompanyUser> page = new PageImpl<>(List.of(domain));
        doReturn(page).when(companyUserService).findByCompanyId(any(), any(), any(), any());
        doReturn(java.util.Map.of(userId, fakeUser(userId, "ana@example.com", "Ana")))
                .when(companyUserService).resolveUsersByIds(any());

        mockMvc.perform(get("/internal/company-users/filter").param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Ana"));

        org.mockito.ArgumentCaptor<org.springframework.data.domain.Pageable> captor =
                org.mockito.ArgumentCaptor.forClass(org.springframework.data.domain.Pageable.class);
        org.mockito.Mockito.verify(companyUserService)
                .findByCompanyId(any(), any(), any(), captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(100, captor.getValue().getPageSize());
    }

    @Test
    @DisplayName("CompanyUserResponseDTO with null dates serializes without nulls")
    void whenResponseDtoHasNulls_thenSerializesWithoutNulls() throws Exception {
        br.com.fusionlf.ecm.identity.web.internal.dto.CompanyUserResponseDTO dto =
                new br.com.fusionlf.ecm.identity.web.internal.dto.CompanyUserResponseDTO();
        dto.setId(UUID.randomUUID());
        dto.setStatus(CompanyUserStatus.ACTIVE);
        String json = objectMapper.writeValueAsString(dto);
        org.junit.jupiter.api.Assertions.assertFalse(json.contains("inviteExpiresAt"));
        org.junit.jupiter.api.Assertions.assertFalse(json.contains("createdAt"));
        org.junit.jupiter.api.Assertions.assertTrue(json.contains("ACTIVE"));
    }

    @Test
    @DisplayName("POST /internal/company-users/{id}/unblock -> 200")
    void whenUnblock_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        CompanyUser active = fakeDomain(id, UUID.randomUUID());
        active.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(active).when(companyUserService).unblock(any());

        mockMvc.perform(post("/internal/company-users/" + id + "/unblock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("GET /internal/company-users/filter size=0 -> 400")
    void whenFilter_SizeZero_thenReturn400() throws Exception {
        mockMvc.perform(get("/internal/company-users/filter").param("size", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /internal/company-users/filter size=-1 -> 400")
    void whenFilter_SizeNegative_thenReturn400() throws Exception {
        mockMvc.perform(get("/internal/company-users/filter").param("size", "-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /internal/company-users/filter page=-1 -> 400")
    void whenFilter_PageNegative_thenReturn400() throws Exception {
        mockMvc.perform(get("/internal/company-users/filter").param("page", "-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /internal/company-users/filter search>255 -> 400")
    void whenFilter_SearchTooLong_thenReturn400() throws Exception {
        mockMvc.perform(get("/internal/company-users/filter").param("search", "a".repeat(256)))
                .andExpect(status().isBadRequest());
    }
}
