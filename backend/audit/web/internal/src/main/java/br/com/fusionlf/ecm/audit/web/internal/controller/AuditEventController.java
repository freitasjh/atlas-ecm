package br.com.fusionlf.ecm.audit.web.internal.controller;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.audit.impl.service.AuditEventQueryService;
import br.com.fusionlf.ecm.audit.web.internal.dto.AuditEventFilterDTO;
import br.com.fusionlf.ecm.audit.web.internal.dto.AuditEventResponseDTO;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Read-only trail query (COV-010, ADR-002 section 3.6). {@code AUDIT_READ} is
 * required; the company ALWAYS comes from {@code CompanyContext} and is never
 * a client filter -- a client-supplied company parameter is ignored by the
 * binding and never reaches the query service. No write endpoint exists over
 * the append-only trail.
 */
@RestController
@TenantScoped
@RequestMapping("/internal/audit")
@Tag(name = "Audit")
@SecurityRequirement(name = "Authorization")
public class AuditEventController extends AbstractController {

    private final AuditEventQueryService queryService;

    public AuditEventController(AuditEventQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/events")
    @HasPermission("AUDIT_READ")
    @Operation(summary = "List audit events of the current tenant (DESC, capped pagination)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tenant page returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden without AUDIT_READ"),
            @ApiResponse(responseCode = "404", description = "Explicit resourceId foreign or nonexistent")
    })
    public ResponseEntity<Page<AuditEventResponseDTO>> list(
            @Valid AuditEventFilterDTO filter,
            @PageableDefault(size = 20) Pageable pageable) {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new DomainException("Tenant context is required");
        }
        Pageable capped = cap(pageable);
        Page<AuditEventResponseDTO> page = queryService.query(
                        companyId,
                        filter.getResourceType(),
                        filter.getResourceId(),
                        filter.getActorCompanyUserId(),
                        filter.getFrom(),
                        filter.getTo(),
                        capped)
                .map(AuditEventResponseDTO::from);
        return buildSuccessResponse(page);
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }
}
