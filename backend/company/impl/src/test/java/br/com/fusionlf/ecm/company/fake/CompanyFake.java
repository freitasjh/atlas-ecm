package br.com.fusionlf.ecm.company.fake;

import br.com.fusionlf.ecm.commons.api.vo.Address;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.commons.api.vo.Phone;
import br.com.fusionlf.ecm.company.api.converter.AddressConverter;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyPlan;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.domain.TaxRegime;
import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class CompanyFake {

    private CompanyFake() {
    }

    public static Company fake() {
        Company c = new Company();
        c.setId(UUID.randomUUID());
        c.setLegalName("Acme Corporation Ltda");
        c.setTradeName("Acme Corp");
        c.setDocument(Document.of("52998224725"));
        c.setSlug("acme-corp");
        c.setStatus(CompanyStatus.PENDING_APPROVAL);
        c.setType(CompanyType.LEGAL_ENTITY);
        c.setTaxRegime(TaxRegime.SIMPLES);
        c.setPlan(CompanyPlan.FREE);
        c.setMainEmail(Email.of("contact@acme.example.com"));
        c.setPhone(Phone.of("+5511999999999"));
        c.setCellPhone(Phone.of("+5511988887777"));
        c.setAddress(Address.of("Rua Teste", "123", "Sala 1", "Centro", "Sao Paulo", "SP", "01310-100"));
        c.setWebsite("https://acme.example.com");
        c.setDescription("Test company");
        c.setIndustry("TECH");
        c.setTimezone("America/Sao_Paulo");
        c.setLocale("pt_BR");
        c.setMaxUsers(10);
        c.setMaxDocuments(100);
        c.setStorageQuotaBytes(1073741824L);
        c.setMaxStorageBytes(1073741824L);
        c.setCreatedAt(LocalDateTime.now());
        c.setUpdatedAt(LocalDateTime.now());
        c.setCreatedBy(UUID.randomUUID());
        Map<String, Object> settings = new HashMap<>();
        settings.put("theme", "light");
        c.setSettings(settings);
        c.setStateRegistration("123456");
        c.setMunicipalRegistration("654321");
        return c;
    }

    public static Company fakeWithoutSlug() {
        Company c = fake();
        c.setSlug(null);
        return c;
    }

    public static Company fakeWithoutDocument() {
        Company c = fake();
        c.setDocument(null);
        return c;
    }

    public static CompanyEntity fakeEntity() {
        Company domain = fake();
        CompanyEntity e = new CompanyEntity();
        e.setId(domain.getId());
        e.setLegalName(domain.getLegalName());
        e.setTradeName(domain.getTradeName());
        e.setDocument(domain.getDocument().value());
        e.setSlug(domain.getSlug());
        e.setStatus(domain.getStatus());
        e.setType(domain.getType());
        e.setTaxRegime(domain.getTaxRegime());
        e.setPlan(domain.getPlan());
        e.setMainEmail(domain.getMainEmail().value());
        e.setPhone(domain.getPhone().value());
        e.setCellPhone(domain.getCellPhone().value());
        e.setAddressJson(AddressConverter.toJson(domain.getAddress()));
        e.setWebsite(domain.getWebsite());
        e.setDescription(domain.getDescription());
        e.setIndustry(domain.getIndustry());
        e.setTimezone(domain.getTimezone());
        e.setLocale(domain.getLocale());
        e.setMaxUsers(domain.getMaxUsers());
        e.setMaxDocuments(domain.getMaxDocuments());
        e.setStorageQuotaBytes(domain.getStorageQuotaBytes());
        e.setSettings("{\"theme\":\"light\"}");
        e.setStateRegistration(domain.getStateRegistration());
        e.setMunicipalRegistration(domain.getMunicipalRegistration());
        e.setCreatedAt(domain.getCreatedAt());
        e.setUpdatedAt(domain.getUpdatedAt());
        e.setCreatedBy(domain.getCreatedBy());
        return e;
    }

    public static CompanyEntity fakeEntityWithRawDocument(String rawDocument) {
        CompanyEntity e = fakeEntity();
        e.setDocument(rawDocument);
        return e;
    }

    public static Map<String, Object> fakeDTO() {
        Map<String, Object> dto = new HashMap<>();
        dto.put("legalName", "Acme Corporation Ltda");
        dto.put("tradeName", "Acme Corp");
        dto.put("document", "52998224725");
        dto.put("slug", "acme-corp");
        dto.put("status", CompanyStatus.ACTIVE);
        dto.put("type", CompanyType.LEGAL_ENTITY);
        dto.put("mainEmail", "contact@acme.example.com");
        dto.put("website", "https://acme.example.com");
        dto.put("timezone", "America/Sao_Paulo");
        dto.put("locale", "pt_BR");
        Map<String, Object> addr = new HashMap<>();
        addr.put("street", "Rua Teste");
        addr.put("number", "123");
        addr.put("neighborhood", "Centro");
        addr.put("city", "Sao Paulo");
        addr.put("state", "SP");
        addr.put("zipCode", "01310-100");
        dto.put("address", addr);
        return dto;
    }
}
