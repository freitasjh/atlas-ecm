package br.com.fusionlf.ecm.accesscontrol.impl.seed;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class RootGrantSeederImplTest {

    @Mock
    private EntityManager entityManager;
    @Mock
    private Query countQuery;
    @Mock
    private Query rootQuery;

    private final UUID companyId = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private final UUID creatorCompanyUserId = UUID.fromString("10000000-0000-4000-8000-000000000002");
    private final UUID rootFolderId = UUID.fromString("10000000-0000-4000-8000-000000000003");

    private RootFolderWriter rootFolderWriter() {
        return new RootFolderWriter(entityManager);
    }

    private void stubValidationCounts(long... counts) {
        doReturn(countQuery).when(entityManager).createNativeQuery(anyString());
        doReturn(countQuery).when(countQuery).setParameter(anyString(), any());
        AtomicInteger index = new AtomicInteger();
        doAnswer(invocation -> counts[Math.min(index.getAndIncrement(), counts.length - 1)])
                .when(countQuery).getSingleResult();
    }

    private void stubUpdates(int... updates) {
        AtomicInteger index = new AtomicInteger();
        doAnswer(invocation -> updates[Math.min(index.getAndIncrement(), updates.length - 1)])
                .when(countQuery).executeUpdate();
    }

    private void stubRootLookup() {
        doReturn(rootQuery).when(entityManager)
                .createNativeQuery(contains("SELECT id FROM folders"), eq(UUID.class));
        doReturn(rootQuery).when(rootQuery).setParameter(anyString(), any());
        doReturn(List.of(rootFolderId)).when(rootQuery).getResultList();
    }

    @Test
    void whenSeedRoot_thenCloseRootAndGrantActiveAdminsAndCreator() {
        stubValidationCounts(1L, 2L);
        stubUpdates(0, 1, 2, 1);
        stubRootLookup();

        new RootGrantSeederImpl(entityManager, rootFolderWriter()).seedRoot(companyId, creatorCompanyUserId);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager, atLeast(4)).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getAllValues())
                .anyMatch(sql -> sql.contains("INSERT INTO folders"))
                .anyMatch(sql -> sql.contains("inherit_permissions = FALSE"))
                .anyMatch(sql -> sql.contains("ROOT_SEEDER"))
                .anyMatch(sql -> sql.contains("ON CONFLICT"));
        verify(rootQuery).getResultList();
        verify(countQuery, times(2)).getSingleResult();
    }

    /**
     * BE-03 / ADR-024. The old assertion ("no seeder ever creates an EVERYONE grant") fossilised the
     * pre-ADR-024 behaviour. The property that matters now is the SHAPE of the baseline: an
     * EVERYONE grant at WRITE on the ROOT alone, with the system origin. MANAGE for EVERYONE is never
     * produced (the root is only meant to be readable/creatable by every member, never manageable).
     */
    @Test
    void whenSeedRoot_thenSeedRootBaselineWithWriteLevelAndSystemOrigin() {
        stubValidationCounts(1L, 2L);
        stubUpdates(0, 1, 2, 1);
        stubRootLookup();

        new RootGrantSeederImpl(entityManager, rootFolderWriter()).seedRoot(companyId, creatorCompanyUserId);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager, atLeast(4)).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getAllValues())
                .anySatisfy(sql -> {
                    assertThat(sql).contains("INSERT INTO node_grant");
                    assertThat(sql).contains("'ROOT_BASELINE'");
                    assertThat(sql).contains("TRUE, 2");
                    assertThat(sql).contains("f.code = 'ROOT'");
                    assertThat(sql).contains("ON CONFLICT");
                })
                .noneMatch(sql -> sql.contains("TRUE, 4"));
    }

    @Test
    void whenSeedRootBaseline_thenUpsertOnTheRootIsWrittenOnce() {
        doReturn(countQuery).when(entityManager).createNativeQuery(anyString());
        doReturn(countQuery).when(countQuery).setParameter(anyString(), any());
        doReturn(1).when(countQuery).executeUpdate();

        new RootGrantSeederImpl(entityManager, rootFolderWriter()).seedRootBaseline(companyId, rootFolderId);
        new RootGrantSeederImpl(entityManager, rootFolderWriter()).seedRootBaseline(companyId, rootFolderId);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager, times(2)).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getAllValues())
                .allSatisfy(sql -> {
                    assertThat(sql).contains("'ROOT_BASELINE'");
                    assertThat(sql).contains("TRUE, 2");
                    assertThat(sql).contains("ON CONFLICT (resource_type, resource_id) "
                            + "WHERE subject_everyone DO NOTHING");
                    assertThat(sql).contains("f.code = 'ROOT'");
                });
    }

    @Test
    void whenSeedRootBaselineWithNullRoot_thenFailClosedBeforeWriting() {
        assertThatThrownBy(() -> new RootGrantSeederImpl(entityManager, rootFolderWriter())
                .seedRootBaseline(companyId, null))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("rootFolderId");

        verify(entityManager, never()).createNativeQuery(anyString());
    }

    @Test
    void whenSeedRootWithMissingCreator_thenFailBeforeCreatingRoot() {
        stubValidationCounts(0L);

        assertThatThrownBy(() -> new RootGrantSeederImpl(entityManager, rootFolderWriter())
                .seedRoot(companyId, creatorCompanyUserId))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("creator");

        verify(entityManager, never()).createNativeQuery(contains("INSERT INTO folders"), eq(UUID.class));
    }

    @Test
    void whenSeedRootWithMissingActiveAdmin_thenFailBeforeCreatingRoot() {
        stubValidationCounts(1L, 0L);

        assertThatThrownBy(() -> new RootGrantSeederImpl(entityManager, rootFolderWriter())
                .seedRoot(companyId, creatorCompanyUserId))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("administrator");

        verify(entityManager, never()).createNativeQuery(contains("INSERT INTO folders"), eq(UUID.class));
    }

    @Test
    void whenSeedRootWithCrossCompanyCreator_thenFailClosed() {
        stubValidationCounts(0L);

        assertThatThrownBy(() -> new RootGrantSeederImpl(entityManager, rootFolderWriter())
                .seedRoot(companyId, creatorCompanyUserId))
                .isInstanceOf(DomainException.class);

        verify(entityManager, never()).createNativeQuery(contains("INSERT INTO node_grant"), anyString());
    }

    @Test
    void whenSeedExistingRoot_thenPreserveManualGrantsAndUseConflictIdempotency() {
        stubValidationCounts(1L, 1L, 1L, 1L);
        stubUpdates(1, 1, 1, 1, 1, 1);

        new RootGrantSeederImpl(entityManager, rootFolderWriter())
                .seedRoot(companyId, rootFolderId, creatorCompanyUserId);
        new RootGrantSeederImpl(entityManager, rootFolderWriter())
                .seedRoot(companyId, rootFolderId, creatorCompanyUserId);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager, atLeast(10)).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getAllValues())
                .anyMatch(sql -> sql.contains("DO UPDATE SET level = 4"))
                .noneMatch(sql -> sql.contains("DELETE"));
    }

    @Test
    void whenSeedExistingRootWithWrongCompany_thenFailClosed() {
        stubValidationCounts(1L, 1L);
        stubUpdates(0);

        assertThatThrownBy(() -> new RootGrantSeederImpl(entityManager, rootFolderWriter())
                .seedRoot(companyId, rootFolderId, creatorCompanyUserId))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("root");
    }

    @Test
    void whenSeedRootSucceeds_thenLogOnlySafeOperationalMetadata(CapturedOutput output) {
        stubValidationCounts(1L, 2L);
        stubUpdates(0, 1, 2, 1);
        stubRootLookup();

        new RootGrantSeederImpl(entityManager, rootFolderWriter()).seedRoot(companyId, creatorCompanyUserId);

        assertThat(output.getOut())
                .contains("Root seed completed companyId=" + companyId
                        + " rootId=" + rootFolderId
                        + " activeAdminCount=2")
                .doesNotContain(creatorCompanyUserId.toString())
                .doesNotContainIgnoringCase("email")
                .doesNotContainIgnoringCase("token")
                .doesNotContainIgnoringCase("password")
                .doesNotContainIgnoringCase("payload");
    }

    @Test
    void whenSeedRootFailsAfterRootInsert_thenPropagatesDomainFailureWithoutSuccessLog(CapturedOutput output) {
        stubValidationCounts(1L, 1L);
        stubUpdates(0, 1, 0);
        stubRootLookup();

        assertThatThrownBy(() -> new RootGrantSeederImpl(entityManager, rootFolderWriter())
                .seedRoot(companyId, creatorCompanyUserId))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("administrator");

        assertThat(output.getAll()).doesNotContain("Root seed completed");
    }
}
