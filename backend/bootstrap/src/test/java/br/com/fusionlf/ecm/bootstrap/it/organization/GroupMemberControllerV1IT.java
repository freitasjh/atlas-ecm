package br.com.fusionlf.ecm.bootstrap.it.organization;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupMember;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import br.com.fusionlf.ecm.organization.api.exception.LastAdminException;
import br.com.fusionlf.ecm.organization.api.exception.MemberAlreadyExistsException;
import br.com.fusionlf.ecm.organization.api.exception.MemberInactiveException;
import br.com.fusionlf.ecm.organization.api.service.GroupMemberService;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (BE-10): real context + filter chain.
 */
class GroupMemberControllerV1IT extends AbstractIT {

    @BeforeEach
    void seedAclFixture() {
        seedSecureAclFixture();
    }

    @MockitoBean
    private GroupMemberService memberService;

    @MockitoBean
    private GroupService groupService;

    private GroupMember fakeMember(UUID groupId, UUID companyUserId) {
        GroupMember member = new GroupMember();
        member.setId(UUID.randomUUID());
        member.setGroupId(groupId);
        member.setCompanyUserId(companyUserId);
        member.setUserName("Jane Doe");
        member.setUserEmail("j***@***");
        member.setMembershipStatus("ACTIVE");
        member.setAddedBy(UUID.randomUUID());
        member.setAddedAt(LocalDateTime.now());
        return member;
    }

    private Group fakeGroup(UUID id) {
        Group group = new Group();
        group.setId(id);
        group.setCompanyId(UUID.randomUUID());
        group.setCode("FINANCEIRO");
        group.setName("Financeiro");
        group.setStatus(GroupStatus.ACTIVE);
        group.setType(GroupType.CUSTOM);
        return group;
    }

    @Test
    @DisplayName("POST /internal/groups/{id}/members active same-tenant -> 201")
    void whenAddActive_thenReturn201() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        doReturn(fakeMember(groupId, membershipId)).when(memberService).addMember(eq(groupId), eq(membershipId));

        mockMvc.perform(post("/internal/groups/" + groupId + "/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyUserId\":\"" + membershipId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.companyUserId").value(membershipId.toString()))
                .andExpect(jsonPath("$.userEmail").value("j***@***"));
    }

    @Test
    @DisplayName("POST /internal/groups/{id}/members duplicate -> 409")
    void whenAddDuplicate_thenReturn409() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        doThrow(new MemberAlreadyExistsException("Already a member"))
                .when(memberService).addMember(eq(groupId), eq(membershipId));

        mockMvc.perform(post("/internal/groups/" + groupId + "/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyUserId\":\"" + membershipId + "\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("POST /internal/groups/{id}/members inactive -> 422")
    void whenAddInactive_thenReturn422() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        doThrow(new MemberInactiveException("Membership is not active"))
                .when(memberService).addMember(eq(groupId), eq(membershipId));

        mockMvc.perform(post("/internal/groups/" + groupId + "/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyUserId\":\"" + membershipId + "\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("POST /internal/groups/{id}/members cross-tenant -> 404")
    void whenAddCrossTenant_thenReturn404() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Group not found: " + groupId))
                .when(memberService).addMember(eq(groupId), eq(membershipId));

        mockMvc.perform(post("/internal/groups/" + groupId + "/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyUserId\":\"" + membershipId + "\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST /internal/groups/{id}/members null body -> 400")
    void whenAddNullBody_thenReturn400() throws Exception {
        UUID groupId = UUID.randomUUID();

        mockMvc.perform(post("/internal/groups/" + groupId + "/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("DELETE /internal/groups/{id}/members/{uid} existing -> 204")
    void whenRemoveExisting_thenReturn204() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        doNothing().when(memberService).removeMember(groupId, membershipId);

        mockMvc.perform(delete("/internal/groups/" + groupId + "/members/" + membershipId))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE last SYSTEM admin -> 409 LAST_ADMIN")
    void whenRemoveLastAdmin_thenReturn409() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        doThrow(new LastAdminException("Cannot remove last SYSTEM admin"))
                .when(memberService).removeMember(groupId, membershipId);

        mockMvc.perform(delete("/internal/groups/" + groupId + "/members/" + membershipId))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("DELETE non-member -> 404")
    void whenRemoveNonMember_thenReturn404() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Membership not found"))
                .when(memberService).removeMember(groupId, membershipId);

        mockMvc.perform(delete("/internal/groups/" + groupId + "/members/" + membershipId))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /internal/groups/{id}/members -> 200 paginated")
    void whenListMembers_thenReturn200() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        Page<GroupMember> page = new PageImpl<>(List.of(fakeMember(groupId, membershipId)));
        doReturn(page).when(memberService).listMembers(eq(groupId), any());

        mockMvc.perform(get("/internal/groups/" + groupId + "/members").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].companyUserId").value(membershipId.toString()))
                .andExpect(jsonPath("$.content[0].userName").value("Jane Doe"));
    }

    @Test
    @DisplayName("GET /internal/company-users/{uid}/groups (G10) -> 200 paginated")
    void whenGroupsByUser_thenReturn200() throws Exception {
        UUID membershipId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        Page<Group> page = new PageImpl<>(List.of(fakeGroup(groupId)));
        doReturn(page).when(groupService).groupsByUser(eq(membershipId), any());

        mockMvc.perform(get("/internal/company-users/" + membershipId + "/groups").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(groupId.toString()));
    }

    @Test
    @DisplayName("GET /internal/company-users/{uid}/groups cross-tenant -> 404")
    void whenGroupsByUserCrossTenant_thenReturn404() throws Exception {
        UUID membershipId = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Membership not found"))
                .when(groupService).groupsByUser(eq(membershipId), any());

        mockMvc.perform(get("/internal/company-users/" + membershipId + "/groups"))
                .andExpect(status().isNotFound());
    }
}
