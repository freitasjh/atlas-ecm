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

    /**
     * The pin of the reader side of the P0 {@code acl-root-everyone-permissao-perdida} invariant.
     *
     * <p>This predicate is the WHOLE reason a tenant dies: it is the only thing that says
     * "EVERYONE never counts as a valid MANAGE on the root", and the writer now refuses to produce
     * the state it rejects. Relaxing it silently makes {@code ROOT_REPAIR_REQUIRED} decorative and
     * reopens full public self-exposure of the tenant, so the two fragments are asserted whole -
     * a single missing {@code FALSE}, a dropped {@code = 'ACTIVE'} or a widened OR branch turns
     * this red even though the query would still return a number.</p>
     *
     * <p>Do not "simplify" this predicate to make the test shorter. The full end-to-end proof that
     * a root with only an {@code EVERYONE} MANAGE answers 503 lives in
     * {@code RootEveryoneLockoutIT}; this is the unit-level lock on the sentence that produces it.</p>
     */
    @Test
    void whenReadPredicateIsInspected_thenEveryoneAndInactiveSubjectsNeverCount() {
        doReturn(query).when(entityManager).createNativeQuery(anyString());
        doReturn(query).when(query).setParameter(anyString(), org.mockito.ArgumentMatchers.any());
        doReturn(1L).when(query).getSingleResult();

        new RootAccessStateReaderImpl(entityManager).read(companyId, rootFolderId);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue())
                .as("EVERYONE is never a valid MANAGE carrier on the root")
                .contains("AND g.subject_everyone = FALSE")
                .contains("g.subject_user_id IS NOT NULL", "g.subject_group_id IS NULL",
                        "cu.status = 'ACTIVE'", "u.status = 'ACTIVE'",
                        "g.subject_user_id IS NULL", "g.subject_group_id IS NOT NULL",
                        "og.status = 'ACTIVE'")
                .contains("f.code = 'ROOT'")
                .contains("g.level = 4");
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
