package br.com.fusionlf.ecm.document.impl.repository;

import br.com.fusionlf.ecm.document.impl.entity.DocumentLockEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentLockRepositoryTest {

    @Mock
    private EntityManager entityManager;
    @Mock
    private Query query;
    @Mock
    private TypedQuery<DocumentLockEntity> entityQuery;
    @Mock
    private TypedQuery<UUID> uuidQuery;

    private DocumentLockRepository repository;

    private final UUID documentId = UUID.randomUUID();
    private final UUID companyId = UUID.randomUUID();
    private final UUID holderId = UUID.randomUUID();
    private final UUID token = UUID.randomUUID();
    private final UUID baseVersionId = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-12-16T12:00:00Z");

    @BeforeEach
    void setUp() {
        repository = new DocumentLockRepository(entityManager);
    }

    @Test
    @DisplayName("insert is atomic on document_id: ON CONFLICT DO NOTHING returns affected rows")
    void whenInsertIfAbsent_thenConflictIsIgnoredInDatabase() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.executeUpdate()).thenReturn(0);

        int inserted = repository.insertIfAbsent(lock());

        assertThat(inserted).isZero();
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue()).contains("INSERT INTO document_lock")
                .containsPattern("(?is)ON\\s+CONFLICT\\s*\\(\\s*document_id\\s*\\)\\s+DO\\s+NOTHING");
        verify(query).setParameter("documentId", documentId);
        verify(query).setParameter("companyId", companyId);
        verify(query).setParameter("acquiredAt", Timestamp.from(now));
    }

    @Test
    @DisplayName("renew, takeover and delete are conditional on token (and expiry for takeover)")
    void whenCasWrites_thenTokenAndExpiryAreInWhereClause() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.executeUpdate()).thenReturn(1);

        assertThat(repository.renew(documentId, token, holderId, now.plusSeconds(60))).isTrue();
        assertThat(repository.takeOver(documentId, token, holderId, UUID.randomUUID(), baseVersionId,
                "note", now, now.plusSeconds(60), now)).isTrue();
        assertThat(repository.deleteByDocumentAndToken(documentId, token)).isTrue();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager, org.mockito.Mockito.times(3)).createNativeQuery(sql.capture());
        assertThat(sql.getAllValues().get(0)).contains("lock_token = :lockToken")
                .contains("holder_company_user_id = :holderCompanyUserId");
        assertThat(sql.getAllValues().get(1)).contains("lock_token = :previousToken")
                .contains("expires_at <= :now");
        assertThat(sql.getAllValues().get(2)).contains("DELETE FROM document_lock")
                .contains("lock_token = :lockToken");
        verify(query).setParameter("previousToken", token);
    }

    @Test
    @DisplayName("active holder lookup is tenant scoped and compares expiry on the server")
    void whenFindActiveHolder_thenTenantAndExpiryBound() {
        when(entityManager.createQuery(anyString(), eq(UUID.class))).thenReturn(uuidQuery);
        when(uuidQuery.setParameter(anyString(), any())).thenReturn(uuidQuery);
        when(uuidQuery.getResultList()).thenReturn(List.of(holderId));

        Optional<UUID> found = repository.findActiveHolder(documentId, companyId, now);

        assertThat(found).contains(holderId);
        ArgumentCaptor<String> jpql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createQuery(jpql.capture(), eq(UUID.class));
        assertThat(jpql.getValue()).contains("companyId").contains("expiresAt > :now");
        verify(uuidQuery).setParameter("now", now);
        verify(uuidQuery).setMaxResults(1);
    }

    @Test
    @DisplayName("lock read is keyed by document and tenant, never by document alone")
    void whenFindByDocumentAndCompany_thenScopedToTenant() {
        DocumentLockEntity entity = lock();
        when(entityManager.createQuery(anyString(), eq(DocumentLockEntity.class))).thenReturn(entityQuery);
        when(entityQuery.setParameter(anyString(), any())).thenReturn(entityQuery);
        when(entityQuery.getResultList()).thenReturn(List.of(entity));

        assertThat(repository.findByDocumentAndCompany(documentId, companyId)).contains(entity);
        verify(entityQuery).setParameter("documentId", documentId);
        verify(entityQuery).setParameter("companyId", companyId);
    }

    private DocumentLockEntity lock() {
        DocumentLockEntity entity = new DocumentLockEntity();
        entity.setDocumentId(documentId);
        entity.setCompanyId(companyId);
        entity.setHolderCompanyUserId(holderId);
        entity.setLockToken(token);
        entity.setBaseVersionId(baseVersionId);
        entity.setComment("note");
        entity.setAcquiredAt(now);
        entity.setExpiresAt(now.plusSeconds(60));
        return entity;
    }
}
