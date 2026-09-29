package br.com.fusionlf.ecm.organization.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupFilter;
import br.com.fusionlf.ecm.organization.api.exception.GroupImmutableFieldException;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupFilterDTO;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupResponseDTO;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupSaveDTO;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupStatusDTO;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupUpdateDTO;
import br.com.fusionlf.ecm.organization.web.internal.mapper.GroupWebMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@TenantScoped
@RequestMapping("/internal/groups")
@Tag(name = "Group")
@SecurityRequirement(name = "Authorization")
public class GroupController extends AbstractController {

    private final GroupService groupService;
    private final GroupWebMapper mapper;
    private final ObjectMapper objectMapper;
    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
        this.mapper = GroupWebMapper.of();
        this.objectMapper = new ObjectMapper();
    }

    @PostMapping
    @HasPermission("GROUP_WRITE")
    @Operation(summary = "Create CUSTOM group")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Group created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "409", description = "Code already exists")
    })
    public ResponseEntity<GroupResponseDTO> create(@Valid @RequestBody GroupSaveDTO dto) {
        Group created = groupService.create(mapper.toDomain(dto));
        GroupResponseDTO response = mapper.toResponseDTO(created);
        URI location = URI.create("/internal/groups/" + created.getId());
        return buildSuccessResponseCreated(response, location);
    }

    @GetMapping("/filter")
    @HasPermission("GROUP_READ")
    @Operation(summary = "Filter groups paginated")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Filtered page returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden")
    })
    public ResponseEntity<Page<GroupResponseDTO>> filter(
            @Valid GroupFilterDTO filter,
            @PageableDefault(size = 20) Pageable pageable) {
        Pageable capped = cap(pageable);
        GroupFilter domainFilter = mapper.toFilter(filter);
        Page<Group> page = groupService.filter(domainFilter, capped);
        return buildSuccessResponse(page.map(mapper::toResponseDTO));
    }

    @GetMapping("/{id}")
    @HasPermission("GROUP_READ")
    @Operation(summary = "Find group by id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Group found"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Group not found")
    })
    public ResponseEntity<GroupResponseDTO> findById(@PathVariable UUID id) {
        return buildSuccessResponse(mapper.toResponseDTO(groupService.findById(id)));
    }

    @PutMapping("/{id}")
    @HasPermission("GROUP_WRITE")
    @Operation(summary = "Update group name and description (code/type immutable)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Group updated"),
            @ApiResponse(responseCode = "400", description = "Validation or immutable field error"),
            @ApiResponse(responseCode = "404", description = "Group not found"),
            @ApiResponse(responseCode = "422", description = "SYSTEM group immutable")
    })
    public ResponseEntity<GroupResponseDTO> update(
            @PathVariable UUID id,
            @RequestBody Map<String, Object> raw) {
        if (raw != null && (raw.containsKey("code") || raw.containsKey("type"))) {
            throw new GroupImmutableFieldException("code and type are immutable");
        }
        GroupUpdateDTO dto;
        try {
            dto = objectMapper.convertValue(raw, GroupUpdateDTO.class);
        } catch (IllegalArgumentException e) {
            throw new DomainException("Malformed request");
        }
        if (dto == null) {
            throw new DomainException("Malformed request");
        }
        Set<ConstraintViolation<GroupUpdateDTO>> violations = VALIDATOR.validate(dto);
        if (!violations.isEmpty()) {
            throw new DomainException(violations.stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; ")));
        }
        Group updated = groupService.update(id, mapper.toDomain(dto));
        return buildSuccessResponse(mapper.toResponseDTO(updated));
    }

    @DeleteMapping("/{id}")
    @HasPermission("GROUP_DELETE")
    @Operation(summary = "Delete CUSTOM group (?force to cascade members)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Group deleted"),
            @ApiResponse(responseCode = "404", description = "Group not found"),
            @ApiResponse(responseCode = "409", description = "Group not empty"),
            @ApiResponse(responseCode = "422", description = "SYSTEM immutable or too many members")
    })
    public ResponseEntity<Void> delete(
            @PathVariable UUID id,
            @RequestParam(name = "force", required = false, defaultValue = "false") boolean force) {
        groupService.delete(id, force);
        return buildSuccessResponseNoContent();
    }

    @PatchMapping("/{id}/status")
    @HasPermission("GROUP_BLOCK")
    @Operation(summary = "Block/unblock CUSTOM group")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Status updated"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Group not found"),
            @ApiResponse(responseCode = "422", description = "SYSTEM group immutable")
    })
    public ResponseEntity<GroupResponseDTO> patchStatus(
            @PathVariable UUID id,
            @Valid @RequestBody GroupStatusDTO dto) {
        Group patched = groupService.patchStatus(id, dto.getStatus());
        return buildSuccessResponse(mapper.toResponseDTO(patched));
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }
}
