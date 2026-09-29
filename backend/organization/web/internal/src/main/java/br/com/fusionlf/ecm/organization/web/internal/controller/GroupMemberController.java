package br.com.fusionlf.ecm.organization.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupMember;
import br.com.fusionlf.ecm.organization.api.service.GroupMemberService;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupResponseDTO;
import br.com.fusionlf.ecm.organization.web.internal.dto.MemberResponseDTO;
import br.com.fusionlf.ecm.organization.web.internal.dto.MemberSaveDTO;
import br.com.fusionlf.ecm.organization.web.internal.mapper.GroupMemberWebMapper;
import br.com.fusionlf.ecm.organization.web.internal.mapper.GroupWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@TenantScoped
@RequestMapping("/internal")
@Tag(name = "GroupMember")
@SecurityRequirement(name = "Authorization")
public class GroupMemberController extends AbstractController {

    private final GroupMemberService memberService;
    private final GroupService groupService;
    private final GroupMemberWebMapper mapper;
    private final GroupWebMapper groupMapper;

    public GroupMemberController(GroupMemberService memberService, GroupService groupService) {
        this.memberService = memberService;
        this.groupService = groupService;
        this.mapper = GroupMemberWebMapper.of();
        this.groupMapper = GroupWebMapper.of();
    }

    @GetMapping("/groups/{id}/members")
    @HasPermission("GROUP_READ")
    @Operation(summary = "List group members paginated")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Members page returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Group not found")
    })
    public ResponseEntity<Page<MemberResponseDTO>> listMembers(
            @PathVariable UUID id,
            @PageableDefault(size = 20) Pageable pageable) {
        Pageable capped = cap(pageable);
        Page<GroupMember> page = memberService.listMembers(id, capped);
        return buildSuccessResponse(page.map(mapper::toResponseDTO));
    }

    @PostMapping("/groups/{id}/members")
    @HasPermission("GROUP_MANAGE_MEMBERS")
    @Operation(summary = "Add one member to group")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Member added"),
            @ApiResponse(responseCode = "404", description = "Group or user not found"),
            @ApiResponse(responseCode = "409", description = "Already a member"),
            @ApiResponse(responseCode = "422", description = "Member inactive")
    })
    public ResponseEntity<MemberResponseDTO> addMember(
            @PathVariable UUID id,
            @Valid @RequestBody MemberSaveDTO dto) {
        GroupMember added = memberService.addMember(id, dto.getCompanyUserId());
        MemberResponseDTO response = mapper.toResponseDTO(added);
        URI location = URI.create("/internal/groups/" + id + "/members/" + added.getCompanyUserId());
        return buildSuccessResponseCreated(response, location);
    }

    @DeleteMapping("/groups/{id}/members/{companyUserId}")
    @HasPermission("GROUP_MANAGE_MEMBERS")
    @Operation(summary = "Remove member from group")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Member removed"),
            @ApiResponse(responseCode = "404", description = "Group or member not found"),
            @ApiResponse(responseCode = "409", description = "Last SYSTEM admin")
    })
    public ResponseEntity<Void> removeMember(
            @PathVariable UUID id,
            @PathVariable UUID companyUserId) {
        memberService.removeMember(id, companyUserId);
        return buildSuccessResponseNoContent();
    }

    @GetMapping("/company-users/{companyUserId}/groups")
    @HasPermission("GROUP_READ")
    @Operation(summary = "List groups of a company user paginated")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Groups page returned"),
            @ApiResponse(responseCode = "404", description = "User not found cross-tenant")
    })
    public ResponseEntity<Page<GroupResponseDTO>> groupsByUser(
            @PathVariable UUID companyUserId,
            @PageableDefault(size = 20) Pageable pageable) {
        Pageable capped = cap(pageable);
        Page<Group> page = groupService.groupsByUser(companyUserId, capped);
        return buildSuccessResponse(page.map(groupMapper::toResponseDTO));
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }
}
