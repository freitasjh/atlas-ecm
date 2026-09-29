package br.com.fusionlf.atlas.ecm.impl.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CompanyContextTenantResolverTest {

    private final CompanyContextTenantResolver resolver = new CompanyContextTenantResolver();

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    void whenContextSet_thenResolverDelegates() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        CompanyContext.set(companyId, userId, companyUserId, List.of("PLATFORM_ADMIN"));

        assertThat(resolver.getCurrentCompanyId()).isEqualTo(companyId);
        assertThat(resolver.getCurrentUserId()).isEqualTo(userId);
        assertThat(resolver.getCurrentCompanyUserId()).isEqualTo(companyUserId);
        assertThat(resolver.getCurrentRoles()).containsExactly("PLATFORM_ADMIN");
        assertThat(resolver.isPlatformAdmin()).isTrue();
    }

    @Test
    void whenContextEmpty_thenResolverReturnsNullsAndEmptyRoles() {
        assertThat(resolver.getCurrentCompanyId()).isNull();
        assertThat(resolver.getCurrentUserId()).isNull();
        assertThat(resolver.getCurrentCompanyUserId()).isNull();
        assertThat(resolver.getCurrentRoles()).isEmpty();
        assertThat(resolver.isPlatformAdmin()).isFalse();
    }
}
