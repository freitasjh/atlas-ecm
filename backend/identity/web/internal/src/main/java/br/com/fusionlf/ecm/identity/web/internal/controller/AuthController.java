package br.com.fusionlf.ecm.identity.web.internal.controller;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import br.com.fusionlf.ecm.identity.web.internal.dto.ChangePasswordDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.LoginDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.LoginResponseDTO;
import br.com.fusionlf.ecm.identity.web.internal.mapper.UserWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/auth")
@Tag(name = "Auth")
@Validated
public class AuthController extends AbstractController {

    private final AuthService authService;
    private final UserWebMapper mapper;

    public AuthController(AuthService authService) {
        this.authService = authService;
        this.mapper = UserWebMapper.of();
    }

    @PostMapping("/login")
    @Operation(summary = "Login (public)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authenticated"),
            @ApiResponse(responseCode = "300", description = "Multiple tenants, companyId required"),
            @ApiResponse(responseCode = "401", description = "Invalid credentials"),
            @ApiResponse(responseCode = "403", description = "Blocked or no membership"),
            @ApiResponse(responseCode = "423", description = "Account locked"),
            @ApiResponse(responseCode = "429", description = "Too many requests")
    })
    public ResponseEntity<LoginResponseDTO> login(@Valid @RequestBody LoginDTO dto, HttpServletRequest request) {
        String clientIp = request == null ? null : request.getRemoteAddr();
        LoginToken token = authService.login(dto.getEmail(), dto.getPassword(), dto.getCompanyId(), clientIp);
        return buildSuccessResponse(mapper.toLoginResponseDTO(token));
    }

    @PostMapping("/logout")
    @Operation(summary = "Logout (jti blacklist handled client-side until refresh)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Logged out")
    })
    public ResponseEntity<Void> logout() {
        return buildSuccessResponseNoContent();
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change own password (allowed under must-change-password)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Password changed, new JWT issued"),
            @ApiResponse(responseCode = "400", description = "Weak password or confirmation mismatch"),
            @ApiResponse(responseCode = "401", description = "Current password incorrect"),
            @ApiResponse(responseCode = "403", description = "Membership inactive"),
            @ApiResponse(responseCode = "429", description = "Too many requests")
    })
    public ResponseEntity<LoginResponseDTO> changePassword(@Valid @RequestBody ChangePasswordDTO dto,
                                                           HttpServletRequest request) {
        String header = request == null ? null : request.getHeader("Authorization");
        String rawToken = header != null && header.startsWith("Bearer ") ? header.substring("Bearer ".length()).trim() : null;
        String clientIp = request == null ? null : request.getRemoteAddr();
        LoginToken token = authService.changePassword(
                CompanyContext.getCurrentUserId(), CompanyContext.getCurrentCompanyId(),
                dto.getOldPassword(), dto.getNewPassword(), dto.getConfirmPassword(), rawToken, clientIp);
        return buildSuccessResponse(mapper.toLoginResponseDTO(token));
    }
}
