package br.com.fusionlf.ecm.identity.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.identity.web.internal.dto.BlockDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.CompanyUserFilterDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.CompanyUserResponseDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.InviteAcceptDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.InviteDTO;
import br.com.fusionlf.ecm.identity.web.internal.mapper.CompanyUserWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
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
@RequestMapping("/internal/company-users")
@Tag(name = "CompanyUser")
@SecurityRequirement(name = "Authorization")
@Validated
public class CompanyUserController extends AbstractController {

    private final CompanyUserService companyUserService;
    private final CompanyUserWebMapper mapper;

    public CompanyUserController(CompanyUserService companyUserService) {
        this.companyUserService = companyUserService;
        this.mapper = CompanyUserWebMapper.of();
    }

    @PostMapping("/invite")
    @HasPermission("USER_INVITE")
    @Operation(summary = "Invite user to company")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Invite created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "409", description = "Already member"),
            @ApiResponse(responseCode = "429", description = "Too many requests")
    })
    public ResponseEntity<CompanyUserResponseDTO> invite(@Valid @RequestBody InviteDTO dto) {
        UUID companyId = dto.getCompanyId() != null ? dto.getCompanyId() : CompanyContext.getCurrentCompanyId();
        CompanyUserService.InviteResult result = companyUserService.invite(
                companyId, dto.getEmail(), dto.getName(), dto.getRoleIds(), CompanyContext.getCurrentUserId());
        CompanyUserResponseDTO response = mapper.toResponseDTO(result.companyUser());
        URI location = URI.create("/internal/company-users/" + result.companyUser().getId());
        return buildSuccessResponseCreated(response, location);
    }

    @PostMapping("/accept")
    @Operation(summary = "Accept invite (public)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Invite accepted"),
            @ApiResponse(responseCode = "404", description = "Invite not found"),
            @ApiResponse(responseCode = "410", description = "Invite expired"),
            @ApiResponse(responseCode = "429", description = "Too many requests")
    })
    public ResponseEntity<CompanyUserResponseDTO> accept(@Valid @RequestBody InviteAcceptDTO dto) {
        CompanyUser accepted = companyUserService.accept(dto.getToken(), dto.getPassword());
        return buildSuccessResponse(mapper.toResponseDTO(accepted));
    }

    @GetMapping("/{id}")
    @HasPermission("USER_READ")
    @Operation(summary = "Find company user by id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Found"),
            @ApiResponse(responseCode = "403", description = "Cross-tenant denied"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public ResponseEntity<CompanyUserResponseDTO> findById(@PathVariable UUID id) {
        return buildSuccessResponse(mapper.toResponseDTO(companyUserService.findById(id)));
    }

    @GetMapping("/filter")
    @HasPermission("USER_READ")
    @Operation(summary = "Filter company users paginated with tenant isolation")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Filtered page returned")
    })
    public ResponseEntity<Page<CompanyUserResponseDTO>> filter(
            @Valid CompanyUserFilterDTO filter,
            @PageableDefault(size = 20) @Max(value = 100, message = "size max 100") Pageable pageable) {
        UUID companyId = filter == null ? null : filter.getCompanyId();
        String search = filter == null ? null : filter.getSearch();
        Page<CompanyUser> page = companyUserService.findByCompanyId(
                companyId, search, filter == null ? null : filter.getStatus(), pageable);
        return buildSuccessResponse(page.map(mapper::toResponseDTO));
    }

    @PostMapping("/{id}/block")
    @HasPermission("USER_BLOCK")
    @Operation(summary = "Block company user in tenant")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Blocked"),
            @ApiResponse(responseCode = "403", description = "Cross-tenant denied"),
            @ApiResponse(responseCode = "429", description = "Too many requests")
    })
    public ResponseEntity<CompanyUserResponseDTO> block(@PathVariable UUID id,
                                                        @Valid @RequestBody(required = false) BlockDTO dto) {
        CompanyUser blocked = companyUserService.block(id, dto == null ? null : dto.getReason());
        return buildSuccessResponse(mapper.toResponseDTO(blocked));
    }

    @PostMapping("/{id}/unblock")
    @HasPermission("USER_BLOCK")
    @Operation(summary = "Unblock company user in tenant")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Unblocked"),
            @ApiResponse(responseCode = "403", description = "Cross-tenant denied")
    })
    public ResponseEntity<CompanyUserResponseDTO> unblock(@PathVariable UUID id) {
        return buildSuccessResponse(mapper.toResponseDTO(companyUserService.unblock(id)));
    }

    @DeleteMapping("/{id}")
    @HasPermission("USER_WRITE")
    @Operation(summary = "Remove company user (soft)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Removed"),
            @ApiResponse(responseCode = "403", description = "Cross-tenant denied")
    })
    public ResponseEntity<Void> remove(@PathVariable UUID id) {
        companyUserService.remove(id);
        return buildSuccessResponseNoContent();
    }
}
