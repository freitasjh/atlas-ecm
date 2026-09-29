package br.com.fusionlf.ecm.identity.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.web.internal.dto.BlockDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.CompanyUserFilterDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.CompanyUserResponseDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.CompanyUserSaveDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.CompanyUserUpdateDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.InviteAcceptDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.InviteDTO;
import br.com.fusionlf.ecm.identity.web.internal.mapper.CompanyUserWebMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/internal/company-users")
@Tag(name = "CompanyUser")
@SecurityRequirement(name = "Authorization")
public class CompanyUserController extends AbstractController {

    private final CompanyUserService companyUserService;
    private final CompanyUserWebMapper mapper;
    private final ObjectMapper objectMapper;
    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    public CompanyUserController(CompanyUserService companyUserService,
                                   ObjectProvider<ObjectMapper> objectMapperProvider) {
        this.companyUserService = companyUserService;
        this.mapper = CompanyUserWebMapper.of();
        this.objectMapper = objectMapperProvider.getIfAvailable(ObjectMapper::new);
    }

    @PostMapping("/invite")
    @TenantScoped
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
    @TenantScoped
    @HasPermission("USER_READ")
    @Operation(summary = "Find company user by id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Found"),
            @ApiResponse(responseCode = "403", description = "Cross-tenant denied"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public ResponseEntity<CompanyUserResponseDTO> findById(@PathVariable UUID id) {
        CompanyUser domain = companyUserService.findById(id);
        User user = companyUserService.resolveUser(domain.getUserId());
        return buildSuccessResponse(mapper.toResponseDTO(domain,
                user == null ? null : user.getName(),
                emailValue(user)));
    }

    @PostMapping
    @TenantScoped
    @HasPermission("USER_WRITE")
    @Operation(summary = "Create member directly with default password (tenant implicit)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Member created"),
            @ApiResponse(responseCode = "400", description = "Explicit tenant or validation error"),
            @ApiResponse(responseCode = "409", description = "Already member"),
            @ApiResponse(responseCode = "429", description = "Too many requests")
    })
    public ResponseEntity<CompanyUserResponseDTO> create(@RequestBody Map<String, Object> raw) {
        if (raw != null && (raw.containsKey("companyId") || raw.containsKey("company_id"))) {
            throw new DomainException("companyId must not be provided explicitly; tenant is resolved from context");
        }
        CompanyUserSaveDTO dto;
        try {
            dto = objectMapper.convertValue(raw, CompanyUserSaveDTO.class);
        } catch (IllegalArgumentException e) {
            throw new DomainException("Malformed request");
        }
        if (dto == null) {
            throw new DomainException("Malformed request");
        }
        Set<ConstraintViolation<CompanyUserSaveDTO>> violations = VALIDATOR.validate(dto);
        if (!violations.isEmpty()) {
            throw new DomainException(violations.stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; ")));
        }
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new TenantResourceNotFoundException("companyId is required");
        }
        CompanyUser created = companyUserService.createDirectMember(
                companyId, dto.getName(), dto.getEmail(), dto.getRoleIds(), CompanyContext.getCurrentUserId());
        User user = companyUserService.resolveUser(created.getUserId());
        CompanyUserResponseDTO response = mapper.toResponseDTO(created,
                user == null ? dto.getName().trim() : user.getName(),
                user == null ? dto.getEmail().trim().toLowerCase() : emailValue(user));
        response.setInviteExpiresAt(null);
        URI location = URI.create("/internal/company-users/" + created.getId());
        return buildSuccessResponseCreated(response, location);
    }

    @PutMapping("/{id}")
    @TenantScoped
    @HasPermission("USER_WRITE")
    @Operation(summary = "Update member name and roles (never password, status or tenant)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Updated"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "403", description = "Cross-tenant denied"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public ResponseEntity<CompanyUserResponseDTO> update(@PathVariable UUID id,
                                                         @Valid @RequestBody CompanyUserUpdateDTO dto) {
        if (dto.getRoleIds() != null && dto.getRoleIds().isEmpty()) {
            throw new DomainException("roleIds must not be empty");
        }
        CompanyUser updated = companyUserService.update(id, dto.getName(), dto.getRoleIds());
        User user = companyUserService.resolveUser(updated.getUserId());
        return buildSuccessResponse(mapper.toResponseDTO(updated,
                user == null ? null : user.getName(),
                emailValue(user)));
    }

    @GetMapping("/filter")
    @TenantScoped
    @HasPermission("USER_READ")
    @Operation(summary = "Filter company users paginated with tenant isolation")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Filtered page returned")
    })
    public ResponseEntity<Page<CompanyUserResponseDTO>> filter(
            @Valid CompanyUserFilterDTO filter,
            @PageableDefault(size = 20) Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        Pageable capped = PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
        UUID companyId = filter == null ? null : filter.getCompanyId();
        String search = filter == null ? null : filter.getSearch();
        Page<CompanyUser> page = companyUserService.findByCompanyId(
                companyId, search, filter == null ? null : filter.getStatus(), capped);
        List<UUID> userIds = page.getContent().stream()
                .map(CompanyUser::getUserId)
                .filter(userId -> userId != null)
                .distinct()
                .toList();
        Map<UUID, User> users = companyUserService.resolveUsersByIds(userIds);
        Page<CompanyUserResponseDTO> result = page.map(domain -> {
            User user = users.get(domain.getUserId());
            CompanyUserResponseDTO dto = mapper.toResponseDTO(domain,
                    user == null ? null : user.getName(),
                    emailValue(user));
            dto.setInviteExpiresAt(null);
            return dto;
        });
        return buildSuccessResponse(result);
    }

    @PostMapping("/{id}/block")
    @TenantScoped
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
        return buildSuccessResponse(enriched(blocked));
    }

    @PostMapping("/{id}/unblock")
    @TenantScoped
    @HasPermission("USER_BLOCK")
    @Operation(summary = "Unblock company user in tenant")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Unblocked"),
            @ApiResponse(responseCode = "403", description = "Cross-tenant denied")
    })
    public ResponseEntity<CompanyUserResponseDTO> unblock(@PathVariable UUID id) {
        return buildSuccessResponse(enriched(companyUserService.unblock(id)));
    }

    private static String emailValue(User user) {
        return user == null || user.getEmail() == null ? null : user.getEmail().value();
    }

    private CompanyUserResponseDTO enriched(CompanyUser domain) {
        User user = companyUserService.resolveUser(domain.getUserId());
        return mapper.toResponseDTO(domain,
                user == null ? null : user.getName(),
                emailValue(user));
    }

    @DeleteMapping("/{id}")
    @TenantScoped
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
