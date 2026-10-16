package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.QuotaExceededException;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * BE-20 / SEC-07 — the first-level folder quota of the collaborative root.
 *
 * <p>{@code 50} per member, {@code 5.000} per tenant. The counts are read from the repository scoped
 * by {@code (company_id, parent_id, created_by)}; the guard refuses above the cap with
 * {@code 429 ROOT_FOLDER_QUOTA_EXCEEDED} and admits at the cap.</p>
 */
@ExtendWith(MockitoExtension.class)
class RootFolderQuotaTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID ROOT = UUID.randomUUID();
    private static final UUID CREATOR_USER = UUID.randomUUID();
    private static final UUID CREATOR_MEMBERSHIP = UUID.randomUUID();

    @Mock
    private FolderRepository repository;

    @Test
    void whenMemberBelowLimit_thenAllowed() {
        when(repository.countByCompanyAndParent(COMPANY, ROOT)).thenReturn(10L);
        when(repository.countByCompanyAndParentAndCreatedBy(COMPANY, ROOT, CREATOR_USER)).thenReturn(49L);

        assertThatCode(() -> guard().check(COMPANY, ROOT, CREATOR_USER, CREATOR_MEMBERSHIP))
                .doesNotThrowAnyException();
    }

    @Test
    void whenMemberAtLimit_then429QuotaExceeded() {
        when(repository.countByCompanyAndParent(COMPANY, ROOT)).thenReturn(100L);
        when(repository.countByCompanyAndParentAndCreatedBy(COMPANY, ROOT, CREATOR_USER))
                .thenReturn((long) RootFolderCreationGuard.MAX_ROOT_FOLDERS_PER_MEMBER);

        assertThatThrownBy(() -> guard().check(COMPANY, ROOT, CREATOR_USER, CREATOR_MEMBERSHIP))
                .isInstanceOf(QuotaExceededException.class)
                .satisfies(error -> assertThat(error.getMessage())
                        .isEqualTo(QuotaExceededException.ROOT_FOLDER_QUOTA_EXCEEDED))
                .satisfies(error -> assertThat(((br.com.fusionlf.ecm.commons.api.exceptions.BaseException) error).getHttpStatus().value()).isEqualTo(429));
    }

    @Test
    void whenTenantAtLimit_then429QuotaExceeded() {
        when(repository.countByCompanyAndParent(COMPANY, ROOT))
                .thenReturn((long) RootFolderCreationGuard.MAX_ROOT_FOLDERS_PER_TENANT);

        assertThatThrownBy(() -> guard().check(COMPANY, ROOT, CREATOR_USER, CREATOR_MEMBERSHIP))
                .isInstanceOf(QuotaExceededException.class)
                .satisfies(error -> assertThat(error.getMessage())
                        .isEqualTo(QuotaExceededException.ROOT_FOLDER_QUOTA_EXCEEDED));
    }

    private RootFolderCreationGuard guard() {
        return new RootFolderCreationGuard(repository);
    }
}
