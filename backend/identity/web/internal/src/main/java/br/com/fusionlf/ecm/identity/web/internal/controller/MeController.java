package br.com.fusionlf.ecm.identity.web.internal.controller;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.identity.api.domain.CurrentUser;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import br.com.fusionlf.ecm.identity.web.internal.dto.MeResponseDTO;
import br.com.fusionlf.ecm.identity.web.internal.mapper.UserWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/users")
@Tag(name = "User")
@SecurityRequirement(name = "Authorization")
@Validated
public class MeController extends AbstractController {

    private final AuthService authService;
    private final UserWebMapper mapper;

    public MeController(AuthService authService) {
        this.authService = authService;
        this.mapper = UserWebMapper.of();
    }

    @GetMapping("/me")
    @HasPermission("USER_READ")
    @Operation(summary = "Current user projection (bootstrap UI, no password hash)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Current user returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Cross-tenant denied")
    })
    public ResponseEntity<MeResponseDTO> me() {
        CurrentUser current = authService.me(CompanyContext.getCurrentUserId(), CompanyContext.getCurrentCompanyId());
        return buildSuccessResponse(mapper.toMeResponseDTO(current));
    }
}
