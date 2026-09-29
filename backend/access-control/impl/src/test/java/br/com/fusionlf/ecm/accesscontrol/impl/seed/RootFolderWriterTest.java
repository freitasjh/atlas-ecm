package br.com.fusionlf.ecm.accesscontrol.impl.seed;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

/**
 * BE-04: the extracted root writer is the single owner of the {@code folders}
 * root statements. These tests pin the properties the tenant creation path and
 * the ACL seeder both depend on: conflict-safe insert (never duplicates the
 * root), tenant-scoped insert, canonical closed state, and fail-closed close.
 */
@ExtendWith(MockitoExtension.class)
class RootFolderWriterTest {

    private static final UUID COMPANY = UUID.fromString("77000000-0000-4000-8000-000000000001");
    private static final UUID ROOT = UUID.fromString("77000000-0000-4000-8000-000000000002");
    private static final UUID CREATOR_MEMBERSHIP = UUID.fromString("77000000-0000-4000-8000-000000000003");

    @Mock
    private EntityManager entityManager;
    @Mock
    private Query query;

    @Test
    void whenInsertWithoutCreator_thenConflictSafeTenantScopedInsert() {
        doReturn(query).when(entityManager).createNativeQuery(anyString());
        doReturn(query).when(query).setParameter(anyString(), eq(COMPANY));

        new RootFolderWriter(entityManager).insertRootIfAbsent(COMPANY, null);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue())
                .contains("INSERT INTO folders")
                .contains("'ROOT'")
                .contains("WHERE c.id = :companyId")
                .contains("ON CONFLICT (company_id) WHERE code = 'ROOT' DO NOTHING")
                .doesNotContain("EVERYONE");
        verify(query).setParameter("companyId", COMPANY);
    }

    @Test
    void whenInsertWithCreator_thenRequiresActiveMembershipOfSameCompany() {
        doReturn(query).when(entityManager).createNativeQuery(anyString());
        doReturn(query).when(query).setParameter(anyString(), eq(COMPANY));
        doReturn(query).when(query).setParameter("creator", CREATOR_MEMBERSHIP);

        new RootFolderWriter(entityManager).insertRootIfAbsent(COMPANY, CREATOR_MEMBERSHIP);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue())
                .contains("cu.company_id = c.id AND cu.id = :creator")
                .contains("cu.status = 'ACTIVE'")
                .contains("u.status = 'ACTIVE'")
                .contains("ON CONFLICT (company_id) WHERE code = 'ROOT' DO NOTHING");
        verify(query).setParameter("creator", CREATOR_MEMBERSHIP);
    }

    @Test
    void whenFindRootId_thenResolveTheSingleRoot() {
        doReturn(query).when(entityManager)
                .createNativeQuery(contains("SELECT id FROM folders"), eq(UUID.class));
        doReturn(query).when(query).setParameter("companyId", COMPANY);
        doReturn(List.of(ROOT)).when(query).getResultList();

        assertThat(new RootFolderWriter(entityManager).findRootId(COMPANY)).isEqualTo(ROOT);
    }

    @Test
    void whenFindRootIdWithoutUniqueRoot_thenFailClosed() {
        doReturn(query).when(entityManager)
                .createNativeQuery(contains("SELECT id FROM folders"), eq(UUID.class));
        doReturn(query).when(query).setParameter("companyId", COMPANY);
        doReturn(List.of()).when(query).getResultList();

        assertThatThrownBy(() -> new RootFolderWriter(entityManager).findRootId(COMPANY))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("exactly one root");
    }

    @Test
    void whenCloseRoot_thenCanonicalPathAndNoInheritance() {
        doReturn(query).when(entityManager).createNativeQuery(anyString());
        doReturn(query).when(query).setParameter(anyString(), eq(ROOT));
        doReturn(query).when(query).setParameter("companyId", COMPANY);
        doReturn(1).when(query).executeUpdate();

        new RootFolderWriter(entityManager).closeRoot(COMPANY, ROOT);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager, atLeastOnce()).createNativeQuery(sql.capture());
        assertThat(sql.getValue())
                .contains("UPDATE folders")
                .contains("path = '/' || id || '/'")
                .contains("inherit_permissions = FALSE")
                .contains("code = 'ROOT'");
    }

    @Test
    void whenCloseRootOfAnotherCompany_thenFailClosed() {
        doReturn(query).when(entityManager).createNativeQuery(anyString());
        doReturn(query).when(query).setParameter(anyString(), eq(ROOT));
        doReturn(query).when(query).setParameter("companyId", COMPANY);
        doReturn(0).when(query).executeUpdate();

        assertThatThrownBy(() -> new RootFolderWriter(entityManager).closeRoot(COMPANY, ROOT))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("root");
    }
}
