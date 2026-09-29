package br.com.fusionlf.ecm.company.web.internal.controller;

import br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission;
import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyFilter;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.company.web.internal.dto.CompanyFilterDTO;
import br.com.fusionlf.ecm.company.web.internal.dto.CompanyResponseDTO;
import br.com.fusionlf.ecm.company.web.internal.dto.CompanySaveDTO;
import br.com.fusionlf.ecm.company.web.internal.dto.StatusPatchDTO;
import br.com.fusionlf.ecm.company.web.internal.mapper.CompanyWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/internal/companies")
@Tag(name = "Company")
@SecurityRequirement(name = "Authorization")
@Validated
public class CompanyController extends AbstractController {

    private final CompanyService companyService;
    private final CompanyWebMapper mapper;

    public CompanyController(CompanyService companyService) {
        this.companyService = companyService;
        this.mapper = CompanyWebMapper.of();
    }

    @PostMapping
    @HasPermission("COMPANY_WRITE")
    @Operation(summary = "Create company", description = "Creates a new company with rich registration")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Company created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden")
    })
    public ResponseEntity<CompanyResponseDTO> create(@Valid @RequestBody CompanySaveDTO dto) {
        Company domain = mapper.toDomain(dto);
        Company created = companyService.create(domain);
        CompanyResponseDTO response = mapper.toResponseDTO(created);
        URI location = URI.create("/internal/companies/" + created.getId());
        return buildSuccessResponseCreated(response, location);
    }

    @GetMapping("/{id}")
    @HasPermission("COMPANY_READ")
    @Operation(summary = "Find company by id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Company found"),
            @ApiResponse(responseCode = "404", description = "Company not found"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "401", description = "Unauthorized")
    })
    public ResponseEntity<CompanyResponseDTO> findById(@PathVariable UUID id) {
        Company company = companyService.findById(id);
        return buildSuccessResponse(mapper.toResponseDTO(company));
    }

    @GetMapping("/by-slug/{slug}")
    @HasPermission("COMPANY_READ")
    @Operation(summary = "Find company by slug")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Company found"),
            @ApiResponse(responseCode = "404", description = "Company not found")
    })
    public ResponseEntity<CompanyResponseDTO> findBySlug(
            @PathVariable
            @Pattern(regexp = "^[a-z0-9-]{3,64}$", message = "slug must match ^[a-z0-9-]{3,64}$")
            String slug) {
        Company company = companyService.findBySlug(slug);
        return buildSuccessResponse(mapper.toResponseDTO(company));
    }

    @PutMapping("/{id}")
    @HasPermission("COMPANY_WRITE")
    @Operation(summary = "Update company")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Company updated"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Company not found")
    })
    public ResponseEntity<CompanyResponseDTO> update(
            @PathVariable UUID id,
            @Valid @RequestBody CompanySaveDTO dto) {
        Company domain = mapper.toDomain(dto);
        domain.setId(id);
        Company updated = companyService.update(domain);
        return buildSuccessResponse(mapper.toResponseDTO(updated));
    }

    @PatchMapping("/{id}/status")
    @HasPermission("COMPANY_SUSPEND")
    @Operation(summary = "Patch company status")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Status updated"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Company not found")
    })
    public ResponseEntity<CompanyResponseDTO> patchStatus(
            @PathVariable UUID id,
            @Valid @RequestBody StatusPatchDTO dto) {
        Company patched = companyService.patchStatus(id, dto.getStatus(), dto.getReason());
        return buildSuccessResponse(mapper.toResponseDTO(patched));
    }

    @GetMapping("/filter")
    @HasPermission("COMPANY_READ")
    @Operation(summary = "Filter companies", description = "Paginated filter with distinct")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Filtered page returned")
    })
    public ResponseEntity<Page<CompanyResponseDTO>> filter(
            @Valid CompanyFilterDTO filter,
            @RequestParam(name = "includeInternal", required = false, defaultValue = "false") boolean includeInternal,
            @PageableDefault(size = 20) Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        Pageable capped = PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
        CompanyFilter domainFilter = mapper.toFilter(filter);
        domainFilter.setIncludeInternal(filter.isIncludeInternal() || includeInternal);
        Page<Company> page = companyService.findAll(domainFilter, capped);
        Page<CompanyResponseDTO> dtoPage = page.map(mapper::toResponseDTO);
        return buildSuccessResponse(dtoPage);
    }
}
