package br.com.fusionlf.ecm.identity.web.internal.controller;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunPort;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunView;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.identity.api.exception.ErasureRunNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.ErasurePreview;
import br.com.fusionlf.ecm.identity.api.service.ErasureResult;
import br.com.fusionlf.ecm.identity.api.service.UserErasureService;
import br.com.fusionlf.ecm.identity.web.internal.dto.ErasureConfirmDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.ErasurePreviewDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.ErasureResultDTO;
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

import java.util.Map;
import java.util.UUID;

/**
 * LGPD erasure HTTP surface (C-11/ADR-002, SPEC section 6.4 frozen routes).
 * Thin REST boundary over {@link UserErasureService}: it never writes an
 * entity, never emits an {@code audit_event} and never calls an
 * {@code AuditRecorder} (D-G — the run row is the trail).
 *
 * <p>Deliberately NOT {@code @TenantScoped} (same decision as ADR-001's
 * {@code RetentionPurgeController}): erasure is a GLOBAL operation owned by a
 * tenantless {@code PLATFORM_ADMIN} JWT and {@code userId} is a global id, so
 * a company claim must NOT be required here. Scope is enforced by the
 * platform-only {@code USER_ERASE} code (decided before any lookup) and, at
 * confirm time, by the subject check of SPEC section 6.4.1 step 2. Both routes
 * are allowlisted in {@code TenantScopedRouteSweepIT} for that reason.</p>
 *
 * <p>Exceptions are translated by the global handler from the
 * {@code BaseException}'s own HTTP status; this controller never
 * catch-and-remaps.</p>
 */
@RestController
@RequestMapping("/internal/users")
@Tag(name = "User Erasure")
@SecurityRequirement(name = "Authorization")
public class UserErasureController extends AbstractController {

    private final UserErasureService userErasureService;
    private final RetentionRunPort retentionRunPort;

    public UserErasureController(UserErasureService userErasureService, RetentionRunPort retentionRunPort) {
        this.userErasureService = userErasureService;
        this.retentionRunPort = retentionRunPort;
    }

    @PostMapping("/{userId}/erasure-requests")
    @HasPermission("USER_ERASE")
    @Operation(summary = "Request a user erasure (dry run + confirmation hash)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Erasure preview returned (dry RUNNING run only)"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden without USER_ERASE"),
            @ApiResponse(responseCode = "404", description = "Unknown userId")
    })
    public ResponseEntity<ErasurePreviewDTO> request(@PathVariable UUID userId) {
        UUID requestedBy = CompanyContext.getCurrentUserId();
        ErasurePreview preview = userErasureService.requestErasure(userId, requestedBy);
        return buildSuccessResponse(ErasurePreviewDTO.from(preview));
    }

    @PostMapping("/{userId}/erasure-requests/{runId}/confirm")
    @HasPermission("USER_ERASE")
    @Operation(summary = "Confirm a user erasure with a second administrator (executes)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Erasure executed; run closed as COMPLETED"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden without USER_ERASE, or SAME_ADMIN"),
            @ApiResponse(responseCode = "404", description = "Unknown run or run subject of another userId"),
            @ApiResponse(responseCode = "409", description = "Run already closed"),
            @ApiResponse(responseCode = "422", description = "Confirmation hash diverges (HASH_MISMATCH)"),
            @ApiResponse(responseCode = "502", description = "Client-IP window partially completed (ERASURE_IP_PARTIAL)")
    })
    public ResponseEntity<ErasureResultDTO> confirm(
            @PathVariable UUID userId,
            @PathVariable UUID runId,
            @Valid @RequestBody ErasureConfirmDTO body) {
        // SPEC §6.4.1 steps 1-2: unknown run => 404 without rejection; a run
        // whose subject differs from the path userId => 404 (never confirm a
        // foreign run). execute(runId, confirmedBy) has no userId parameter,
        // so this boundary check is the only place step 2 can be enforced.
        RetentionRunView run = retentionRunPort.findRun(runId)
                .orElseThrow(ErasureRunNotFoundException::new);
        UUID subject = subjectOf(run);
        if (!userId.equals(subject)) {
            throw new ErasureRunNotFoundException();
        }

        UUID confirmedBy = CompanyContext.getCurrentUserId();
        // F2: the submitted hash is validated by the service against the run's
        // stored confirmation_hash BEFORE any write (422 + rejectRun on drift).
        ErasureResult result = userErasureService.execute(runId, confirmedBy, body.getConfirmationHash());
        return buildSuccessResponse(ErasureResultDTO.from(result));
    }

    private static UUID subjectOf(RetentionRunView run) {
        Map<String, Object> counts = run.counts();
        if (counts == null) {
            throw new ErasureRunNotFoundException();
        }
        Object raw = counts.get("subject_user_id");
        if (raw instanceof UUID uuid) {
            return uuid;
        }
        if (raw instanceof String text) {
            try {
                return UUID.fromString(text);
            } catch (IllegalArgumentException ignored) {
                // fall through to the generic 404 — never leak malformed run internals
            }
        }
        throw new ErasureRunNotFoundException();
    }
}
