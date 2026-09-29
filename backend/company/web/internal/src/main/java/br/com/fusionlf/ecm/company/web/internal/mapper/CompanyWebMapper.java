package br.com.fusionlf.ecm.company.web.internal.mapper;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.vo.Address;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.commons.api.vo.Phone;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyFilter;
import br.com.fusionlf.ecm.company.api.util.SlugUtils;
import br.com.fusionlf.ecm.company.web.internal.dto.AddressDTO;
import br.com.fusionlf.ecm.company.web.internal.dto.CompanyFilterDTO;
import br.com.fusionlf.ecm.company.web.internal.dto.CompanyPublicResponseDTO;
import br.com.fusionlf.ecm.company.web.internal.dto.CompanyResponseDTO;
import br.com.fusionlf.ecm.company.web.internal.dto.CompanySaveDTO;

public final class CompanyWebMapper {

    private CompanyWebMapper() {
    }

    public static CompanyWebMapper of() {
        return new CompanyWebMapper();
    }

    public Company toDomain(CompanySaveDTO dto) {
        if (dto == null) {
            return null;
        }
        try {
            Company company = new Company();
            company.setId(dto.getId());
            company.setLegalName(dto.getLegalName());
            company.setTradeName(dto.getTradeName());

            if (dto.getDocument() != null && !dto.getDocument().isBlank()) {
                company.setDocument(Document.of(dto.getDocument()));
            }

            String slug = dto.getSlug();
            if (slug == null || slug.isBlank()) {
                if (dto.getTradeName() != null && !dto.getTradeName().isBlank()) {
                    try {
                        slug = SlugUtils.slugify(dto.getTradeName());
                    } catch (IllegalArgumentException e) {
                        throw new DomainException(e.getMessage(), e);
                    }
                }
            } else {
                slug = slug.trim().toLowerCase();
            }
            company.setSlug(slug);

            company.setStatus(dto.getStatus());
            company.setType(dto.getType());
            company.setTaxRegime(dto.getTaxRegime());
            company.setPlan(dto.getPlan());

            if (dto.getMainEmail() != null && !dto.getMainEmail().isBlank()) {
                company.setMainEmail(Email.of(dto.getMainEmail()));
            }

            if (dto.getPhone() != null && !dto.getPhone().isBlank()) {
                try {
                    company.setPhone(Phone.of(dto.getPhone()));
                } catch (DomainException e) {
                    throw new DomainException("phone: " + e.getMessage(), e);
                }
            }

            if (dto.getCellPhone() != null && !dto.getCellPhone().isBlank()) {
                try {
                    company.setCellPhone(Phone.of(dto.getCellPhone()));
                } catch (DomainException e) {
                    throw new DomainException("cellPhone: " + e.getMessage(), e);
                }
            }

            if (dto.getAddress() != null) {
                AddressDTO ad = dto.getAddress();
                if (ad.getStreet() != null || ad.getCity() != null || ad.getState() != null || ad.getZipCode() != null) {
                    String street = ad.getStreet();
                    String city = ad.getCity();
                    String state = ad.getState();
                    String zipCode = ad.getZipCode();
                    if (street != null && city != null && state != null && zipCode != null
                            && !street.isBlank() && !city.isBlank() && !state.isBlank() && !zipCode.isBlank()) {
                        company.setAddress(Address.of(
                                ad.getStreet(),
                                ad.getNumber(),
                                ad.getComplement(),
                                ad.getNeighborhood(),
                                ad.getCity(),
                                ad.getState(),
                                ad.getZipCode()
                        ));
                    }
                }
            }

            company.setWebsite(dto.getWebsite());
            company.setDescription(dto.getDescription());
            company.setIndustry(dto.getIndustry());
            company.setTimezone(dto.getTimezone());
            company.setLocale(dto.getLocale());
            company.setMaxUsers(dto.getMaxUsers());
            company.setMaxDocuments(dto.getMaxDocuments());
            company.setMaxStorageBytes(dto.getMaxStorageBytes());
            company.setStorageQuotaBytes(dto.getStorageQuotaBytes());
            company.setLogoStorageId(dto.getLogoStorageId());
            company.setSettings(dto.getSettings());
            company.setStateRegistration(dto.getStateRegistration());
            company.setMunicipalRegistration(dto.getMunicipalRegistration());

            return company;
        } catch (DomainException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException(e.getMessage(), e);
        }
    }

