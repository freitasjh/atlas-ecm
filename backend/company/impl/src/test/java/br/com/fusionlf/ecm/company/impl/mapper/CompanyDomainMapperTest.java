package br.com.fusionlf.ecm.company.impl.mapper;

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
import br.com.fusionlf.ecm.company.fake.CompanyFake;
import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CompanyDomainMapperTest {

    private final CompanyDomainMapper mapper = CompanyDomainMapper.getInstance();

    @Test
    void whenToEntity_thenMapAllFields() {
        Company domain = CompanyFake.fake();

        CompanyEntity entity = mapper.toEntity(domain);

        assertThat(entity).isNotNull();
        assertThat(entity.getLegalName()).isEqualTo(domain.getLegalName());
        assertThat(entity.getTradeName()).isEqualTo(domain.getTradeName());
        assertThat(entity.getDocument()).isEqualTo(domain.getDocument().value());
        assertThat(entity.getSlug()).isEqualTo(domain.getSlug());
        assertThat(entity.getStatus()).isEqualTo(domain.getStatus());
        assertThat(entity.getType()).isEqualTo(domain.getType());
        assertThat(entity.getMainEmail()).isEqualTo(domain.getMainEmail().value());
        assertThat(entity.getPhone()).isEqualTo(domain.getPhone().value());
        assertThat(entity.getCellPhone()).isEqualTo(domain.getCellPhone().value());
        assertThat(entity.getWebsite()).isEqualTo(domain.getWebsite());
        assertThat(entity.getAddressJson()).isNotNull();
        assertThat(entity.getStorageQuotaBytes()).isEqualTo(domain.getStorageQuotaBytes());
        assertThat(entity.getSettings()).contains("theme");
    }

    @Test
    void whenToEntity_thenReturnNull_whenNull() {
        assertThat(mapper.toEntity(null)).isNull();
    }

    @Test
    void whenToDomain_thenReturnNull_whenNull() {
        assertThat(mapper.toDomain(null)).isNull();
    }

    @Test
    void whenToDomain_thenMapAllFields() {
        CompanyEntity entity = CompanyFake.fakeEntity();

        Company domain = mapper.toDomain(entity);

        assertThat(domain).isNotNull();
        assertThat(domain.getLegalName()).isEqualTo(entity.getLegalName());
        assertThat(domain.getTradeName()).isEqualTo(entity.getTradeName());
        assertThat(domain.getDocument().value()).isEqualTo(entity.getDocument());
        assertThat(domain.getSlug()).isEqualTo(entity.getSlug());
        assertThat(domain.getMainEmail().value()).isEqualTo(entity.getMainEmail());
        assertThat(domain.getPhone().value()).isEqualTo(entity.getPhone());
        assertThat(domain.getCellPhone().value()).isEqualTo(entity.getCellPhone());
        assertThat(domain.getWebsite()).isEqualTo(entity.getWebsite());
        assertThat(domain.getAddress()).isNotNull();
        assertThat(domain.getAddress().city()).isEqualTo("Sao Paulo");
        assertThat(domain.getStorageQuotaBytes()).isEqualTo(entity.getStorageQuotaBytes());
        assertThat(domain.getMaxStorageBytes()).isEqualTo(entity.getStorageQuotaBytes());
        assertThat(domain.getSettings()).containsEntry("theme", "light");
    }

    @Test
    void whenToDomain_thenHandleInvalidDocumentGracefully() {
        CompanyEntity entity = CompanyFake.fakeEntityWithRawDocument("INVALID_DOC");

        Company domain = mapper.toDomain(entity);

        assertThat(domain).isNotNull();
        assertThat(domain.getDocument()).isNull();
    }

    @Test
    void whenToDomain_thenHandleBlankDocumentGracefully() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setDocument("   ");

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getDocument()).isNull();
    }

    @Test
    void whenToDomain_thenHandleInvalidEmailGracefully() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setMainEmail("not-an-email");

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getMainEmail()).isNull();
    }

    @Test
    void whenToDomain_thenHandleInvalidPhoneGracefully() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setPhone("abc");

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getPhone()).isNull();
    }

    @Test
    void whenToDomain_thenHandleInvalidAddressJsonGracefully() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setAddressJson("{ invalid json }");

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getAddress()).isNull();
    }

    @Test
    void whenToDomain_thenHandleNullAddressJson() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setAddressJson(null);

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getAddress()).isNull();
    }

    @Test
    void whenToDomain_thenHandleBlankAddressJson() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setAddressJson("   ");

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getAddress()).isNull();
    }

    @Test
    void whenToDomain_thenHandleInvalidSettingsJsonFallback() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setSettings("{ invalid }");

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getSettings()).isNotNull();
        assertThat(domain.getSettings()).isEmpty();
    }

    @Test
    void whenToDomain_thenHandleNullSettings() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setSettings(null);

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getSettings()).isNull();
    }

    @Test
    void whenToDomain_thenHandleBlankSettings() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setSettings("   ");

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getSettings()).isNull();
    }

    @Test
    void whenToEntity_thenHandleNullVOs() {
        Company domain = new Company();
        domain.setLegalName("Test");
        domain.setTradeName("Test");
        domain.setDocument(null);
        domain.setMainEmail(null);
        domain.setPhone(null);
        domain.setCellPhone(null);
        domain.setAddress(null);
        domain.setSettings(null);
        domain.setStatus(CompanyStatus.ACTIVE);
        domain.setType(CompanyType.LEGAL_ENTITY);

        CompanyEntity entity = mapper.toEntity(domain);

        assertThat(entity.getDocument()).isNull();
        assertThat(entity.getMainEmail()).isNull();
        assertThat(entity.getPhone()).isNull();
        assertThat(entity.getCellPhone()).isNull();
        assertThat(entity.getAddressJson()).isEqualTo("{}");
        assertThat(entity.getSettings()).isEqualTo("{}");
        assertThat(entity.getTimezone()).isEqualTo("America/Sao_Paulo");
        assertThat(entity.getLocale()).isEqualTo("pt_BR");
    }

    @Test
    void whenToEntity_withoutAddressTimezoneLocaleSettings_thenPersistNotNullSafeDefaults() {
        Company domain = new Company();
        domain.setLegalName("Acme");
        domain.setTradeName("Acme");
        domain.setTimezone("   ");
        domain.setLocale(null);

        CompanyEntity entity = mapper.toEntity(domain);

        assertThat(entity.getAddressJson()).isEqualTo("{}");
        assertThat(entity.getSettings()).isEqualTo("{}");
        assertThat(entity.getTimezone()).isEqualTo("America/Sao_Paulo");
        assertThat(entity.getLocale()).isEqualTo("pt_BR");
    }

    @Test
    void whenToEntity_withExplicitTimezoneLocale_thenPreserve() {
        Company domain = CompanyFake.fake();
        domain.setTimezone("Europe/Lisbon");
        domain.setLocale("en_US");

        CompanyEntity entity = mapper.toEntity(domain);

        assertThat(entity.getTimezone()).isEqualTo("Europe/Lisbon");
        assertThat(entity.getLocale()).isEqualTo("en_US");
    }

    @Test
    void whenToEntity_thenFallbackStorageQuotaFromMaxStorageBytes() {
        Company domain = CompanyFake.fake();
        domain.setStorageQuotaBytes(null);
        domain.setMaxStorageBytes(999L);

        CompanyEntity entity = mapper.toEntity(domain);

        assertThat(entity.getStorageQuotaBytes()).isEqualTo(999L);
    }

    @Test
    void whenToIterableDomain_thenReturnEmpty_whenNull() {
        List<Company> result = mapper.toIterableDomain(null);

        assertThat(result).isEmpty();
    }

    @Test
    void whenToIterableDomain_thenMapList() {
        CompanyEntity e1 = CompanyFake.fakeEntity();
        CompanyEntity e2 = CompanyFake.fakeEntity();
        List<Company> result = mapper.toIterableDomain(List.of(e1, e2));

        assertThat(result).hasSize(2);
    }

    @Test
    void whenToListDomain_thenReturnEmpty_whenNull() {
        assertThat(mapper.toListDomain(null)).isEmpty();
    }

    @Test
    void whenToListDomain_thenMapList() {
        CompanyEntity e1 = CompanyFake.fakeEntity();
        List<Company> result = mapper.toListDomain(List.of(e1));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getSlug()).isEqualTo("acme-corp");
    }

    @Test
    void whenToDomain_thenPreserveRawAddressFields() {
        Address address = Address.of("Rua A & B", "10", "<script>alert(1)</script>", "Centro", "Sao Paulo", "SP", "01310-100");
        String json = AddressConverter.toJson(address);
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setAddressJson(json);

        Company domain = mapper.toDomain(entity);

        assertThat(domain.getAddress().street()).isEqualTo("Rua A & B");
        assertThat(domain.getAddress().complement()).isEqualTo("<script>alert(1)</script>");
    }
}
