package br.com.fusionlf.ecm.document.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderFilter;
import br.com.fusionlf.ecm.document.api.domain.FolderTreeNode;
import br.com.fusionlf.ecm.document.api.service.FolderService;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentSummaryDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderFilterDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderMoveDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderResponseDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderSaveDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderTreeNodeDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderUpdateDTO;
import br.com.fusionlf.ecm.document.web.internal.mapper.FolderWebMapper;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@TenantScoped
@RequestMapping("/internal/folders")
@Tag(name = "Folder")
@SecurityRequirement(name = "Authorization")
public class FolderControllerV1 extends AbstractController {

    private final FolderService folderService;
    private final FolderWebMapper mapper;

    public FolderControllerV1(FolderService folderService) {
        this.folderService = folderService;
        this.mapper = FolderWebMapper.of();
    }

    @PostMapping
    @HasPermission("FOLDER_WRITE")
    @Operation(summary = "Create folder (F1)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Folder created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Parent not found"),
            @ApiResponse(responseCode = "409", description = "Name conflict"),
            @ApiResponse(responseCode = "422", description = "Depth exceeded or tenant suspended")
    })
    public ResponseEntity<FolderResponseDTO> create(@Valid @RequestBody FolderSaveDTO dto) {
        Folder created = folderService.create(dto.getName(), dto.getParentId());
        FolderResponseDTO response = mapper.toResponseDTO(created);
        URI location = URI.create("/internal/folders/" + created.getId());
        return buildSuccessResponseCreated(response, location);
    }

    @GetMapping
    @HasPermission("FOLDER_READ")
    @Operation(summary = "Filter folders paginated (F2)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Filtered page returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden")
    })
    public ResponseEntity<Page<FolderResponseDTO>> filter(
            @Valid FolderFilterDTO filter,
            @PageableDefault(size = 20) Pageable pageable) {
        Pageable capped = cap(pageable);
        FolderFilter domainFilter = mapper.toFilter(filter);
        Page<Folder> page = folderService.filter(domainFilter, capped);
        return buildSuccessResponse(page.map(mapper::toResponseDTO));
    }

    @GetMapping("/tree")
    @HasPermission("FOLDER_READ")
    @Operation(summary = "Folder tree capped 2000 nodes (F3)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tree returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Root not found")
    })
    public ResponseEntity<List<FolderTreeNodeDTO>> tree(
            @RequestParam(value = "depth", required = false) Integer depth,
            @RequestParam(value = "rootId", required = false) UUID rootId) {
        List<FolderTreeNode> nodes = folderService.tree(depth, rootId);
        return buildSuccessResponse(nodes.stream().map(mapper::toTreeNodeDTO).toList());
    }

    @GetMapping("/{id}")
    @HasPermission("FOLDER_READ")
    @Operation(summary = "Find folder by id (F4)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Folder found"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Folder not found")
    })
    public ResponseEntity<FolderResponseDTO> findById(@PathVariable UUID id) {
        return buildSuccessResponse(mapper.toResponseDTO(folderService.findById(id)));
    }

    @PutMapping("/{id}")
    @HasPermission("FOLDER_WRITE")
    @Operation(summary = "Rename folder (F5)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Folder renamed"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Folder not found"),
            @ApiResponse(responseCode = "409", description = "Name conflict"),
            @ApiResponse(responseCode = "422", description = "Root immutable")
    })
    public ResponseEntity<FolderResponseDTO> rename(
            @PathVariable UUID id,
            @Valid @RequestBody FolderUpdateDTO dto) {
        return buildSuccessResponse(mapper.toResponseDTO(folderService.rename(id, dto.getName())));
    }

    @PostMapping("/{id}/move")
    @HasPermission("FOLDER_MOVE")
    @Operation(summary = "Move folder (F6)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Folder moved"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Folder or destination not found"),
            @ApiResponse(responseCode = "422", description = "Cyclic move or root immutable")
    })
    public ResponseEntity<FolderResponseDTO> move(
            @PathVariable UUID id,
            @Valid @RequestBody FolderMoveDTO dto) {
        return buildSuccessResponse(mapper.toResponseDTO(folderService.move(id, dto.getDestinationParentId())));
    }

    @DeleteMapping("/{id}")
    @HasPermission("FOLDER_DELETE")
    @Operation(summary = "Delete folder (F7)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Folder deleted"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Folder not found"),
            @ApiResponse(responseCode = "409", description = "Folder not empty"),
            @ApiResponse(responseCode = "422", description = "Has documents or root immutable")
    })
    public ResponseEntity<Void> delete(
            @PathVariable UUID id,
            @RequestParam(value = "force", defaultValue = "false") boolean force) {
        folderService.delete(id, force);
        return buildSuccessResponseNoContent();
    }

    @GetMapping("/{id}/children")
    @HasPermission("FOLDER_READ")
    @Operation(summary = "List folder children paginated (F8)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Children returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Folder not found")
    })
    public ResponseEntity<Page<FolderResponseDTO>> children(
            @PathVariable UUID id,
            @PageableDefault(size = 20) Pageable pageable) {
        Page<Folder> page = folderService.children(id, cap(pageable));
        return buildSuccessResponse(page.map(mapper::toResponseDTO));
    }

    @GetMapping("/{id}/breadcrumb")
    @HasPermission("FOLDER_READ")
    @Operation(summary = "Folder breadcrumb root to self (F9)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Breadcrumb returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Folder not found")
    })
    public ResponseEntity<List<FolderResponseDTO>> breadcrumb(@PathVariable UUID id) {
        List<Folder> trail = folderService.breadcrumb(id);
        return buildSuccessResponse(trail.stream().map(mapper::toResponseDTO).toList());
    }

    @GetMapping("/{id}/documents")
    @HasPermission("FOLDER_READ")
    @Operation(summary = "Documents in folder paginated (F10)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Documents returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Folder not found")
    })
    public ResponseEntity<Page<DocumentSummaryDTO>> documents(
            @PathVariable UUID id,
            @PageableDefault(size = 20) Pageable pageable) {
        Page<Document> page = folderService.documentsInFolder(id, cap(pageable));
        return buildSuccessResponse(page.map(mapper::toSummaryDTO));
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }
}
