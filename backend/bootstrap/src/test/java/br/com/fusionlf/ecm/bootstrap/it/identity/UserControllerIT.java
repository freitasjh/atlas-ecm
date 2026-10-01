package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.UserService;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserSaveDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserUpdateDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (BE-11b). The previous ad-hoc
 * anonymous {@code UserService} controllers are replaced by configuring the
 * mocked service to throw - same scenarios, real filter chain.
 */
class UserControllerIT extends AbstractIT {

    @MockitoBean
    private UserService userService;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private UserSaveDTO validSaveDTO() {
        UserSaveDTO dto = new UserSaveDTO();
        dto.setName("Foo Bar");
        dto.setEmail("foo@example.com");
        dto.setUsername("foobar");
        dto.setPassword("Secret123");
        return dto;
    }

    private UserUpdateDTO validUpdateDTO() {
        UserUpdateDTO dto = new UserUpdateDTO();
        dto.setName("Foo Bar");
        dto.setUsername("foobar");
        return dto;
    }

    private User fakeDomain(UUID id) {
        User user = new User();
        user.setId(id);
        user.setEmail(Email.of("foo@example.com"));
        user.setName("Foo Bar");
        user.setUsername("foobar");
        user.setGlobalStatus(UserStatus.ACTIVE);
        return user;
    }

    /**
     * acl-global-row-scope (A-3): {@code POST /internal/users} carries {@code USER_CREATE_GLOBAL},
     * a platform-only code, so these rows must authenticate as the platform. The default header of
     * this class is a {@code COMPANY_ADMIN}, which is exactly the role the change refuses — and
     * that refusal is asserted in {@code GlobalRowScopeIT}, not here, where the service is mocked.
     */
    private String platformAdminToken() {
        return bearerForCompany(UUID.randomUUID(), "PLATFORM_ADMIN");
    }

    @Test
    @DisplayName("POST /internal/users -> 201 created")
    void whenCreate_thenReturn201() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(userService).create(any(User.class), any(String.class));

        mockMvc.perform(post("/internal/users")
                        .header("Authorization", platformAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSaveDTO())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.email").value("foo@example.com"));
    }

    @Test
    @DisplayName("POST /internal/users duplicate -> 409")
    void whenCreateDuplicate_thenReturn409() throws Exception {
        doThrow(new UserAlreadyExistsException("foo@example.com", null))
                .when(userService).create(any(User.class), any(String.class));

        mockMvc.perform(post("/internal/users")
                        .header("Authorization", platformAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSaveDTO())))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("POST /internal/users invalid email -> 400")
    void whenCreateInvalid_thenReturn400() throws Exception {
        UserSaveDTO dto = validSaveDTO();
        dto.setEmail("not-an-email");

        mockMvc.perform(post("/internal/users")
                        .header("Authorization", platformAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /internal/users/{id} -> 200")
    void whenFindById_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(userService).findById(id);

        mockMvc.perform(get("/internal/users/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    @DisplayName("GET /internal/users/{id} missing -> 404")
    void whenFindByIdMissing_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new UserNotFoundException()).when(userService).findById(id);

        mockMvc.perform(get("/internal/users/" + id))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /internal/users/filter -> 200 paginated")
    void whenFilter_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        Page<User> page = new PageImpl<>(List.of(fakeDomain(id)));
        doReturn(page).when(userService).findAll(any(), any(), any());

        mockMvc.perform(get("/internal/users/filter").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()));
    }

    @Test
    @DisplayName("GET /internal/users/filter size>100 -> 200 clamped to 100 keeping sort")
    void whenFilterWithSizeAboveCap_thenClampTo100() throws Exception {
        UUID id = UUID.randomUUID();
        Page<User> page = new PageImpl<>(List.of(fakeDomain(id)));
        doReturn(page).when(userService).findAll(any(), any(), any());

        mockMvc.perform(get("/internal/users/filter")
                        .param("size", "999999")
                        .param("sort", "name,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(userService).findAll(any(), any(), captor.capture());
        assertEquals(100, captor.getValue().getPageSize());
        Sort.Order order = captor.getValue().getSort().getOrderFor("name");
        assertNotNull(order, "sort must be preserved after clamping");
        assertEquals(Sort.Direction.DESC, order.getDirection());
    }

    @Test
    @DisplayName("GET /internal/users/filter size=0 -> 400")
    void whenFilterWithSizeZero_thenReturn400() throws Exception {
        mockMvc.perform(get("/internal/users/filter").param("size", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /internal/users/filter size=-1 -> 400")
    void whenFilterWithNegativeSize_thenReturn400() throws Exception {
        mockMvc.perform(get("/internal/users/filter").param("size", "-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PUT /internal/users/{id} -> 200")
    void whenUpdate_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(userService).update(any(), any(), any());

        mockMvc.perform(put("/internal/users/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validUpdateDTO())))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /internal/users/{id}/block-global -> 204 (PLATFORM_ADMIN holds USER_BLOCK_GLOBAL)")
    void whenBlockGlobal_thenReturn204() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(post("/internal/users/" + id + "/block-global")
                        .header("Authorization", bearer("PLATFORM_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("POST /internal/users/{id}/block-global -> 403 for COMPANY_ADMIN (platform-only code)")
    void whenBlockGlobalAsCompanyAdmin_thenForbidden() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(post("/internal/users/" + id + "/block-global")
                        .header("Authorization", bearer("COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /internal/users/{id}/unblock-global -> 403 for COMPANY_ADMIN (platform-only code)")
    void whenUnblockGlobalAsCompanyAdmin_thenForbidden() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(post("/internal/users/" + id + "/unblock-global")
                        .header("Authorization", bearer("COMPANY_ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /internal/users/{id}/unblock-global -> 204 (PLATFORM_ADMIN holds USER_BLOCK_GLOBAL)")
    void whenUnblockGlobal_thenReturn204() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(post("/internal/users/" + id + "/unblock-global")
                        .header("Authorization", bearer("PLATFORM_ADMIN")))
                .andExpect(status().isNoContent());
    }
}
