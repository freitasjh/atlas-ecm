package br.com.fusionlf.ecm.metadata.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.commons.api.tenant.TenantScoped;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.SchemaSnapshot;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeFilter;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.exception.TypeImmutableFieldException;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeFilterDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeResponseDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeSaveDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeStatusDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeUpdateDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.FieldResponseDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.FieldSaveDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.FieldSaveGroups;
import br.com.fusionlf.ecm.metadata.web.internal.dto.SchemaSnapshotResponseDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.SetParentDTO;
import br.com.fusionlf.ecm.metadata.web.internal.mapper.DocumentTypeWebMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@TenantScoped
@RequestMapping("/internal/types")
@Tag(name = "DocumentType")
@SecurityRequirement(name = "Authorization")
public class DocumentTypeController extends AbstractController {

    private final DocumentTypeService typeService;
    private final DocumentTypeWebMapper mapper;
    private final ObjectMapper objectMapper;
    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    public DocumentTypeController(DocumentTypeService typeService) {
        this.typeService = typeService;
        this.mapper = DocumentTypeWebMapper.of();
        this.objectMapper = new ObjectMapper();
    }

    @PostMapping
    @HasPermission("TYPE_WRITE")
    @Operation(summary = "Create document type (T1)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Type created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "409", description = "Code already exists")
    })
    public ResponseEntity<DocumentTypeResponseDTO> create(@Valid @RequestBody DocumentTypeSaveDTO dto) {
        DocumentType created = typeService.create(mapper.toDomain(dto));
        DocumentTypeResponseDTO response = mapper.toResponseDTO(created);
        URI location = URI.create("/internal/types/" + created.getId());
        return buildSuccessResponseCreated(response, location);
    }

    @GetMapping("/filter")
    @HasPermission("TYPE_READ")
    @Operation(summary = "Filter document types paginated (T2)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Filtered page returned"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden")
    })
    public ResponseEntity<Page<DocumentTypeResponseDTO>> filter(
            @Valid DocumentTypeFilterDTO filter,
            @PageableDefault(size = 20) Pageable pageable) {
        Pageable capped = cap(pageable);
        DocumentTypeFilter domainFilter = mapper.toFilter(filter);
        Page<DocumentType> page = typeService.filter(domainFilter, capped);
        return buildSuccessResponse(page.map(mapper::toResponseDTO));
    }

    @GetMapping("/{id}")
    @HasPermission("TYPE_READ")
    @Operation(summary = "Find document type by id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Type found"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Type not found")
    })
    public ResponseEntity<DocumentTypeResponseDTO> findById(@PathVariable UUID id) {
        return buildSuccessResponse(mapper.toResponseDTO(typeService.findById(id)));
    }

    @PutMapping("/{id}")
    @HasPermission("TYPE_WRITE")
    @Operation(summary = "Update document type name/description/status (T3, code immutable)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Type updated"),
            @ApiResponse(responseCode = "400", description = "Validation or immutable field error"),
            @ApiResponse(responseCode = "404", description = "Type not found")
    })
    public ResponseEntity<DocumentTypeResponseDTO> update(
            @PathVariable UUID id,
            @RequestBody Map<String, Object> raw) {
        if (raw != null && raw.containsKey("code")) {
            Object code = raw.get("code");
            if (code != null && !code.toString().isBlank()) {
                throw new TypeImmutableFieldException("code is immutable");
            }
        }
        DocumentTypeUpdateDTO dto;
        try {
            dto = objectMapper.convertValue(raw, DocumentTypeUpdateDTO.class);
        } catch (IllegalArgumentException e) {
            throw new DomainException("Malformed request");
        }
        if (dto == null) {
            throw new DomainException("Malformed request");
        }
        Set<ConstraintViolation<DocumentTypeUpdateDTO>> violations = VALIDATOR.validate(dto);
        if (!violations.isEmpty()) {
            throw new DomainException(violations.stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; ")));
        }
        DocumentType updated = typeService.update(id, mapper.toDomain(dto));
        return buildSuccessResponse(mapper.toResponseDTO(updated));
    }

    @PatchMapping("/{id}/status")
    @HasPermission("TYPE_BLOCK")
    @Operation(summary = "Block/unblock document type status-only (T3 OR branch)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Status updated"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Type not found")
    })
    public ResponseEntity<DocumentTypeResponseDTO> patchStatus(
            @PathVariable UUID id,
            @Valid @RequestBody DocumentTypeStatusDTO dto) {
        DocumentType patched = typeService.patchStatus(id, dto.getStatus());
        return buildSuccessResponse(mapper.toResponseDTO(patched));
    }

    @PutMapping("/{id}/parent")
    @HasPermission("TYPE_WRITE")
    @Operation(summary = "Set parent type")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Parent updated"),
            @ApiResponse(responseCode = "404", description = "Type not found"),
            @ApiResponse(responseCode = "422", description = "Schema invalid")
    })
    public ResponseEntity<DocumentTypeResponseDTO> setParent(
            @PathVariable UUID id,
            @Valid @RequestBody SetParentDTO dto) {
        DocumentType updated = typeService.setParent(id, dto == null ? null : dto.getParentTypeId());
        return buildSuccessResponse(mapper.toResponseDTO(updated));
    }

    @GetMapping("/{id}/schema-history/{version}")
    @HasPermission("TYPE_READ")
    @Operation(summary = "Get schema snapshot by version")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Snapshot returned"),
            @ApiResponse(responseCode = "404", description = "Snapshot not found")
    })
    public ResponseEntity<SchemaSnapshotResponseDTO> schemaHistory(
            @PathVariable UUID id,
            @PathVariable int version) {
        SchemaSnapshot snapshot = typeService.findSchemaSnapshot(id, version);
        return buildSuccessResponse(mapper.toSnapshotResponseDTO(snapshot));
    }

    @DeleteMapping("/{id}")
    @HasPermission("TYPE_DELETE")
    @Operation(summary = "Delete document type (T4, 409 when in use)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Type deleted"),
            @ApiResponse(responseCode = "404", description = "Type not found"),
            @ApiResponse(responseCode = "409", description = "Type in use")
    })
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        typeService.delete(id);
        return buildSuccessResponseNoContent();
    }

    @PostMapping("/{id}/fields")
    @HasPermission("TYPE_WRITE")
    @Operation(summary = "Add metadata field definition to type")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Field added"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Type not found"),
            @ApiResponse(responseCode = "409", description = "Field key already exists"),
            @ApiResponse(responseCode = "422", description = "Schema invalid")
    })
    public ResponseEntity<FieldResponseDTO> addField(
            @PathVariable UUID id,
            @Valid @RequestBody FieldSaveDTO dto) {
        MetadataDefinition created = typeService.addField(id, mapper.toFieldDomain(dto));
        FieldResponseDTO response = mapper.toFieldResponseDTO(created);
        URI location = URI.create("/internal/types/" + id + "/fields/" + created.getKey());
        return buildSuccessResponseCreated(response, location);
    }

    /**
     * SPEC §3.6 / §4.1 E1 — a unica via de alteracao do campo. {@code @Validated(Update.class)}
     * torna obrigatorios {@code multi}, {@code searchable}, {@code ordinal} e {@code valueRules}
     * <b>antes</b> de qualquer chamada ao servico (substituicao total, {@code R-13}); o grupo
     * {@code Update} herda {@code Default}, entao {@code key}/{@code label}/{@code fieldType}
     * continuam exigidos. Nenhuma regra de negocio aqui: o servico decide imutabilidade, escopo e
     * semantica de schema.
     */
    @PutMapping("/{id}/fields/{key}")
    @HasPermission("TYPE_WRITE")
    @Operation(summary = "Update metadata field definition (mutables only)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Field updated"),
            @ApiResponse(responseCode = "400", description = "Validation error (PUT requires the 4 new fields)"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Type or field not found"),
            @ApiResponse(responseCode = "409", description = "Immutable field changed"),
            @ApiResponse(responseCode = "422", description = "Field key diverges from path or schema invalid")
    })
    public ResponseEntity<FieldResponseDTO> updateField(
            @PathVariable UUID id,
            @PathVariable String key,
            @Validated(FieldSaveGroups.Update.class) @RequestBody FieldSaveDTO dto) {
        MetadataDefinition updated = typeService.updateField(id, key, mapper.toFieldDomain(dto));
        return buildSuccessResponse(mapper.toFieldResponseDTO(updated));
    }

    @DeleteMapping("/{id}/fields/{key}")
    @HasPermission("TYPE_WRITE")
    @Operation(summary = "Remove metadata field definition from type")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Field removed"),
            @ApiResponse(responseCode = "404", description = "Type or field not found")
    })
    public ResponseEntity<Void> removeField(@PathVariable UUID id, @PathVariable String key) {
        typeService.removeField(id, key);
        return buildSuccessResponseNoContent();
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }
}
