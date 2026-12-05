package br.com.fusionlf.ecm.metadata.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.metadata.impl.repository.DocumentTypeUsageCountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentTypeUsageProviderImplTest {

    @Mock
    private DocumentTypeUsageCountRepository countRepository;

    @InjectMocks
    private DocumentTypeUsageProviderImpl provider;

    private static final UUID COMPANY = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    private static final UUID TYPE = UUID.fromString("e0000000-0000-4000-8000-000000000002");

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenCountDocumentsByType_thenScopesByCurrentTenant")
    void whenCountDocumentsByType_thenScopesByCurrentTenant() {
        CompanyContext.set(COMPANY, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        when(countRepository.countActiveDocuments(TYPE, COMPANY)).thenReturn(3L);

        assertThat(provider.countDocumentsByType(TYPE)).isEqualTo(3L);
        verify(countRepository).countActiveDocuments(TYPE, COMPANY);
    }

    @Test
    @DisplayName("whenCountAllDocumentsByType_thenIncludesSoftDeletedInCurrentTenant")
    void whenCountAllDocumentsByType_thenIncludesSoftDeletedInCurrentTenant() {
        CompanyContext.set(COMPANY, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        when(countRepository.countAllDocuments(TYPE, COMPANY)).thenReturn(2L);

        assertThat(provider.countAllDocumentsByType(TYPE)).isEqualTo(2L);
        verify(countRepository).countAllDocuments(TYPE, COMPANY);
    }

    @Test
    @DisplayName("whenTenantMissing_thenReturnsZeroWithoutQuery")
    void whenTenantMissing_thenReturnsZeroWithoutQuery() {
        CompanyContext.clear();

        assertThat(provider.countDocumentsByType(TYPE)).isZero();
        assertThat(provider.countAllDocumentsByType(TYPE)).isZero();
        verifyNoInteractions(countRepository);
    }
}
