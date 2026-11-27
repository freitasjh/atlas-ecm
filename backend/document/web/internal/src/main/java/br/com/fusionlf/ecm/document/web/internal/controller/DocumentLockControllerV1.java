package br.com.fusionlf.ecm.document.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.document.api.domain.DocumentLock;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.service.DocumentLockService;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentLockCheckoutDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentLockForceUnlockDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentLockResponseDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.VersionResponseDTO;
import br.com.fusionlf.ecm.document.web.internal.mapper.DocumentWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.beans.PropertyEditorSupport;
import java.io.InputStream;
import java.net.URI;
import java.util.UUID;

@RestController
@TenantScoped
@Validated
@RequestMapping("/internal/documents/{documentId}")
@Tag(name = "DocumentLock")
@SecurityRequirement(name = "Authorization")
public class DocumentLockControllerV1 extends AbstractController {

    private final DocumentLockService lockService;
    private final DocumentWebMapper mapper;

    public DocumentLockControllerV1(DocumentLockService lockService) {
        this.lockService = lockService;
        this.mapper = DocumentWebMapper.of();
    }

    @InitBinder
    public void bindVersionKind(WebDataBinder binder) {
        binder.registerCustomEditor(VersionKind.class, new PropertyEditorSupport() {
            @Override
            public void setAsText(String text) {
                if (text == null || text.isEmpty()) {
                    throw new IllegalArgumentException("versionKind must be MAJOR or MINOR");
                }
                setValue(VersionKind.valueOf(text));
            }
        });
    }

    @GetMapping("/lock")
    @HasPermission("DOCUMENT_READ")
    @Operation(summary = "Get the current document lock (204 when free)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lock found"),
            @ApiResponse(responseCode = "204", description = "No lock"),
            @ApiResponse(responseCode = "404", description = "Document not found")
    })
    public ResponseEntity<DocumentLockResponseDTO> getLock(@PathVariable UUID documentId) {
        DocumentLock lock = lockService.find(documentId).orElse(null);
        if (lock == null) {
            return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
        }
        return buildSuccessResponse(toResponse(lock));
    }

    @PostMapping("/check-out")
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Acquire or renew a document lock")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lock acquired or renewed"),
            @ApiResponse(responseCode = "409", description = "Active lock held by somebody else"),
            @ApiResponse(responseCode = "422", description = "Archived immutable")
    })
    public ResponseEntity<DocumentLockResponseDTO> checkOut(
            @PathVariable UUID documentId,
            @Valid @ModelAttribute DocumentLockCheckoutDTO request) {
        return buildSuccessResponse(toResponse(lockService.checkOut(documentId, request.getComment())));
    }

    @DeleteMapping("/lock")
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Discard the lock held by the current user")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Lock discarded"),
            @ApiResponse(responseCode = "403", description = "Not the holder"),
            @ApiResponse(responseCode = "404", description = "Document not found")
    })
    public ResponseEntity<Void> discard(@PathVariable UUID documentId) {
        lockService.discard(documentId);
        return buildSuccessResponseNoContent();
    }

    @PostMapping(value = "/check-in", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Create one version and release the lock atomically")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Version created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "409", description = "Lock token conflict"),
            @ApiResponse(responseCode = "415", description = "Unsupported media"),
            @ApiResponse(responseCode = "422", description = "Comment required")
    })
    public ResponseEntity<VersionResponseDTO> checkIn(
            @PathVariable UUID documentId,
            @RequestParam(value = "lockToken", required = false) UUID lockToken,
            @RequestParam(value = "comment", required = false) String comment,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "metadataJson", required = false) String metadataJson,
            @RequestParam(value = "versionKind", required = false) VersionKind versionKind) throws Exception {
        DocumentVersion created = lockService.checkIn(documentId, lockToken, comment,
                file == null ? null : file.getInputStream(),
                file == null ? null : file.getOriginalFilename(),
                file == null ? null : file.getContentType(), metadataJson, versionKind);
        VersionResponseDTO response = mapper.toResponseDTO(created);
        URI location = URI.create("/internal/documents/" + documentId + "/versions/"
                + created.getVersionNumber());
        return buildSuccessResponseCreated(response, location);
    }

    @PostMapping("/force-unlock")
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Force release a lock with MANAGE on the document")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Lock force released"),
            @ApiResponse(responseCode = "403", description = "MANAGE required"),
            @ApiResponse(responseCode = "404", description = "Document not found")
    })
    public ResponseEntity<Void> forceUnlock(
            @PathVariable UUID documentId,
            @Valid @ModelAttribute DocumentLockForceUnlockDTO request) {
        lockService.forceUnlock(documentId, request.getReason());
        return buildSuccessResponseNoContent();
    }

    private DocumentLockResponseDTO toResponse(DocumentLock lock) {
        DocumentLockResponseDTO dto = new DocumentLockResponseDTO();
        dto.setDocumentId(lock.documentId());
        dto.setCompanyId(lock.companyId());
        dto.setLockToken(lock.lockToken());
        dto.setHolderCompanyUserId(lock.holderCompanyUserId());
        dto.setBaseVersionId(lock.baseVersionId());
        dto.setComment(lock.comment());
        dto.setAcquiredAt(lock.acquiredAt());
        dto.setExpiresAt(lock.expiresAt());
        dto.setExpired(lock.isExpired());
        return dto;
    }
}
