package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.RootAccessState;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RootAccessStateReaderImplTest {

    @Mock
    private EntityManager entityManager;

    @Mock
    private Query query;

    private final UUID companyId = UUID.randomUUID();
    private final UUID rootFolderId = UUID.randomUUID();

    @Test
    void whenReadWithValidManage_thenReturnReadyAndUseTenantScopedRootQuery() {
        doReturn(query).when(entityManager).createNativeQuery(anyString());
        doReturn(query).when(query).setParameter(anyString(), org.mockito.ArgumentMatchers.any());
        doReturn(1L).when(query).getSingleResult();

        RootAccessState state = new RootAccessStateReaderImpl(entityManager)
                .read(companyId, rootFolderId);

        assertThat(state.isReady()).isTrue();
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue())
                .contains("node_grant", "folders", "company_id", "resource_type", "level = 4")
                .contains("subject_everyone = FALSE", "company_user", "organization_group", "ACTIVE")
                .doesNotContain("email", "name", "password", "token", "payload");
        verify(query).setParameter("companyId", companyId);
        verify(query).setParameter("rootFolderId", rootFolderId);
    }

    @Test
    void whenReadWithoutValidManage_thenReturnNotReady() {
        doReturn(query).when(entityManager).createNativeQuery(anyString());
        doReturn(query).when(query).setParameter(anyString(), org.mockito.ArgumentMatchers.any());
        doReturn(0L).when(query).getSingleResult();

        RootAccessState state = new RootAccessStateReaderImpl(entityManager)
                .read(companyId, rootFolderId);

        assertThat(state.isReady()).isFalse();
    }

    @Test
    void whenReadFails_thenFailClosed() {
        doReturn(query).when(entityManager).createNativeQuery(anyString());
        doReturn(query).when(query).setParameter(anyString(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.doThrow(new IllegalStateException("database unavailable"))
                .when(query).getSingleResult();

        assertThatThrownBy(() -> new RootAccessStateReaderImpl(entityManager)
                .read(companyId, rootFolderId))
                .isInstanceOf(br.com.fusionlf.ecm.commons.api.exceptions.BaseException.class)
                .hasMessageContaining("Root access state is unavailable");
    }
}
