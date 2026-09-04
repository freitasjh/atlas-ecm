package br.com.fusionlf.atlas.ecm.impl.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CompanyContextTest {

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    void whenSet_thenGettersReturnValues() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        CompanyContext.set(companyId, userId, List.of("COMPANY_ADMIN"));

        assertThat(CompanyContext.getCurrentCompanyId()).isEqualTo(companyId);
        assertThat(CompanyContext.getCurrentUserId()).isEqualTo(userId);
        assertThat(CompanyContext.getCurrentRoles()).containsExactly("COMPANY_ADMIN");
    }

    @Test
    void whenSetIndividualFields_thenGettersReturnValues() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        CompanyContext.setCurrentCompanyId(companyId);
        CompanyContext.setCurrentUserId(userId);
        CompanyContext.setCurrentRoles(List.of("PLATFORM_ADMIN"));

        assertThat(CompanyContext.getCurrentCompanyId()).isEqualTo(companyId);
        assertThat(CompanyContext.getCurrentUserId()).isEqualTo(userId);
        assertThat(CompanyContext.isPlatformAdmin()).isTrue();
    }

    @Test
    void whenNoRoles_thenGetCurrentRolesEmptyAndNotAdmin() {
        assertThat(CompanyContext.getCurrentRoles()).isEmpty();
        assertThat(CompanyContext.isPlatformAdmin()).isFalse();
    }

    @Test
    void whenClear_thenAllFieldsNull() {
        CompanyContext.set(UUID.randomUUID(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));

        CompanyContext.clear();

        assertThat(CompanyContext.getCurrentCompanyId()).isNull();
        assertThat(CompanyContext.getCurrentUserId()).isNull();
        assertThat(CompanyContext.getCurrentRoles()).isEmpty();
        assertThat(CompanyContext.isPlatformAdmin()).isFalse();
    }
}
