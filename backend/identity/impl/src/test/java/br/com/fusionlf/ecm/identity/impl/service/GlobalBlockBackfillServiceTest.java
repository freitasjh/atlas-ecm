package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockBackfillReport;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockBackfillResult;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GlobalBlockBackfillServiceTest {

    @Mock
    private CompanyUserRepository companyUserRepository;

    @Mock
    private GlobalBlockBackfillChunk chunk;

    @InjectMocks
    private GlobalBlockBackfillServiceImpl service;

    @Test
    void whenDryRun_thenReportsDebtPerCompanyAndWritesNothing() {
        UUID companyA = UUID.randomUUID();
        UUID companyB = UUID.randomUUID();
        doReturn(List.of(new Object[]{companyA, 2L}, new Object[]{companyB, 1L}))
                .when(companyUserRepository).countDebtByCompany();

        GlobalBlockBackfillReport report = service.dryRun();

        assertThat(report.totalCompanies()).isEqualTo(2);
        assertThat(report.totalMemberships()).isEqualTo(3);
        assertThat(report.debts()).hasSize(2);
        assertThat(report.isClean()).isFalse();
        verify(chunk, never()).applyCompany(any());
    }

    @Test
    void whenDryRunClean_thenReportsClean() {
        doReturn(List.of()).when(companyUserRepository).countDebtByCompany();

        GlobalBlockBackfillReport report = service.dryRun();

        assertThat(report.isClean()).isTrue();
        assertThat(report.totalCompanies()).isZero();
    }

    @Test
    void whenApplyChunk_thenCommitsPerCompanyAndResumesByCursor() {
        UUID companyA = UUID.randomUUID();
        UUID companyB = UUID.randomUUID();
        UUID companyC = UUID.randomUUID();
        doReturn(List.of(companyA, companyB)).when(companyUserRepository)
                .findDebtCompanyIds(null, 2);
        doReturn(2).when(chunk).applyCompany(companyA);
        doReturn(1).when(chunk).applyCompany(companyB);
        doReturn(List.of(companyC)).when(companyUserRepository)
                .findDebtCompanyIds(companyB, 1);

        GlobalBlockBackfillResult result = service.applyNextChunk(null, 2);

        assertThat(result.processedCompanies()).isEqualTo(2);
        assertThat(result.suspendedMemberships()).isEqualTo(3);
        assertThat(result.nextCursor()).isEqualTo(companyB);
        assertThat(result.done()).isFalse();
        verify(chunk).applyCompany(companyA);
        verify(chunk).applyCompany(companyB);
    }

    @Test
    void whenApplyChunkComesBackShort_thenDone() {
        UUID companyA = UUID.randomUUID();
        doReturn(List.of(companyA)).when(companyUserRepository)
                .findDebtCompanyIds(companyA, 5);
        doReturn(0).when(chunk).applyCompany(companyA);

        GlobalBlockBackfillResult result = service.applyNextChunk(companyA, 5);

        assertThat(result.done()).isTrue();
        assertThat(result.nextCursor()).isEqualTo(companyA);
    }

    @Test
    void whenLimitOutOfRange_thenFailsClosed() {
        assertThatThrownBy(() -> service.applyNextChunk(null, 0))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.applyNextChunk(null, 101))
                .isInstanceOf(DomainException.class);
    }
}
