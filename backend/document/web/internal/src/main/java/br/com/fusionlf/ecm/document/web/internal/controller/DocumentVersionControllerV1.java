package br.com.fusionlf.ecm.document.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.exception.RateLimitedException;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
import br.com.fusionlf.ecm.document.web.internal.dto.VersionResponseDTO;
import br.com.fusionlf.ecm.document.web.internal.mapper.DocumentWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.beans.PropertyEditorSupport;
import java.io.InputStream;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@TenantScoped
@RequestMapping("/internal/documents/{documentId}/versions")
@Tag(name = "DocumentVersion")
@SecurityRequirement(name = "Authorization")
public class DocumentVersionControllerV1 extends AbstractController {

    private final DocumentVersionService versionService;
    private final DocumentWebMapper mapper;

    public DocumentVersionControllerV1(DocumentVersionService versionService) {
        this.versionService = versionService;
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

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Create new document version (D7)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Version created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Document not found"),
            @ApiResponse(responseCode = "413", description = "File too large"),
            @ApiResponse(responseCode = "415", description = "Unsupported media"),
            @ApiResponse(responseCode = "406", description = "Metadata invalid"),
            @ApiResponse(responseCode = "422", description = "Archived immutable")
    })
    public ResponseEntity<VersionResponseDTO> createVersion(
            @PathVariable UUID documentId,
            @RequestParam(value = "metadataJson", required = false) String metadataJson,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "versionKind", required = false) VersionKind versionKind) throws Exception {
        if (file == null || file.isEmpty()) {
            DocumentVersion created = versionKind == null
                    ? versionService.createMetadataOnlyVersion(documentId, metadataJson)
                    : versionService.createMetadataOnlyVersion(documentId, metadataJson, versionKind);
            VersionResponseDTO response = mapper.toResponseDTO(created);
            URI location = URI.create("/internal/documents/" + documentId + "/versions/" + created.getVersionNumber());
            return buildSuccessResponseCreated(response, location);
        }        try (InputStream in = file.getInputStream()) {
            DocumentVersion created;
            if (versionKind == null) {
                created = versionService.createVersion(documentId, in,
                        file.getOriginalFilename(), file.getContentType(), metadataJson);
            } else {
                created = versionService.createVersion(documentId, in,
                        file.getOriginalFilename(), file.getContentType(), metadataJson, versionKind);
            }
            VersionResponseDTO response = mapper.toResponseDTO(created);
            URI location = URI.create("/internal/documents/" + documentId + "/versions/" + created.getVersionNumber());
            return buildSuccessResponseCreated(response, location);
        }
    }

    @GetMapping
    @HasPermission("DOCUMENT_READ")
    @Operation(summary = "List document versions desc (D8)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Versions listed"),
            @ApiResponse(responseCode = "404", description = "Document not found")
    })
    public ResponseEntity<Page<VersionResponseDTO>> list(
            @PathVariable UUID documentId,
            @PageableDefault(size = 20) Pageable pageable) {
        Pageable capped = cap(pageable);
        Page<DocumentVersion> page = versionService.listVersions(documentId, capped);
        return buildSuccessResponse(page.map(mapper::toResponseDTO));
    }

    @GetMapping("/{v}")
    @HasPermission("DOCUMENT_READ")
    @Operation(summary = "Get document version metadata (D9)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Version found"),
            @ApiResponse(responseCode = "404", description = "Version not found")
    })
    public ResponseEntity<VersionResponseDTO> find(
            @PathVariable UUID documentId,
            @PathVariable int v) {
        return buildSuccessResponse(mapper.toResponseDTO(versionService.findVersion(documentId, v)));
    }

    @PostMapping("/{v}/restore")
    @HasPermission("DOCUMENT_VERSION_RESTORE")
    @Operation(summary = "Restore version as new N+1 (D10)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Version restored"),
            @ApiResponse(responseCode = "404", description = "Version not found"),
            @ApiResponse(responseCode = "422", description = "Archived immutable")
    })
    public ResponseEntity<VersionResponseDTO> restore(
            @PathVariable UUID documentId,
            @PathVariable int v,
            @RequestParam(value = "versionKind", required = false) VersionKind versionKind) {
        DocumentVersion restored = versionKind == null
                ? versionService.restore(documentId, v)
                : versionService.restore(documentId, v, versionKind);
        VersionResponseDTO response = mapper.toResponseDTO(restored);
        URI location = URI.create("/internal/documents/" + documentId + "/versions/" + restored.getVersionNumber());
        return buildSuccessResponseCreated(response, location);
    }

    @ExceptionHandler(RateLimitedException.class)
    public ResponseEntity<Map<String, Object>> handleRateLimited(RateLimitedException ex) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", ex.getMessage());
        payload.put("status", 429);
        payload.put("errorCode", "RATE_LIMITED");
        payload.put("retryAfterSeconds", ex.getRetryAfterSeconds());
        return ResponseEntity.status(429)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(payload);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleMaxUpload(MaxUploadSizeExceededException ex) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", "FILE_TOO_LARGE: max 25MB");
        payload.put("status", 413);
        payload.put("errorCode", "FILE_TOO_LARGE");
        return ResponseEntity.status(413).body(payload);
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }
}
