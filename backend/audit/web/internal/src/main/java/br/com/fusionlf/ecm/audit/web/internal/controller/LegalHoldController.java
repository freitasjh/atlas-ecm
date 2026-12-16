package br.com.fusionlf.ecm.audit.web.internal.controller;

import br.com.fusionlf.ecm.audit.api.service.LegalHoldService;
import br.com.fusionlf.ecm.audit.web.internal.dto.LegalHoldCreateDTO;
import br.com.fusionlf.ecm.audit.web.internal.dto.LegalHoldResponseDTO;
import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Legal-hold surface (ADR-001, SPEC section 8.1 frozen routes): thin HTTP
 * boundary over {@code LegalHoldService}. The tenant-wide rule, the scoped
 * lookups and every refusal are decided by the service and raised as typed
 * {@code BaseException}s whose Reason already carries the HTTP status; the
 * global handler maps them and this controller never catch-and-remaps.
 * Release is a state transition (200), never a DELETE. Deliberately NOT
 * {@code @TenantScoped} (F1/F2): a tenant-wide hold is placed/released by a
 * platform actor whose JWT may carry no company claim, so the tenant guard
 * cannot run at this boundary — scope is enforced inside the service
 * (403/404 rules), and both routes are allowlisted in
 * {@code TenantScopedRouteSweepIT} for that reason.
 */
@RestController
@RequestMapping("/internal/audit/legal-holds")
@Tag(name = "Legal holds")
@SecurityRequirement(name = "Authorization")
public class LegalHoldController extends AbstractController {

    private final LegalHoldService legalHoldService;

    public LegalHoldController(LegalHoldService legalHoldService) {
        this.legalHoldService = legalHoldService;
    }

    @PostMapping
    @HasPermission("RETENTION_PURGE")
    @Operation(summary = "Place a legal hold (resource, document type or tenant-wide)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Legal hold placed"),
            @ApiResponse(responseCode = "400", description = "Validation failed (e.g. blank reason)"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden without RETENTION_PURGE, or tenant-wide hold without PLATFORM_ADMIN"),
            @ApiResponse(responseCode = "404", description = "Explicit companyId foreign to a non-platform actor"),
            @ApiResponse(responseCode = "422", description = "expiresAt present but not in the future")
    })
    public ResponseEntity<LegalHoldResponseDTO> place(@Valid @RequestBody LegalHoldCreateDTO body) {
        LegalHoldResponseDTO response = LegalHoldResponseDTO.from(legalHoldService.place(body.toCommand()));
        return buildSuccessResponseCreated(response, "/internal/audit/legal-holds/" + response.getHoldId());
    }

    @PostMapping("/{holdId}/release")
    @HasPermission("RETENTION_PURGE")
    @Operation(summary = "Release a legal hold (state transition, never DELETE)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Legal hold released"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden without RETENTION_PURGE, or tenant-wide hold without PLATFORM_ADMIN"),
            @ApiResponse(responseCode = "404", description = "Hold of another tenant, or nonexistent (anti-oracle)"),
            @ApiResponse(responseCode = "409", description = "Hold already released")
    })
    public ResponseEntity<LegalHoldResponseDTO> release(@PathVariable UUID holdId) {
        return buildSuccessResponse(LegalHoldResponseDTO.from(legalHoldService.release(holdId)));
    }
}