    public CompanyResponseDTO toResponseDTO(Company company) {
        if (company == null) {
            return null;
        }
        CompanyResponseDTO dto = new CompanyResponseDTO();
        dto.setId(company.getId());
        dto.setLegalName(company.getLegalName());
        dto.setTradeName(company.getTradeName());
        if (company.getDocument() != null) {
            try {
                dto.setDocument(company.getDocument().formatted());
            } catch (Exception e) {
                dto.setDocument(company.getDocument().value());
            }
        }
        dto.setSlug(company.getSlug());
        dto.setStatus(company.getStatus());
        dto.setType(company.getType());
        dto.setTaxRegime(company.getTaxRegime());
        dto.setPlan(company.getPlan());
        if (company.getMainEmail() != null) {
            dto.setMainEmail(company.getMainEmail().value());
        }
        if (company.getPhone() != null) {
            dto.setPhone(company.getPhone().value());
        }
        if (company.getCellPhone() != null) {
            dto.setCellPhone(company.getCellPhone().value());
        }
        if (company.getAddress() != null) {
            Address addr = company.getAddress();
            AddressDTO ad = new AddressDTO();
            ad.setStreet(addr.street());
            ad.setNumber(addr.number());
            ad.setComplement(addr.complement());
            ad.setNeighborhood(addr.neighborhood());
            ad.setCity(addr.city());
            ad.setState(addr.state());
            ad.setZipCode(addr.zipCode());
            dto.setAddress(ad);
        }
        dto.setWebsite(company.getWebsite());
        dto.setDescription(company.getDescription());
        dto.setIndustry(company.getIndustry());
        dto.setTimezone(company.getTimezone());
        dto.setLocale(company.getLocale());
        dto.setMaxUsers(company.getMaxUsers());
        dto.setMaxDocuments(company.getMaxDocuments());
        dto.setStorageQuotaBytes(company.getStorageQuotaBytes());
        dto.setLogoStorageId(company.getLogoStorageId());
        dto.setSettings(company.getSettings());
        dto.setStateRegistration(company.getStateRegistration());
        dto.setMunicipalRegistration(company.getMunicipalRegistration());
        dto.setCreatedAt(company.getCreatedAt());
        dto.setUpdatedAt(company.getUpdatedAt());
        dto.setCreatedBy(company.getCreatedBy());
        return dto;
    }

    public CompanyPublicResponseDTO toPublicResponseDTO(Company company) {
        if (company == null) {
            return null;
        }
        CompanyPublicResponseDTO dto = new CompanyPublicResponseDTO();
        dto.setId(company.getId());
        dto.setTradeName(company.getTradeName());
        dto.setSlug(company.getSlug());
        dto.setWebsite(company.getWebsite());
        dto.setIndustry(company.getIndustry());
        if (company.getAddress() != null) {
            dto.setCity(company.getAddress().city());
            dto.setState(company.getAddress().state());
        }
        return dto;
    }

    public CompanyFilter toFilter(CompanyFilterDTO filterDTO) {
        if (filterDTO == null) {
            return new CompanyFilter();
        }
        CompanyFilter filter = new CompanyFilter();
        filter.setName(filterDTO.getName());
        filter.setSlug(filterDTO.getSlug());
        filter.setStatus(filterDTO.getStatus());
        filter.setType(filterDTO.getType());
        filter.setCity(filterDTO.getCity());
        filter.setState(filterDTO.getState());
        filter.setDocument(filterDTO.getDocument());
        filter.setIncludeInternal(filterDTO.isIncludeInternal());
        return filter;
    }

    public CompanySaveDTO toCompanySaveDTO(Company company) {
        if (company == null) {
            return null;
        }
        CompanySaveDTO dto = new CompanySaveDTO();
        dto.setId(company.getId());
        dto.setLegalName(company.getLegalName());
        dto.setTradeName(company.getTradeName());
        if (company.getDocument() != null) {
            dto.setDocument(company.getDocument().value());
        }
        dto.setSlug(company.getSlug());
        dto.setStatus(company.getStatus());
        dto.setType(company.getType());
        dto.setTaxRegime(company.getTaxRegime());
        dto.setPlan(company.getPlan());
        if (company.getMainEmail() != null) {
            dto.setMainEmail(company.getMainEmail().value());
        }
        if (company.getPhone() != null) {
            dto.setPhone(company.getPhone().value());
        }
        if (company.getCellPhone() != null) {
            dto.setCellPhone(company.getCellPhone().value());
        }
        if (company.getAddress() != null) {
            Address addr = company.getAddress();
            AddressDTO ad = new AddressDTO();
            ad.setStreet(addr.street());
            ad.setNumber(addr.number());
            ad.setComplement(addr.complement());
            ad.setNeighborhood(addr.neighborhood());
            ad.setCity(addr.city());
            ad.setState(addr.state());
            ad.setZipCode(addr.zipCode());
            dto.setAddress(ad);
        }
        dto.setWebsite(company.getWebsite());
        dto.setDescription(company.getDescription());
        dto.setIndustry(company.getIndustry());
        dto.setTimezone(company.getTimezone());
        dto.setLocale(company.getLocale());
        dto.setMaxUsers(company.getMaxUsers());
        dto.setMaxDocuments(company.getMaxDocuments());
        dto.setMaxStorageBytes(company.getMaxStorageBytes());
        dto.setStorageQuotaBytes(company.getStorageQuotaBytes());
        dto.setLogoStorageId(company.getLogoStorageId());
        dto.setSettings(company.getSettings());
        dto.setStateRegistration(company.getStateRegistration());
        dto.setMunicipalRegistration(company.getMunicipalRegistration());
        return dto;
    }
}
