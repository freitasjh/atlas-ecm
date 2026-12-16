package br.com.fusionlf.ecm.audit.web.internal.controller;

import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeRequest;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeRunView;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeService;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunPort;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunView;
import br.com.fusionlf.ecm.audit.web.internal.dto.RetentionPurgeConfirmDTO;
import br.com.fusionlf.ecm.audit.web.internal.dto.RetentionPurgeRequestDTO;
import br.com.fusionlf.ecm.audit.web.internal.dto.RetentionPurgeRunResponseDTO;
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
 * Manual purge surface (ADR-001, SPEC section 8.1 frozen routes): thin HTTP
 * boundary over {@code RetentionPurgeService}. No business rule lives here —
 * scope (own tenant, explicit foreign tenant, {@code global=true}), the
 * two-admin confirmation and every refusal are decided by the service and
 * raised as typed {@code BaseException}s whose Reason already carries the
 * HTTP status; the global handler maps them and this controller never
 * catch-and-remaps. Deliberately NOT {@code @TenantScoped} (F1/F2): a global
 * run is requested/confirmed by a platform actor whose JWT may carry no
 * company claim, so the tenant guard cannot run at this boundary — scope is
 * enforced inside the service (404 anti-oracle), and both routes are
 * allowlisted in {@code TenantScopedRouteSweepIT} for that reason.
 */
@RestController
@RequestMapping("/internal/audit/retention")
@Tag(name = "Retention")
@SecurityRequirement(name = "Authorization")
public class RetentionPurgeController extends AbstractController {

    private final RetentionPurgeService purgeService;
    private final RetentionRunPort runPort;

    public RetentionPurgeController(RetentionPurgeService purgeService, RetentionRunPort runPort) {
        this.purgeService = purgeService;
        this.runPort = runPort;
    }

    @PostMapping("/purge-runs")
    @HasPermission("RETENTION_PURGE")
    @Operation(summary = "Request a manual purge (dry run + confirmation hash)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Purge run requested (RUNNING, dry)"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden without RETENTION_PURGE, or global=true without PLATFORM_ADMIN"),
            @ApiResponse(responseCode = "404", description = "Explicit companyId foreign to a non-platform actor")
    })
    public ResponseEntity<RetentionPurgeRunResponseDTO> request(
            @Valid @RequestBody(required = false) RetentionPurgeRequestDTO body) {
        // Body optional per SPEC §8.1 semantics: {} means context tenant.
        // A present-but-empty/partial body binds to defaults (null company,
        // global=false) — no required-field validation freezes here.
        RetentionPurgeRequestDTO safe = body == null ? new RetentionPurgeRequestDTO() : body;
        UUID runId = purgeService.requestManualPurge(
                new RetentionPurgeRequest(safe.getCompanyId(), safe.isGlobal()));
        RetentionRunView created = runPort.findRun(runId)
                .orElseThrow(() -> new IllegalStateException("Purge run just created but not readable: " + runId));
        return buildSuccessResponseCreated(
                RetentionPurgeRunResponseDTO.from(toRunView(created)),
                "/internal/audit/retention/purge-runs/" + runId);
    }

    @PostMapping("/purge-runs/{runId}/confirm")
    @HasPermission("RETENTION_PURGE")
    @Operation(summary = "Confirm a manual purge with a second administrator (executes)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Purge executed; run closed with final counts"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden without RETENTION_PURGE, or confirmer is the requester (SAME_ADMIN)"),
            @ApiResponse(responseCode = "404", description = "Run of another tenant, global run for a non-platform actor, or nonexistent"),
            @ApiResponse(responseCode = "409", description = "Run already terminal, or another run holds the purge lock"),
            @ApiResponse(responseCode = "422", description = "Confirmation hash diverges, or run kind is not PURGE")
    })
    public ResponseEntity<RetentionPurgeRunResponseDTO> confirm(
            @PathVariable UUID runId,
            @Valid @RequestBody RetentionPurgeConfirmDTO body) {
        RetentionPurgeRunView view = purgeService.confirmManualPurge(runId, body.getConfirmationHash());
        return buildSuccessResponse(RetentionPurgeRunResponseDTO.from(view));
    }

    private static RetentionPurgeRunView toRunView(RetentionRunView run) {
        return new RetentionPurgeRunView(
                run.runId(), run.runKind(), run.status(), run.dryRun(), run.companyId(),
                run.confirmationHash(), run.counts(), run.requestedBy(), run.approvedBy(),
                run.startedAt(), run.finishedAt());
    }
}
