package br.com.fusionlf.ecm.registration.web.mapper;

import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationAdminDTO;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationCompanyDTO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RegistrationWebMapperTest {

    private final RegistrationWebMapper mapper = RegistrationWebMapper.of();

    private RegistrationCompanyDTO minimalCompany() {
        RegistrationCompanyDTO company = new RegistrationCompanyDTO();
        company.setLegalName("Acme Corporation Ltda");
        company.setTradeName("Acme Corp");
        company.setDocument("52998224725");
        return company;
    }

    @Test
    void whenToCompanyDomain_withoutOptionals_thenApplyDefaults() {
        Company result = mapper.toCompanyDomain(minimalCompany());

        assertThat(result.getAddress()).isNull();
        assertThat(result.getTimezone()).isEqualTo("America/Sao_Paulo");
        assertThat(result.getLocale()).isEqualTo("pt_BR");
        assertThat(result.getSettings()).isNotNull().isEmpty();
    }

    @Test
    void whenToCompanyDomain_withBlankTimezoneLocale_thenApplyDefaults() {
        RegistrationCompanyDTO dto = minimalCompany();
        dto.setTimezone("   ");
        dto.setLocale("");

        Company result = mapper.toCompanyDomain(dto);

        assertThat(result.getTimezone()).isEqualTo("America/Sao_Paulo");
        assertThat(result.getLocale()).isEqualTo("pt_BR");
    }

    @Test
    void whenToCompanyDomain_withExplicitValues_thenPreserve() {
        RegistrationCompanyDTO dto = minimalCompany();
        dto.setTimezone("Europe/Lisbon");
        dto.setLocale("en_US");

        Company result = mapper.toCompanyDomain(dto);

        assertThat(result.getTimezone()).isEqualTo("Europe/Lisbon");
        assertThat(result.getLocale()).isEqualTo("en_US");
    }

    @Test
    void whenToCompanyDomain_withNull_thenReturnNull() {
        assertThat(mapper.toCompanyDomain(null)).isNull();
    }

    @Test
    void whenToUserDomain_withNull_thenReturnNull() {
        assertThat(mapper.toUserDomain(null)).isNull();
    }

    @Test
    void whenToUserDomain_withAdmin_thenMapEmailAndName() {
        RegistrationAdminDTO admin = new RegistrationAdminDTO();
        admin.setName("Root Admin");
        admin.setEmail("root@acme.example.com");
        admin.setPassword("Secret123");

        var user = mapper.toUserDomain(admin);

        assertThat(user.getName()).isEqualTo("Root Admin");
        assertThat(user.getEmail().value()).isEqualTo("root@acme.example.com");
    }
}
