package br.com.fusionlf.ecm.accesscontrol.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantListResponseDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantSaveRequestDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.InheritancePatchDTO;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

/**
 * P5-P8 document permission endpoints.
 *
 * <p>Thin by contract: L1 is the {@link HasPermission} code, the tenant guard is
 * {@link TenantScoped}, the payload is validated by {@link GrantSaveRequestDTO} and everything else
 * is delegated to the same {@link PermissionEndpointSupport} used by the folder endpoints, so the
 * two rule sets cannot diverge. This class contains no ACL rule and never touches a repository or an
 * implementation class.</p>
 */
@RestController
@TenantScoped
@RequestMapping("/internal/documents/{id}/permissions")
@Tag(name = "DocumentPermissions")
@SecurityRequirement(name = "Authorization")
public class DocumentPermissionController extends AbstractController {

    private final PermissionEndpointSupport support;

    public DocumentPermissionController(PermissionEndpointSupport support) {
        this.support = Objects.requireNonNull(support, "support must not be null");
    }

    @GetMapping
    @HasPermission("DOCUMENT_READ")
    @Operation(summary = "List document grants (P5, requires L2 MANAGE)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Grants returned"),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token"),
            @ApiResponse(responseCode = "403", description = "L1 or L2 MANAGE, only after READ"),
            @ApiResponse(responseCode = "404", description = "Node, tenant or anti-oracle equivalent"),
            @ApiResponse(responseCode = "503", description = "ACL infrastructure unavailable")
    })
    public ResponseEntity<GrantListResponseDTO> list(@PathVariable UUID id) {
        return buildSuccessResponse(support.list(ResourceType.DOCUMENT, id));
    }

    @PutMapping
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Replace document grants idempotently (P6)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Final grant set returned with warnings"),
            @ApiResponse(responseCode = "400", description = "Malformed JSON, invalid type or missing structural field"),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token"),
            @ApiResponse(responseCode = "403", description = "L1 or L2 MANAGE, only after READ"),
            @ApiResponse(responseCode = "404", description = "Node, tenant or anti-oracle equivalent"),
            @ApiResponse(responseCode = "409", description = "Idempotency key reused or last MANAGE"),
            @ApiResponse(responseCode = "422", description = "ACL semantics, including EVERYONE confirmation"),
            @ApiResponse(responseCode = "503", description = "ACL infrastructure unavailable")
    })
    public ResponseEntity<GrantListResponseDTO> replace(@PathVariable UUID id,
                                                        @Valid @RequestBody GrantSaveRequestDTO body) {
        return buildSuccessResponse(support.replace(ResourceType.DOCUMENT, id, body));
    }

    @PutMapping("/inheritance")
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Set document inheritance, break requires MANAGE on node and parent (P7)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Inheritance updated"),
            @ApiResponse(responseCode = "400", description = "Malformed JSON or missing inherit flag"),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token"),
            @ApiResponse(responseCode = "403", description = "L1 or L2, only after READ"),
            @ApiResponse(responseCode = "404", description = "Node, tenant or anti-oracle equivalent"),
            @ApiResponse(responseCode = "422", description = "Break without own grant")
    })
    public ResponseEntity<GrantListResponseDTO> setInheritance(@PathVariable UUID id,
                                                               @Valid @RequestBody InheritancePatchDTO body) {
        return buildSuccessResponse(support.setInheritance(ResourceType.DOCUMENT, id, body.getInherit()));
    }

    @DeleteMapping("/{grantId}")
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Delete a document grant (P8)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Grant deleted"),
            @ApiResponse(responseCode = "400", description = "Missing Idempotency-Key header"),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token"),
            @ApiResponse(responseCode = "403", description = "L1 or L2 MANAGE, only after READ"),
            @ApiResponse(responseCode = "404", description = "Grant, node or tenant not found"),
            @ApiResponse(responseCode = "409", description = "Idempotency key reused or last MANAGE"),
            @ApiResponse(responseCode = "422", description = "ACL semantics"),
            @ApiResponse(responseCode = "503", description = "ACL infrastructure unavailable")
    })
    public ResponseEntity<Void> deleteGrant(@PathVariable UUID id,
                                            @PathVariable UUID grantId,
                                            @RequestHeader(name = "Idempotency-Key", required = false)
                                            String idempotencyKey) {
        support.deleteGrant(ResourceType.DOCUMENT, id, grantId, idempotencyKey);
        return buildSuccessResponseNoContent();
    }
}
