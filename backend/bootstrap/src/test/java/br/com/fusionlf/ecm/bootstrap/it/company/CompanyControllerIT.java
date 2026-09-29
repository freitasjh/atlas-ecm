package br.com.fusionlf.ecm.bootstrap.it.company;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyPlan;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.domain.TaxRegime;
import br.com.fusionlf.ecm.company.api.exception.CompanyAccessDeniedException;
import br.com.fusionlf.ecm.company.api.exception.CompanyAlreadyExistsException;
import br.com.fusionlf.ecm.company.api.exception.CompanyImmutableFieldException;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.company.web.internal.dto.AddressDTO;
import br.com.fusionlf.ecm.company.web.internal.dto.CompanySaveDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (BE-12): real context + filter chain.
 * The previous explicit Bean Validation post-processor is now provided by the
 * running application, so the {@code @Pattern} on the slug path variable is
 * actually enforced (the old standalone stub could not trigger it).
 */
class CompanyControllerIT extends AbstractIT {

    @MockitoBean
    private CompanyService companyService;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .disable(com.fasterxml.jackson.databind.SerializationFeature.FAIL_ON_EMPTY_BEANS);
    }

    private CompanySaveDTO validSaveDTO() {
        CompanySaveDTO dto = new CompanySaveDTO();
        dto.setLegalName("Acme Corporation Ltda");
        dto.setTradeName("Acme Corp");
        dto.setDocument("52998224725");
        dto.setSlug("acme-corp");
        dto.setStatus(CompanyStatus.ACTIVE);
        dto.setType(CompanyType.LEGAL_ENTITY);
        dto.setTaxRegime(TaxRegime.SIMPLES);
        dto.setPlan(CompanyPlan.FREE);
        dto.setMainEmail("contact@acme.example.com");
        dto.setPhone("+5511999999999");
        dto.setWebsite("https://acme.example.com");
        dto.setDescription("Test company");
        dto.setIndustry("TECH");
        dto.setTimezone("America/Sao_Paulo");
        dto.setLocale("pt_BR");
        dto.setMaxUsers(10);
        dto.setMaxDocuments(100);
        dto.setStorageQuotaBytes(1073741824L);
        AddressDTO addr = new AddressDTO();
        addr.setStreet("Rua Teste");
        addr.setNumber("123");
        addr.setNeighborhood("Centro");
        addr.setCity("Sao Paulo");
        addr.setState("SP");
        addr.setZipCode("01310-100");
        addr.setCountry("BR");
        dto.setAddress(addr);
        return dto;
    }

    private Company fakeDomain(UUID id) {
        Company c = new Company();
        c.setId(id);
        c.setLegalName("Acme Corporation Ltda");
        c.setTradeName("Acme Corp");
        c.setSlug("acme-corp");
        c.setStatus(CompanyStatus.ACTIVE);
        c.setType(CompanyType.LEGAL_ENTITY);
        c.setWebsite("https://acme.example.com");
        c.setDescription("Test company");
        c.setIndustry("TECH");
        c.setTimezone("America/Sao_Paulo");
        c.setLocale("pt_BR");
        c.setMaxUsers(10);
        c.setMaxDocuments(100);
        c.setStorageQuotaBytes(1073741824L);
        try {
            c.setDocument(br.com.fusionlf.ecm.commons.api.vo.Document.of("52998224725"));
            c.setMainEmail(br.com.fusionlf.ecm.commons.api.vo.Email.of("contact@acme.example.com"));
        } catch (Exception ignored) {
        }
        try {
            c.setAddress(br.com.fusionlf.ecm.commons.api.vo.Address.of("Rua Teste", "123", null, "Centro", "Sao Paulo", "SP", "01310-100"));
        } catch (Exception ignored) {
        }
        return c;
    }

    @Test
    @DisplayName("POST /internal/companies -> 201 created")
    void whenCreate_thenReturn201() throws Exception {
        CompanySaveDTO dto = validSaveDTO();
        UUID id = UUID.randomUUID();
        Company domain = fakeDomain(id);
        doReturn(domain).when(companyService).create(any(Company.class));

        mockMvc.perform(post("/internal/companies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto))
                        .header("X-Company-Id", id.toString()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.slug").value("acme-corp"));
    }

    @Test
    void whenCreate_thenReturn409_slugDuplicated() throws Exception {
        CompanySaveDTO dto = validSaveDTO();
        doThrow(new CompanyAlreadyExistsException("Company with slug already exists: acme-corp"))
                .when(companyService).create(any(Company.class));

        mockMvc.perform(post("/internal/companies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isConflict());
    }

    @Test
    void whenCreate_thenReturn409_documentDuplicated() throws Exception {
        CompanySaveDTO dto = validSaveDTO();
        doThrow(new CompanyAlreadyExistsException("Company with document already exists: 52998224725"))
                .when(companyService).create(any(Company.class));

        mockMvc.perform(post("/internal/companies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isConflict());
    }

    @Test
    void whenCreate_thenReturn400_websiteWithoutHttps() throws Exception {
        CompanySaveDTO dto = validSaveDTO();
        dto.setWebsite("http://acme.example.com");

        mockMvc.perform(post("/internal/companies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void whenCreate_thenReturn400_legalNameBlank() throws Exception {
        CompanySaveDTO dto = validSaveDTO();
        dto.setLegalName("");

        mockMvc.perform(post("/internal/companies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void whenCreate_thenReturn400_addressCityNull() throws Exception {
        CompanySaveDTO dto = validSaveDTO();
        dto.getAddress().setCity("");

        mockMvc.perform(post("/internal/companies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void whenCreate_thenReturn400_slugInvalidPattern() throws Exception {
        CompanySaveDTO dto = validSaveDTO();
        dto.setSlug("INVALID_SLUG");

        mockMvc.perform(post("/internal/companies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void whenFindById_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        Company domain = fakeDomain(id);
        doReturn(domain).when(companyService).findById(eq(id));

        mockMvc.perform(get("/internal/companies/{id}", id)
                        .header("X-Company-Id", id.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    void whenFindById_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Company not found: " + id))
                .when(companyService).findById(eq(id));

        mockMvc.perform(get("/internal/companies/{id}", id))
                .andExpect(status().isNotFound());
    }

    @Test
    void whenFindById_thenReturn403_crossTenant() throws Exception {
        UUID id = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        doThrow(new CompanyAccessDeniedException("Access denied to company: " + id))
                .when(companyService).findById(eq(id));

        mockMvc.perform(get("/internal/companies/{id}", id)
                        .header("X-Company-Id", other.toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void whenFindBySlug_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        Company domain = fakeDomain(id);
        doReturn(domain).when(companyService).findBySlug(eq("acme-corp"));

        mockMvc.perform(get("/internal/companies/by-slug/{slug}", "acme-corp"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("acme-corp"));
    }

    @Test
    void whenFindBySlug_thenReturn404() throws Exception {
        doThrow(new ObjectNotFoundException("Company not found by slug: unknown"))
                .when(companyService).findBySlug(eq("unknown"));

        mockMvc.perform(get("/internal/companies/by-slug/{slug}", "unknown"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /internal/companies/by-slug/{slug} invalid pattern -> 400 (enforced by full context)")
    void whenFindBySlug_thenReturn400_invalidPattern() throws Exception {
        mockMvc.perform(get("/internal/companies/by-slug/{slug}", "INVALID"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void whenUpdate_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        CompanySaveDTO dto = validSaveDTO();
        Company domain = fakeDomain(id);
        doReturn(domain).when(companyService).update(any(Company.class));

        mockMvc.perform(put("/internal/companies/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto))
                        .header("X-Company-Id", id.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    void whenUpdate_thenReturn400_slugImmutable() throws Exception {
        UUID id = UUID.randomUUID();
        CompanySaveDTO dto = validSaveDTO();
        dto.setSlug("different-slug");
        doThrow(new CompanyImmutableFieldException("Slug is immutable"))
                .when(companyService).update(any(Company.class));

        mockMvc.perform(put("/internal/companies/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void whenUpdate_thenReturn403_crossTenant() throws Exception {
        UUID id = UUID.randomUUID();
        CompanySaveDTO dto = validSaveDTO();
        doThrow(new CompanyAccessDeniedException("Access denied to company: " + id))
                .when(companyService).update(any(Company.class));

        mockMvc.perform(put("/internal/companies/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto))
                        .header("X-Company-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void whenPatchStatus_thenReturn200_suspend() throws Exception {
        UUID id = UUID.randomUUID();
        Company domain = fakeDomain(id);
        domain.setStatus(CompanyStatus.SUSPENDED);
        doReturn(domain).when(companyService).patchStatus(eq(id), eq(CompanyStatus.SUSPENDED), any());

        String body = "{\"status\":\"SUSPENDED\",\"reason\":\"policy violation\"}";

        mockMvc.perform(patch("/internal/companies/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header("Authorization", bearer("PLATFORM_ADMIN"))
                        .header("X-Company-Id", id.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
    }

    @Test
    void whenPatchStatus_thenReturn403_crossTenant() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new CompanyAccessDeniedException("Access denied to company: " + id))
                .when(companyService).patchStatus(eq(id), any(), any());

        String body = "{\"status\":\"SUSPENDED\",\"reason\":\"x\"}";

        mockMvc.perform(patch("/internal/companies/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header("X-Company-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void whenFilter_thenReturn200_paginated() throws Exception {
        UUID id = UUID.randomUUID();
        Company domain = fakeDomain(id);
        Page<Company> page = new PageImpl<>(List.of(domain));
        doReturn(page).when(companyService).findAll(any(br.com.fusionlf.ecm.company.api.domain.CompanyFilter.class), any(Pageable.class));

        mockMvc.perform(get("/internal/companies/filter")
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()));
    }

    @Test
    void whenFilter_thenReturn200_withFilters() throws Exception {
        Page<Company> page = new PageImpl<>(List.of());
        doReturn(page).when(companyService).findAll(any(br.com.fusionlf.ecm.company.api.domain.CompanyFilter.class), any(Pageable.class));

        mockMvc.perform(get("/internal/companies/filter")
                        .param("name", "Acme")
                        .param("city", "Sao Paulo")
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk());
    }

    @Test
    void whenFilter_thenReturn200_sizeOver100Capped() throws Exception {
        UUID id = UUID.randomUUID();
        Company domain = fakeDomain(id);
        Page<Company> page = new PageImpl<>(List.of(domain));
        org.mockito.ArgumentCaptor<Pageable> pageableCaptor = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        doReturn(page).when(companyService).findAll(any(br.com.fusionlf.ecm.company.api.domain.CompanyFilter.class), pageableCaptor.capture());

        mockMvc.perform(get("/internal/companies/filter")
                        .param("page", "0")
                        .param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        org.junit.jupiter.api.Assertions.assertTrue(pageableCaptor.getValue().getPageSize() <= 100);
    }

    @Test
    void whenFilter_thenExcludeInternalByDefault() throws Exception {
        Page<Company> page = new PageImpl<>(List.of());
        org.mockito.ArgumentCaptor<br.com.fusionlf.ecm.company.api.domain.CompanyFilter> filterCaptor =
                org.mockito.ArgumentCaptor.forClass(br.com.fusionlf.ecm.company.api.domain.CompanyFilter.class);
        doReturn(page).when(companyService).findAll(filterCaptor.capture(), any(Pageable.class));

        mockMvc.perform(get("/internal/companies/filter")
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk());

        org.junit.jupiter.api.Assertions.assertFalse(filterCaptor.getValue().isIncludeInternal());
    }

    @Test
    void whenFilter_withIncludeInternal_thenForwardFlag() throws Exception {
        Page<Company> page = new PageImpl<>(List.of());
        org.mockito.ArgumentCaptor<br.com.fusionlf.ecm.company.api.domain.CompanyFilter> filterCaptor =
                org.mockito.ArgumentCaptor.forClass(br.com.fusionlf.ecm.company.api.domain.CompanyFilter.class);
        doReturn(page).when(companyService).findAll(filterCaptor.capture(), any(Pageable.class));

        mockMvc.perform(get("/internal/companies/filter")
                        .param("includeInternal", "true")
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk());

        org.junit.jupiter.api.Assertions.assertTrue(filterCaptor.getValue().isIncludeInternal());
    }

    @Test
    void whenPatchStatus_thenReturn404_notFound() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Company not found: " + id))
                .when(companyService).patchStatus(eq(id), any(), any());

        String body = "{\"status\":\"SUSPENDED\"}";

        mockMvc.perform(patch("/internal/companies/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header("Authorization", bearer("PLATFORM_ADMIN")))
                .andExpect(status().isNotFound());
    }
}
