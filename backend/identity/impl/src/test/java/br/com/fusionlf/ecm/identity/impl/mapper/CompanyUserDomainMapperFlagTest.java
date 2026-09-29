package br.com.fusionlf.ecm.identity.impl.mapper;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CompanyUserDomainMapperFlagTest {

    private final CompanyUserDomainMapper mapper = CompanyUserDomainMapper.of();

    @Test
    @DisplayName("whenToDomain_thenMapsMustChangePasswordTrue")
    void whenToDomain_thenMapsMustChangePasswordTrue() {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(UUID.randomUUID());
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        entity.setMustChangePassword(true);

        CompanyUser result = mapper.toDomain(entity);

        assertThat(result.isMustChangePassword()).isTrue();
    }

    @Test
    @DisplayName("whenToEntity_thenMapsMustChangePasswordTrue")
    void whenToEntity_thenMapsMustChangePasswordTrue() {
        CompanyUser domain = new CompanyUser();
        domain.setId(UUID.randomUUID());
        domain.setCompanyId(UUID.randomUUID());
        domain.setUserId(UUID.randomUUID());
        domain.setStatus(CompanyUserStatus.ACTIVE);
        domain.setMustChangePassword(true);

        CompanyUserEntity result = mapper.toEntity(domain);

        assertThat(result.isMustChangePassword()).isTrue();
    }

    @Test
    @DisplayName("whenNewInstances_thenDefaultsToFalse")
    void whenNewInstances_thenDefaultsToFalse() {
        assertThat(new CompanyUserEntity().isMustChangePassword()).isFalse();
        assertThat(new CompanyUser().isMustChangePassword()).isFalse();
    }

    @Test
    @DisplayName("whenUpdateEntity_thenSyncsMustChangePassword")
    void whenUpdateEntity_thenSyncsMustChangePassword() {
        CompanyUser domain = new CompanyUser();
        domain.setStatus(CompanyUserStatus.ACTIVE);
        domain.setMustChangePassword(true);
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setStatus(CompanyUserStatus.ACTIVE);
        entity.setMustChangePassword(false);

        mapper.updateEntity(domain, entity);

        assertThat(entity.isMustChangePassword()).isTrue();
    }

    @Test
    @DisplayName("whenNullInput_thenReturnNull")
    void whenNullInput_thenReturnNull() {
        assertThat(mapper.toDomain(null)).isNull();
        assertThat(mapper.toEntity(null)).isNull();
    }
}
