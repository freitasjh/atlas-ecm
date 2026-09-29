package br.com.fusionlf.ecm.bootstrap.it.organization;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import br.com.fusionlf.ecm.organization.api.exception.GroupCodeExistsException;
import br.com.fusionlf.ecm.organization.api.exception.GroupNotEmptyException;
import br.com.fusionlf.ecm.organization.api.exception.SystemGroupImmutableException;
import br.com.fusionlf.ecm.organization.api.exception.TooManyMembersException;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupSaveDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (BE-10): real context + filter chain.
 */
class GroupControllerV1IT extends AbstractIT {

    @MockitoBean
    private GroupService groupService;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private Group fakeDomain(UUID id) {
        Group group = new Group();
        group.setId(id);
        group.setCompanyId(UUID.randomUUID());
        group.setCode("FINANCEIRO");
        group.setName("Financeiro");
        group.setDescription("Grupo financeiro");
        group.setStatus(GroupStatus.ACTIVE);
        group.setType(GroupType.CUSTOM);
        group.setMemberCount(2L);
        group.setCreatedBy(UUID.randomUUID());
        group.setCreatedAt(LocalDateTime.now());
        return group;
    }

    private GroupSaveDTO validSave() {
        GroupSaveDTO dto = new GroupSaveDTO();
        dto.setName("Financeiro");
        dto.setDescription("Grupo financeiro");
        dto.setCode("financeiro");
        return dto;
    }

    @Test
    @DisplayName("POST /internal/groups valid -> 201")
    void whenCreateValid_thenReturn201() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(groupService).create(any(Group.class));

        mockMvc.perform(post("/internal/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSave())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.code").value("FINANCEIRO"));
    }

    @Test
    @DisplayName("POST /internal/groups blank name -> 400")
    void whenCreateBlankName_thenReturn400() throws Exception {
        GroupSaveDTO dto = validSave();
        dto.setName(" ");

        mockMvc.perform(post("/internal/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /internal/groups duplicate code -> 409")
    void whenCreateDuplicateCode_thenReturn409() throws Exception {
        doThrow(new GroupCodeExistsException("Group code already exists: FINANCEIRO"))
                .when(groupService).create(any(Group.class));

        mockMvc.perform(post("/internal/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSave())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("GET /internal/groups/{id} found -> 200")
    void whenFindById_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(groupService).findById(id);

        mockMvc.perform(get("/internal/groups/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    @DisplayName("GET /internal/groups/{id} cross-tenant -> 404")
    void whenFindCrossTenant_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Group not found: " + id))
                .when(groupService).findById(id);

        mockMvc.perform(get("/internal/groups/" + id))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /internal/groups/filter -> 200 paginated")
    void whenFilter_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        Page<Group> page = new PageImpl<>(List.of(fakeDomain(id)));
        doReturn(page).when(groupService).filter(any(), any(Pageable.class));

        mockMvc.perform(get("/internal/groups/filter").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()));
    }

    @Test
    @DisplayName("GET /internal/groups/filter size=500 -> clamped 100")
    void whenFilterOversize_thenClamp100() throws Exception {
        Page<Group> page = new PageImpl<>(List.of());
        doReturn(page).when(groupService).filter(any(), any(Pageable.class));

        mockMvc.perform(get("/internal/groups/filter").param("size", "500"))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        org.mockito.Mockito.verify(groupService).filter(any(), captor.capture());
        assertThat(captor.getValue().getPageSize()).isEqualTo(100);
    }

    @Test
    @DisplayName("PUT /internal/groups/{id} valid -> 200")
    void whenUpdateValid_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(groupService).update(any(UUID.class), any(Group.class));

        mockMvc.perform(put("/internal/groups/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Financeiro Novo\",\"description\":\"upd\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    @DisplayName("PUT /internal/groups/{id} with code -> 400 IMMUTABLE")
    void whenUpdateWithCode_thenReturn400() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(put("/internal/groups/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Financeiro\",\"code\":\"OUTRO\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("DELETE /internal/groups/{id} empty -> 204")
    void whenDeleteEmpty_thenReturn204() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/internal/groups/" + id))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE /internal/groups/{id} non-empty -> 409 with memberCount")
    void whenDeleteNonEmpty_thenReturn409WithCount() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new GroupNotEmptyException("Group not empty", 4L))
                .when(groupService).delete(id, false);

        mockMvc.perform(delete("/internal/groups/" + id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.memberCount").value(4));
    }

    @Test
    @DisplayName("DELETE /internal/groups/{id} SYSTEM -> 422")
    void whenDeleteSystem_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new SystemGroupImmutableException("SYSTEM group is immutable"))
                .when(groupService).delete(id, false);

        mockMvc.perform(delete("/internal/groups/" + id))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("DELETE /internal/groups/{id}?force=true over 500 -> 422")
    void whenDeleteForceOver500_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new TooManyMembersException("Too many members", 501L))
                .when(groupService).delete(id, true);

        mockMvc.perform(delete("/internal/groups/" + id).param("force", "true"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.memberCount").value(501));
    }

    @Test
    @DisplayName("PATCH /internal/groups/{id}/status BLOCKED -> 200")
    void whenPatchStatus_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        Group blocked = fakeDomain(id);
        blocked.setStatus(GroupStatus.BLOCKED);
        doReturn(blocked).when(groupService).patchStatus(id, GroupStatus.BLOCKED);

        mockMvc.perform(patch("/internal/groups/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
    }

    @Test
    @DisplayName("PATCH /internal/groups/{id}/status SYSTEM -> 422")
    void whenPatchSystem_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new SystemGroupImmutableException("SYSTEM group is immutable"))
                .when(groupService).patchStatus(id, GroupStatus.BLOCKED);

        mockMvc.perform(patch("/internal/groups/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isUnprocessableEntity());
    }
}
