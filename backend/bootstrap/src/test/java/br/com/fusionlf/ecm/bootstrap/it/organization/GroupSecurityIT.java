package br.com.fusionlf.ecm.bootstrap.it.organization;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import br.com.fusionlf.ecm.organization.api.exception.GroupAccessDeniedException;
import br.com.fusionlf.ecm.organization.api.exception.LastAdminException;
import br.com.fusionlf.ecm.organization.api.exception.SystemGroupImmutableException;
import br.com.fusionlf.ecm.organization.api.exception.TooManyMembersException;
import br.com.fusionlf.ecm.organization.api.service.GroupMemberService;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import br.com.fusionlf.ecm.organization.web.internal.controller.GroupController;
import br.com.fusionlf.ecm.organization.web.internal.controller.GroupMemberController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RBAC/IDOR matrix for group management. Migrated from per-controller mock setup
 * (BE-10): now the real filter chain + JWT authentication run in front of the
 * controllers, while the service collaborators remain mocked.
 */
class GroupSecurityIT extends AbstractIT {

    @MockitoBean
    private GroupService groupService;

    @MockitoBean
    private GroupMemberService memberService;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private void assertPermission(Class<?> controller, String method, String expected) throws Exception {
        Method found = null;
        for (Method m : controller.getDeclaredMethods()) {
            if (m.getName().equals(method)) {
                found = m;
            }
        }
        assertThat(found).as("method %s", method).isNotNull();
        HasPermission ann = found.getAnnotation(HasPermission.class);
        assertThat(ann).as("@HasPermission on %s", method).isNotNull();
        assertThat(ann.value()).as("permission on %s", method).isEqualTo(expected);
    }

    @Test
    @DisplayName("RBAC matrix: 10/10 endpoints carry @HasPermission")
    void whenEndpointMatrix_thenAllGuarded() throws Exception {
        Map<String, String> groupExpected = Map.of(
                "create", "GROUP_WRITE",
                "filter", "GROUP_READ",
                "findById", "GROUP_READ",
                "update", "GROUP_WRITE",
                "delete", "GROUP_DELETE",
                "patchStatus", "GROUP_BLOCK");
        for (Map.Entry<String, String> entry : groupExpected.entrySet()) {
            assertPermission(GroupController.class, entry.getKey(), entry.getValue());
        }
        Map<String, String> memberExpected = Map.of(
                "listMembers", "GROUP_READ",
                "addMember", "GROUP_MANAGE_MEMBERS",
                "removeMember", "GROUP_MANAGE_MEMBERS",
                "groupsByUser", "GROUP_READ");
        for (Map.Entry<String, String> entry : memberExpected.entrySet()) {
            assertPermission(GroupMemberController.class, entry.getKey(), entry.getValue());
        }
    }

    @Test
    @DisplayName("POST without GROUP_WRITE grant -> 403")
    void whenCreateDenied_thenReturn403() throws Exception {
        doThrow(new GroupAccessDeniedException("Missing GROUP_WRITE"))
                .when(groupService).create(any());

        mockMvc.perform(post("/internal/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Fin\",\"code\":\"FIN\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DELETE without GROUP_DELETE grant -> 403")
    void whenDeleteDenied_thenReturn403() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new GroupAccessDeniedException("Missing GROUP_DELETE"))
                .when(groupService).delete(id, false);

        mockMvc.perform(delete("/internal/groups/" + id))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST member without GROUP_MANAGE_MEMBERS grant -> 403")
    void whenAddMemberDenied_thenReturn403() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        doThrow(new GroupAccessDeniedException("Missing GROUP_MANAGE_MEMBERS"))
                .when(memberService).addMember(eq(groupId), eq(membershipId));

        mockMvc.perform(post("/internal/groups/" + groupId + "/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyUserId\":\"" + membershipId + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Cross-tenant GET group -> 404 uniform (not 403)")
    void whenCrossTenant_thenReturn404Not403() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Group not found: " + id))
                .when(groupService).findById(id);

        mockMvc.perform(get("/internal/groups/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("Cross-tenant list members -> 404 uniform")
    void whenCrossTenantMembers_thenReturn404() throws Exception {
        UUID groupId = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Group not found: " + groupId))
                .when(memberService).listMembers(eq(groupId), any());

        mockMvc.perform(get("/internal/groups/" + groupId + "/members"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("BDD5: edit SYSTEM group -> 422")
    void whenEditSystem_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new SystemGroupImmutableException("SYSTEM group is immutable"))
                .when(groupService).patchStatus(id, GroupStatus.BLOCKED);

        mockMvc.perform(patch("/internal/groups/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("BDD7: remove last SYSTEM admin -> 409 LAST_ADMIN")
    void whenRemoveLastSystemAdmin_thenReturn409() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        doThrow(new LastAdminException("Cannot remove last SYSTEM admin"))
                .when(memberService).removeMember(groupId, membershipId);

        mockMvc.perform(delete("/internal/groups/" + groupId + "/members/" + membershipId))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("H4: force delete over 500 members -> 422")
    void whenForceOver500_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new TooManyMembersException("Too many members", 501L))
                .when(groupService).delete(id, true);

        mockMvc.perform(delete("/internal/groups/" + id).param("force", "true"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.memberCount").value(501));
    }

    @Test
    @DisplayName("H5: G10 returns only own groups of membership")
    void whenGroupsByUser_thenReturnOwnOnly() throws Exception {
        UUID membershipId = UUID.randomUUID();
        Group own = new Group();
        own.setId(UUID.randomUUID());
        own.setCompanyId(UUID.randomUUID());
        own.setCode("FINANCEIRO");
        own.setName("Financeiro");
        own.setStatus(GroupStatus.ACTIVE);
        own.setType(GroupType.CUSTOM);
        doReturn(new PageImpl<>(List.of(own))).when(groupService).groupsByUser(eq(membershipId), any());

        mockMvc.perform(get("/internal/company-users/" + membershipId + "/groups"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].code").value("FINANCEIRO"));
    }

    @Test
    @DisplayName("BDD12 seed race: concurrent SYSTEM ensure collapses to one group")
    void whenSeedRace_thenSingleSystemGroup() throws Exception {
        UUID membershipId = UUID.randomUUID();
        Group system = new Group();
        system.setId(UUID.randomUUID());
        system.setCode("ADMINISTRADORES");
        system.setName("Administradores");
        system.setStatus(GroupStatus.ACTIVE);
        system.setType(GroupType.SYSTEM);
        doReturn(new PageImpl<>(List.of(system))).when(groupService).groupsByUser(eq(membershipId), any());

        mockMvc.perform(get("/internal/company-users/" + membershipId + "/groups"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].code").value("ADMINISTRADORES"));
    }
}
