package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GlobalBlockBackfillChunkTest {

    @Mock
    private CompanyUserRepository companyUserRepository;

    @Mock
    private GlobalBlockCascader cascader;

    @InjectMocks
    private GlobalBlockBackfillChunk chunk;

    private CompanyUserEntity activeMembership(UUID companyId) {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(CompanyUserStatus.ACTIVE);
        return entity;
    }

    @Test
    void whenCompanyHasDebt_thenSuspendsOnlyWhatTransitions() {
        UUID companyId = UUID.randomUUID();
        CompanyUserEntity first = activeMembership(companyId);
        CompanyUserEntity second = activeMembership(companyId);
        doReturn(List.of(first, second)).when(companyUserRepository)
                .findActiveOfBlockedUsersInCompany(companyId);
        doReturn(true).when(cascader)
                .cascade(eq(first), any(), any());
        doReturn(false).when(cascader)
                .cascade(eq(second), any(), any());

        int suspended = chunk.applyCompany(companyId);

        assertThat(suspended).isOne();
        verify(companyUserRepository).findActiveOfBlockedUsersInCompany(companyId);
    }

    @Test
    void whenCompanyIsClean_thenReturnsZeroAndWritesNothing() {
        UUID companyId = UUID.randomUUID();
        doReturn(List.of()).when(companyUserRepository)
                .findActiveOfBlockedUsersInCompany(companyId);

        int suspended = chunk.applyCompany(companyId);

        assertThat(suspended).isZero();
        verify(cascader, never()).cascade(any(), any(), any());
    }

    @Test
    void whenCompanyIdIsNull_thenFailsClosed() {
        assertThatThrownBy(() -> chunk.applyCompany(null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenCascaderFails_thenChunkFailsWithoutPartialResult() {
        UUID companyId = UUID.randomUUID();
        doReturn(List.of(activeMembership(companyId))).when(companyUserRepository)
                .findActiveOfBlockedUsersInCompany(companyId);
        doThrow(new DomainException("boom")).when(cascader).cascade(any(), any(), any());

        assertThatThrownBy(() -> chunk.applyCompany(companyId))
                .isInstanceOf(DomainException.class);
    }
}
