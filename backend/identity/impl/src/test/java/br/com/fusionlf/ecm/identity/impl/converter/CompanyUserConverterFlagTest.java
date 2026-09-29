package br.com.fusionlf.ecm.identity.impl.converter;

import br.com.fusionlf.ecm.identity.api.converter.CompanyUserConverter;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CompanyUserConverterFlagTest {

    private final CompanyUserConverter converter = CompanyUserConverter.of();

    @Test
    @DisplayName("whenCopy_thenPreservesMustChangePasswordTrue")
    void whenCopy_thenPreservesMustChangePasswordTrue() {
        CompanyUser source = new CompanyUser();
        source.setId(UUID.randomUUID());
        source.setCompanyId(UUID.randomUUID());
        source.setUserId(UUID.randomUUID());
        source.setStatus(CompanyUserStatus.ACTIVE);
        source.setMustChangePassword(true);

        CompanyUser result = converter.copy(source);

        assertThat(result.isMustChangePassword()).isTrue();
    }

    @Test
    @DisplayName("whenCopy_thenDefaultsToFalse")
    void whenCopy_thenDefaultsToFalse() {
        CompanyUser source = new CompanyUser();
        source.setStatus(CompanyUserStatus.ACTIVE);

        CompanyUser result = converter.copy(source);

        assertThat(result.isMustChangePassword()).isFalse();
    }

    @Test
    @DisplayName("whenCopyNull_thenReturnNull")
    void whenCopyNull_thenReturnNull() {
        assertThat(converter.copy(null)).isNull();
    }
}
