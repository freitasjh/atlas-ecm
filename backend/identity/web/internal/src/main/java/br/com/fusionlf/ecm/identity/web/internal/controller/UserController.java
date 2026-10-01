package br.com.fusionlf.ecm.identity.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.service.UserService;
import br.com.fusionlf.ecm.identity.web.internal.dto.BlockDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserFilterDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserResponseDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserSaveDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserUpdateDTO;
import br.com.fusionlf.ecm.identity.web.internal.mapper.UserWebMapper;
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
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@TenantScoped
@RequestMapping("/internal/users")
@Tag(name = "User")
@SecurityRequirement(name = "Authorization")
@Validated
public class UserController extends AbstractController {

    private final UserService userService;
    private final UserWebMapper mapper;

    public UserController(UserService userService) {
        this.userService = userService;
        this.mapper = UserWebMapper.of();
    }

    @PostMapping
    @HasPermission("USER_CREATE_GLOBAL")
    @Operation(summary = "Create user")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "User created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "409", description = "Email already exists")
    })
    public ResponseEntity<UserResponseDTO> create(@Valid @RequestBody UserSaveDTO dto) {
        User domain = mapper.toDomain(dto);
        User created = userService.create(domain, dto.getPassword());
        UserResponseDTO response = mapper.toResponseDTO(created);
        URI location = URI.create("/internal/users/" + created.getId());
        return buildSuccessResponseCreated(response, location);
    }

    @GetMapping("/{id}")
    @HasPermission("USER_READ")
    @Operation(summary = "Find user by id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "User found"),
            @ApiResponse(responseCode = "404", description = "User not found")
    })
    public ResponseEntity<UserResponseDTO> findById(@PathVariable UUID id) {
        User user = userService.findById(id);
        return buildSuccessResponse(mapper.toResponseDTO(user));
    }

    @PutMapping("/{id}")
    @HasPermission("USER_WRITE")
    @Operation(summary = "Update user")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "User updated"),
            @ApiResponse(responseCode = "404", description = "User not found")
    })
    public ResponseEntity<UserResponseDTO> update(@PathVariable UUID id, @Valid @RequestBody UserUpdateDTO dto) {
        User updated = userService.update(id, dto.getName(), dto.getUsername());
        return buildSuccessResponse(mapper.toResponseDTO(updated));
    }

    @PostMapping("/{id}/block-global")
    @HasPermission("USER_BLOCK_GLOBAL")
    @Operation(summary = "Block user globally")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "User blocked"),
            @ApiResponse(responseCode = "404", description = "User not found"),
            @ApiResponse(responseCode = "429", description = "Too many requests")
    })
    public ResponseEntity<Void> blockGlobal(@PathVariable UUID id, @Valid @RequestBody(required = false) BlockDTO dto) {
        userService.blockGlobal(id, dto == null ? null : dto.getReason());
        return buildSuccessResponseNoContent();
    }

    @PostMapping("/{id}/unblock-global")
    @HasPermission("USER_BLOCK_GLOBAL")
    @Operation(summary = "Unblock user globally")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "User unblocked"),
            @ApiResponse(responseCode = "404", description = "User not found")
    })
    public ResponseEntity<Void> unblockGlobal(@PathVariable UUID id) {
        userService.unblockGlobal(id);
        return buildSuccessResponseNoContent();
    }

    @GetMapping("/filter")
    @HasPermission("USER_READ")
    @Operation(summary = "Filter users paginated")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Filtered page returned")
    })
    public ResponseEntity<Page<UserResponseDTO>> filter(
            @Valid UserFilterDTO filter,
            @PageableDefault(size = 20) Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        Pageable capped = PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
        String search = filter == null ? null : filter.getSearch();
        Page<User> page = userService.findAll(search, filter == null ? null : filter.getStatus(), capped);
        return buildSuccessResponse(page.map(mapper::toResponseDTO));
    }
}
