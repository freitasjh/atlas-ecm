package br.com.fusionlf.ecm.registration.web.mapper;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.vo.Address;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.commons.api.vo.Phone;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.util.SlugUtils;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.registration.api.service.RegistrationDefaults;
import br.com.fusionlf.ecm.registration.api.service.RegistrationResult;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationAddressDTO;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationAdminDTO;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationCompanyDTO;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationResponseDTO;

import java.util.HashMap;

public final class RegistrationWebMapper {

    public static final String DEFAULT_TIMEZONE = RegistrationDefaults.DEFAULT_TIMEZONE;
    public static final String DEFAULT_LOCALE = RegistrationDefaults.DEFAULT_LOCALE;

    private RegistrationWebMapper() {
    }

    public static RegistrationWebMapper of() {
        return new RegistrationWebMapper();
    }

    public Company toCompanyDomain(RegistrationCompanyDTO dto) {
        if (dto == null) {
            return null;
        }
        try {
            Company company = new Company();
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
            company.setType(dto.getType());
            company.setTaxRegime(dto.getTaxRegime());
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
                RegistrationAddressDTO ad = dto.getAddress();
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
                                ad.getZipCode()));
                    }
                }
            }
            company.setWebsite(dto.getWebsite());
            company.setDescription(dto.getDescription());
            company.setIndustry(dto.getIndustry());
            company.setTimezone(normalizeTimezone(dto.getTimezone()));
            company.setLocale(normalizeLocale(dto.getLocale()));
            company.setSettings(new HashMap<>());
            company.setStateRegistration(dto.getStateRegistration());
            company.setMunicipalRegistration(dto.getMunicipalRegistration());
            return company;
        } catch (DomainException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException(e.getMessage(), e);
        }
    }

    public static String normalizeTimezone(String timezone) {
        return RegistrationDefaults.normalizeTimezone(timezone);
    }

    public static String normalizeLocale(String locale) {
        return RegistrationDefaults.normalizeLocale(locale);
    }

    public User toUserDomain(RegistrationAdminDTO dto) {
        if (dto == null) {
            return null;
        }
        User user = new User();
        if (dto.getEmail() != null) {
            user.setEmail(Email.of(dto.getEmail().trim().toLowerCase()));
        }
        user.setName(dto.getName());
        return user;
    }

    public RegistrationResponseDTO toResponseDTO(RegistrationResult result) {
        if (result == null) {
            return null;
        }
        RegistrationResponseDTO dto = new RegistrationResponseDTO();
        RegistrationResponseDTO.CompanySummary summary = new RegistrationResponseDTO.CompanySummary();
        summary.setId(result.company().getId());
        summary.setSlug(result.company().getSlug());
        summary.setStatus(result.company().getStatus());
        dto.setCompany(summary);
        dto.setUserId(result.userId());
        dto.setCompanyUserId(result.companyUserId());
        dto.setAccessToken(result.token().accessToken());
        dto.setTokenType(result.token().tokenType());
        dto.setExpiresIn(result.token().expiresIn());
        dto.setCompanyId(result.token().companyId());
        dto.setRoles(result.token().roles());
        return dto;
    }
}
