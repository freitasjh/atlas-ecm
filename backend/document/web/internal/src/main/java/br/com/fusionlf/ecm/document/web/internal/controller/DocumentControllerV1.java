package br.com.fusionlf.ecm.document.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentFilter;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.exception.RateLimitedException;
import br.com.fusionlf.ecm.document.api.service.DocumentService;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
import br.com.fusionlf.ecm.document.impl.service.DocumentDownloadAuditService;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentFilterDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentResponseDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentUpdateDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.StatusPatchDTO;
import br.com.fusionlf.ecm.document.web.internal.mapper.DocumentWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@TenantScoped
@RequestMapping("/internal/documents")
@Tag(name = "Document")
@SecurityRequirement(name = "Authorization")
public class DocumentControllerV1 extends AbstractController {

    private final DocumentService documentService;
    private final DocumentVersionService versionService;
    private final DocumentDownloadAuditService downloadAuditService;
    private final DocumentWebMapper mapper;

    public DocumentControllerV1(DocumentService documentService,
                                DocumentVersionService versionService,
                                DocumentDownloadAuditService downloadAuditService) {
        this.documentService = documentService;
        this.versionService = versionService;
        this.downloadAuditService = downloadAuditService;
        this.mapper = DocumentWebMapper.of();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Create document with first version (D1)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Document created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "413", description = "File too large"),
            @ApiResponse(responseCode = "415", description = "Unsupported media"),
            @ApiResponse(responseCode = "406", description = "Metadata invalid"),
            @ApiResponse(responseCode = "429", description = "Rate limited")
    })
    public ResponseEntity<DocumentResponseDTO> create(
            @RequestParam("title") String title,
            @RequestParam(value = "description", required = false) String description,
            @RequestParam(value = "documentTypeId", required = false) UUID documentTypeId,
            @RequestParam(value = "parentFolderId", required = false) UUID parentFolderId,
            @RequestParam(value = "metadataJson", required = false) String metadataJson,
            @RequestParam(value = "file", required = false) MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new DomainException("File content is required");
        }
        Document doc = mapper.toDomain(title, description, documentTypeId, parentFolderId);
        try (InputStream in = file.getInputStream()) {
            Document created = documentService.create(doc, in, file.getOriginalFilename(),
                    file.getContentType(), metadataJson);
            DocumentVersion current = created.getCurrentVersionNumber() == null ? null
                    : versionService.findVersion(created.getId(), created.getCurrentVersionNumber());
            DocumentResponseDTO response = mapper.toResponseDTO(created, current);
            URI location = URI.create("/internal/documents/" + created.getId());
            return buildSuccessResponseCreated(response, location);
        }
    }

    @GetMapping("/filter")
    @HasPermission("DOCUMENT_READ")
    @Operation(summary = "Filter documents paginated (D2)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Filtered page returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden")
    })
    public ResponseEntity<Page<DocumentResponseDTO>> filter(
            @Valid DocumentFilterDTO filter,
            @PageableDefault(size = 20) Pageable pageable) {
        Pageable capped = cap(pageable);
        DocumentFilter domainFilter = mapper.toFilter(filter);
        Page<Document> page = documentService.filter(domainFilter, capped);
        return buildSuccessResponse(page.map(mapper::toResponseDTO));
    }

    @GetMapping("/{id}")
    @HasPermission("DOCUMENT_READ")
    @Operation(summary = "Find document by id (D3)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Document found"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Document not found")
    })
    public ResponseEntity<DocumentResponseDTO> findById(@PathVariable UUID id) {
        Document doc = documentService.findById(id);
        DocumentVersion current = null;
        if (doc.getCurrentVersionNumber() != null) {
            try {
                current = versionService.findVersion(id, doc.getCurrentVersionNumber());
            } catch (br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException e) {
                current = null;
            }
        }
        return buildSuccessResponse(mapper.toResponseDTO(doc, current));
    }

    @PutMapping("/{id}")
    @HasPermission("DOCUMENT_WRITE")
    @Operation(summary = "Update document metadata (D4, bytes immutable)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Document updated"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Document not found"),
            @ApiResponse(responseCode = "422", description = "Archived immutable")
    })
    public ResponseEntity<DocumentResponseDTO> update(
            @PathVariable UUID id,
            @Valid @RequestBody DocumentUpdateDTO dto) {
        Document updated = documentService.update(id, mapper.toDomain(dto));
        return buildSuccessResponse(mapper.toResponseDTO(updated));
    }

    @DeleteMapping("/{id}")
    @HasPermission("DOCUMENT_DELETE")
    @Operation(summary = "Soft-delete document (D5)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Document deleted"),
            @ApiResponse(responseCode = "404", description = "Document not found"),
            @ApiResponse(responseCode = "409", description = "Not draft without force")
    })
    public ResponseEntity<Void> delete(
            @PathVariable UUID id,
            @RequestParam(value = "force", defaultValue = "false") boolean force) {
        documentService.delete(id, force);
        return buildSuccessResponseNoContent();
    }

    @PatchMapping("/{id}/status")
    @HasPermission("DOCUMENT_PUBLISH")
    @Operation(summary = "Transition document status (D6)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Status changed"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Document not found"),
            @ApiResponse(responseCode = "422", description = "Illegal transition")
    })
    public ResponseEntity<DocumentResponseDTO> changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody StatusPatchDTO dto) {
        Document changed = documentService.changeStatus(id, dto.getTo());
        return buildSuccessResponse(mapper.toResponseDTO(changed));
    }

    @GetMapping("/{id}/content")
    @HasPermission("DOCUMENT_READ")
    @Operation(summary = "Download document bytes (D11, ETag/304)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Bytes returned"),
            @ApiResponse(responseCode = "304", description = "Not modified"),
            @ApiResponse(responseCode = "404", description = "Document or version not found")
    })
    public ResponseEntity<InputStreamResource> download(
            @PathVariable UUID id,
            @RequestParam(value = "version", required = false) Integer version,
            @RequestParam(value = "ifNoneMatch", required = false) String ifNoneMatch,
            @org.springframework.web.bind.annotation.RequestHeader(value = "If-None-Match", required = false) String ifNoneMatchHeader) {
        DocumentVersion meta = resolveVersionMeta(id, version);
        String hash = meta.getContentHash() == null ? "" : meta.getContentHash();
        String etag = "\"" + hash + "\"";
        String candidate = ifNoneMatchHeader != null ? ifNoneMatchHeader : ifNoneMatch;
        if (candidate != null && (candidate.equals(etag) || candidate.equals(meta.getContentHash()))) {
            return ResponseEntity.status(304)
                    .header(HttpHeaders.ETAG, etag)
                    .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                    .build();
        }
        InputStream stream = versionService.openContent(id, version);
        // COV-008 (ADR-002 section 3.4): the proof of a 200 is written in its own short
        // write transaction AFTER the content opened and BEFORE the stream is handed to
        // the response -- no byte is delivered before the audit COMMIT. On recorder
        // failure the opened stream is closed and the 503 propagates with zero bytes of
        // content; the narrative error body of the GlobalExceptionHandler is not content.
        try {
            downloadAuditService.recordDownload(id, meta.getVersionNumber());
        } catch (RuntimeException auditFailure) {
            closeQuietly(stream);
            throw auditFailure;
        }
        String filename = "doc-v" + meta.getVersionNumber() + extensionFor(meta.getMimeType());
        String sanitized = sanitizeFilename(filename);
        String disposition = "attachment; filename=\"" + sanitized + "\"; filename*=UTF-8''"
                + URLEncoder.encode(sanitized, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .header(HttpHeaders.ETAG, etag)
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .contentType(MediaType.parseMediaType("application/octet-stream"))
                .body(new InputStreamResource(stream));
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

    private DocumentVersion resolveVersionMeta(UUID id, Integer version) {
        if (version != null) {
            return versionService.findVersion(id, version);
        }
        Document doc = documentService.findById(id);
        if (doc.getCurrentVersionNumber() == null) {
            throw new br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException("Document has no content yet");
        }
        return versionService.findVersion(id, doc.getCurrentVersionNumber());
    }

    static String sanitizeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "document.bin";
        }
        String base = filename.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        String ascii = Normalizer.normalize(base, Normalizer.Form.NFKD).replaceAll("[^\\x20-\\x7E]", "_");
        ascii = ascii.replaceAll("[\";]", "_").trim();
        return ascii.isEmpty() ? "document.bin" : ascii;
    }

    private String extensionFor(String mimeType) {
        if (mimeType == null) {
            return ".bin";
        }
        return switch (mimeType.toLowerCase()) {
            case "application/pdf" -> ".pdf";
            case "image/png" -> ".png";
            case "image/jpeg" -> ".jpg";
            case "text/plain" -> ".txt";
            case "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> ".docx";
            default -> ".bin";
        };
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }

    private static void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException ignored) {
            // The 503 is already decided; a close failure must not mask it.
        }
    }
}
