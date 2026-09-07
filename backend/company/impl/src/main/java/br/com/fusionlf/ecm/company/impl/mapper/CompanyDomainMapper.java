package br.com.fusionlf.ecm.company.impl.mapper;

import br.com.fusionlf.ecm.company.api.converter.AddressConverter;
import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;
import br.com.fusionlf.ecm.commons.api.vo.Address;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.commons.api.vo.Phone;
import br.com.fusionlf.ecm.company.api.domain.Company;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

public class CompanyDomainMapper {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private static final String DEFAULT_TIMEZONE = "America/Sao_Paulo";
    private static final String DEFAULT_LOCALE = "pt_BR";
    private static final String EMPTY_JSON_OBJECT = "{}";

    private CompanyDomainMapper() {
    }

    public static CompanyDomainMapper getInstance() {
        return new CompanyDomainMapper();
    }

    public CompanyEntity toEntity(Company company) {
        if (company == null) {
            return null;
        }
        CompanyEntity entity = new CompanyEntity();
        entity.setId(company.getId());

        entity.setLegalName(company.getLegalName());
        entity.setTradeName(company.getTradeName());

        if (company.getDocument() != null) {
            entity.setDocument(company.getDocument().value());
        } else {
            entity.setDocument(null);
        }

        entity.setSlug(company.getSlug());
        entity.setStatus(company.getStatus());
        entity.setType(company.getType());
        entity.setTaxRegime(company.getTaxRegime());
        entity.setPlan(company.getPlan());

        if (company.getMainEmail() != null) {
            entity.setMainEmail(company.getMainEmail().value());
        } else {
            entity.setMainEmail(null);
        }

        if (company.getPhone() != null) {
            entity.setPhone(company.getPhone().value());
        } else {
            entity.setPhone(null);
        }

        if (company.getCellPhone() != null) {
            entity.setCellPhone(company.getCellPhone().value());
        } else {
            entity.setCellPhone(null);
        }

        if (company.getAddress() != null) {
            entity.setAddressJson(AddressConverter.toJson(company.getAddress()));
        } else {
            entity.setAddressJson(EMPTY_JSON_OBJECT);
        }

        entity.setWebsite(company.getWebsite());
        entity.setDescription(company.getDescription());
        entity.setIndustry(company.getIndustry());
        entity.setTimezone(company.getTimezone() == null || company.getTimezone().isBlank()
                ? DEFAULT_TIMEZONE : company.getTimezone().trim());
        entity.setLocale(company.getLocale() == null || company.getLocale().isBlank()
                ? DEFAULT_LOCALE : company.getLocale().trim());
        entity.setMaxUsers(company.getMaxUsers());
        entity.setMaxDocuments(company.getMaxDocuments());

        if (company.getStorageQuotaBytes() != null) {
            entity.setStorageQuotaBytes(company.getStorageQuotaBytes());
        } else if (company.getMaxStorageBytes() != null) {
            entity.setStorageQuotaBytes(company.getMaxStorageBytes());
        } else {
            entity.setStorageQuotaBytes(null);
        }

        entity.setLogoStorageId(company.getLogoStorageId());

        if (company.getSettings() != null) {
            try {
                entity.setSettings(OBJECT_MAPPER.writeValueAsString(company.getSettings()));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Failed to serialize settings to JSON", e);
            }
        } else {
            entity.setSettings(EMPTY_JSON_OBJECT);
        }

        entity.setStateRegistration(company.getStateRegistration());
        entity.setMunicipalRegistration(company.getMunicipalRegistration());

        entity.setCreatedAt(company.getCreatedAt());
        entity.setUpdatedAt(company.getUpdatedAt());
        entity.setCreatedBy(company.getCreatedBy());

        return entity;
    }

    public Company toDomain(CompanyEntity entity) {
        if (entity == null) {
            return null;
        }
        Company company = new Company();
        company.setId(entity.getId());

        company.setLegalName(entity.getLegalName());
        company.setTradeName(entity.getTradeName());

        if (entity.getDocument() != null && !entity.getDocument().isBlank()) {
            try {
                company.setDocument(Document.of(entity.getDocument()));
            } catch (Exception e) {
                company.setDocument(null);
            }
        }

        company.setSlug(entity.getSlug());
        company.setStatus(entity.getStatus());
        company.setType(entity.getType());
        company.setTaxRegime(entity.getTaxRegime());
        company.setPlan(entity.getPlan());

        if (entity.getMainEmail() != null && !entity.getMainEmail().isBlank()) {
            try {
                company.setMainEmail(Email.of(entity.getMainEmail()));
            } catch (Exception e) {
                company.setMainEmail(null);
            }
        }

        if (entity.getPhone() != null && !entity.getPhone().isBlank()) {
            try {
                company.setPhone(Phone.of(entity.getPhone()));
            } catch (Exception e) {
                company.setPhone(null);
            }
        }

        if (entity.getCellPhone() != null && !entity.getCellPhone().isBlank()) {
            try {
                company.setCellPhone(Phone.of(entity.getCellPhone()));
            } catch (Exception e) {
                company.setCellPhone(null);
            }
        }

        if (entity.getAddressJson() != null && !entity.getAddressJson().isBlank()) {
            try {
                Address address = AddressConverter.fromJson(entity.getAddressJson());
                company.setAddress(address);
            } catch (Exception e) {
                company.setAddress(null);
            }
        }

        company.setWebsite(entity.getWebsite());
        company.setDescription(entity.getDescription());
        company.setIndustry(entity.getIndustry());
        company.setTimezone(entity.getTimezone());
        company.setLocale(entity.getLocale());
        company.setMaxUsers(entity.getMaxUsers());
        company.setMaxDocuments(entity.getMaxDocuments());
        company.setStorageQuotaBytes(entity.getStorageQuotaBytes());
        company.setMaxStorageBytes(entity.getStorageQuotaBytes());
        company.setLogoStorageId(entity.getLogoStorageId());

        if (entity.getSettings() != null && !entity.getSettings().isBlank()) {
            try {
                Map<String, Object> settings = OBJECT_MAPPER.readValue(entity.getSettings(), MAP_TYPE);
                company.setSettings(settings);
            } catch (JsonProcessingException e) {
                company.setSettings(new HashMap<>());
            }
        } else {
            company.setSettings(null);
        }

        company.setStateRegistration(entity.getStateRegistration());
        company.setMunicipalRegistration(entity.getMunicipalRegistration());
        company.setCreatedAt(entity.getCreatedAt());
        company.setUpdatedAt(entity.getUpdatedAt());
        company.setCreatedBy(entity.getCreatedBy());

        return company;
    }

    public List<Company> toIterableDomain(Iterable<CompanyEntity> companyEntityList) {
        if (companyEntityList == null) {
            return new ArrayList<>();
        }
        return StreamSupport.stream(companyEntityList.spliterator(), false).map(this::toDomain).toList();
    }

    public List<Company> toListDomain(List<CompanyEntity> companyEntityList) {
        if (companyEntityList == null) {
            return new ArrayList<>();
        }
        return companyEntityList.stream().map(this::toDomain).toList();
    }
}
