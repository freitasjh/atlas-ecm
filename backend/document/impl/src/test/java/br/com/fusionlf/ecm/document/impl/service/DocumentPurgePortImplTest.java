package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgeResult;
import br.com.fusionlf.ecm.document.impl.entity.ContentEntity;
import br.com.fusionlf.ecm.document.impl.repository.ContentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentLockRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentVersionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * RT-005 unit proof of the frozen §5.5/D-D batch order on the real impl bean
 * with repository/storage doubles: lock before versions, current_version
 * nulled before versions, ref_count never decremented, shared-hash survival,
 * and the count mirror sharing the selection fake (parity is IT-proven over
 * the SQL predicate in RetentionPolicyIT (d)).
 */
@ExtendWith(MockitoExtension.class)
class DocumentPurgePortImplTest {

    private static final UUID COMPANY = UUID.fromString("50000000-0000-4000-8000-000000000001");
    private static final UUID DOC = UUID.fromString("50000000-0000-4000-8000-0000000000d1");
    private static final String HASH = "a".repeat(64);
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-15T12:00:00Z");

    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private DocumentVersionRepository versionRepository;
    @Mock
    private DocumentLockRepository lockRepository;
    @Mock
    private ContentRepository contentRepository;
    @Mock
    private ContentStorage storage;

    private DocumentPurgePortImpl impl;

    @BeforeEach
    void setUp() {
        impl = new DocumentPurgePortImpl(documentRepository, versionRepository,
                lockRepository, contentRepository, storage);
    }

    private ContentEntity content(int refCount, String key) {
        ContentEntity entity = new ContentEntity();
        entity.setCompanyId(COMPANY);
        entity.setContentHash(HASH);
        entity.setRefCount(refCount);
        entity.setStorageKey(key);
        return entity;
    }

    @Test
    @DisplayName("conditional delete wins: lock and current_version before versions, contents row deleted BEFORE binary, refcount never decremented (F4)")
    void whenExclusiveHash_thenDeletesInFrozenOrderWithoutDecrement() {
        when(documentRepository.findPurgeEligibleIds(NOW, COMPANY, 500)).thenReturn(List.of(DOC));
        when(versionRepository.findDistinctCompanyHashesByDocuments(List.of(DOC)))
                .thenReturn(List.<Object[]>of(new Object[]{COMPANY, HASH}));
        when(lockRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(1);
        when(versionRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(2);
        when(documentRepository.deleteByIdsForPurge(List.of(DOC))).thenReturn(1);
        when(contentRepository.findByCompanyAndHash(COMPANY, HASH))
                .thenReturn(Optional.of(content(0, "contents-key")));
        when(storage.exists(COMPANY, "contents-key")).thenReturn(true);
        when(contentRepository.deleteByCompanyAndHashForPurge(COMPANY, HASH)).thenReturn(1);

        DocumentPurgeResult result = impl.purgeDeletedBatch(NOW, COMPANY, 500);

        assertThat(result).isEqualTo(new DocumentPurgeResult(1, 2, 1, 1, 1));
        InOrder order = inOrder(documentRepository, lockRepository, versionRepository,
                contentRepository, storage);
        order.verify(documentRepository).nullCurrentVersionForPurge(List.of(DOC));
        order.verify(lockRepository).deleteByDocumentsForPurge(List.of(DOC));
        order.verify(versionRepository).deleteByDocumentsForPurge(List.of(DOC));
        order.verify(documentRepository).deleteByIdsForPurge(List.of(DOC));
        order.verify(contentRepository).deleteByCompanyAndHashForPurge(COMPANY, HASH);
        order.verify(storage).delete(COMPANY, "contents-key");
        verify(contentRepository, never()).decrementRefCount(any(), any());
        verify(contentRepository, never()).incrementRefCount(any(), any());
    }

    @Test
    @DisplayName("conditional delete loses the race (row changed under us): blob kept, nothing counted (F4)")
    void whenConditionalDeleteLoses_thenBlobKept() {
        when(documentRepository.findPurgeEligibleIds(NOW, COMPANY, 500)).thenReturn(List.of(DOC));
        when(versionRepository.findDistinctCompanyHashesByDocuments(List.of(DOC)))
                .thenReturn(List.<Object[]>of(new Object[]{COMPANY, HASH}));
        when(lockRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(0);
        when(versionRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(1);
        when(documentRepository.deleteByIdsForPurge(List.of(DOC))).thenReturn(1);
        when(contentRepository.findByCompanyAndHash(COMPANY, HASH))
                .thenReturn(Optional.of(content(0, "contents-key")));
        when(contentRepository.deleteByCompanyAndHashForPurge(COMPANY, HASH)).thenReturn(0);

        DocumentPurgeResult result = impl.purgeDeletedBatch(NOW, COMPANY, 500);

        assertThat(result).isEqualTo(new DocumentPurgeResult(1, 1, 0, 0, 0));
        verify(storage, never()).delete(any(), any());
    }

    @Test
    @DisplayName("shared-hash branch ref>0: conditional delete never matches, blob kept, refcount untouched (F4)")
    void whenRefCountPositive_thenKeepsBinaryAndRow() {
        when(documentRepository.findPurgeEligibleIds(NOW, COMPANY, 500)).thenReturn(List.of(DOC));
        when(versionRepository.findDistinctCompanyHashesByDocuments(List.of(DOC)))
                .thenReturn(List.<Object[]>of(new Object[]{COMPANY, HASH}));
        when(lockRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(0);
        when(versionRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(1);
        when(documentRepository.deleteByIdsForPurge(List.of(DOC))).thenReturn(1);
        when(contentRepository.findByCompanyAndHash(COMPANY, HASH))
                .thenReturn(Optional.of(content(1, "contents-key")));
        when(contentRepository.deleteByCompanyAndHashForPurge(COMPANY, HASH)).thenReturn(0);

        DocumentPurgeResult result = impl.purgeDeletedBatch(NOW, COMPANY, 500);

        assertThat(result).isEqualTo(new DocumentPurgeResult(1, 1, 0, 0, 0));
        verify(storage, never()).delete(any(), any());
        verify(contentRepository, never()).decrementRefCount(any(), any());
    }

    @Test
    @DisplayName("remaining version survives: conditional delete never matches, blob kept (F4)")
    void whenRemainingVersion_thenKeepsBinaryAndRow() {
        when(documentRepository.findPurgeEligibleIds(NOW, COMPANY, 500)).thenReturn(List.of(DOC));
        when(versionRepository.findDistinctCompanyHashesByDocuments(List.of(DOC)))
                .thenReturn(List.<Object[]>of(new Object[]{COMPANY, HASH}));
        when(lockRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(0);
        when(versionRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(1);
        when(documentRepository.deleteByIdsForPurge(List.of(DOC))).thenReturn(1);
        when(contentRepository.findByCompanyAndHash(COMPANY, HASH))
                .thenReturn(Optional.of(content(0, "contents-key")));
        when(contentRepository.deleteByCompanyAndHashForPurge(COMPANY, HASH)).thenReturn(0);

        DocumentPurgeResult result = impl.purgeDeletedBatch(NOW, COMPANY, 500);

        assertThat(result).isEqualTo(new DocumentPurgeResult(1, 1, 0, 0, 0));
        verify(storage, never()).delete(any(), any());
        verify(contentRepository, never()).decrementRefCount(any(), any());
    }

    @Test
    @DisplayName("no eligible rows (not deleted / interval not reached — SQL predicate): zero no-op, nothing touched")
    void whenNoEligible_thenZeroAndNoDeletes() {
        when(documentRepository.findPurgeEligibleIds(NOW, COMPANY, 500)).thenReturn(List.of());

        DocumentPurgeResult result = impl.purgeDeletedBatch(NOW, COMPANY, 500);

        assertThat(result).isEqualTo(DocumentPurgeResult.ZERO);
        verify(versionRepository, never()).deleteByDocumentsForPurge(any());
        verify(lockRepository, never()).deleteByDocumentsForPurge(any());
        verify(documentRepository, never()).deleteByIdsForPurge(any());
        verify(storage, never()).delete(any(), any());
    }

    @Test
    @DisplayName("count parity: countPurgable delegates to the same selection predicate as the batch")
    void countMirrorSharesPredicate() {
        lenient().when(documentRepository.countPurgeEligible(NOW, COMPANY)).thenReturn(3L);

        assertThat(impl.countPurgable(NOW, COMPANY)).isEqualTo(3L);
        verify(documentRepository).countPurgeEligible(NOW, COMPANY);
        verify(documentRepository, never()).findPurgeEligibleIds(any(), any(), anyInt());
    }

    @Test
    @DisplayName("missing blob (idempotent re-run world): contents row still deleted, binariesDeleted counts only real removals")
    void whenBinaryAbsent_thenRowDeletedButBinaryNotCounted() {
        when(documentRepository.findPurgeEligibleIds(NOW, COMPANY, 500)).thenReturn(List.of(DOC));
        when(versionRepository.findDistinctCompanyHashesByDocuments(List.of(DOC)))
                .thenReturn(List.<Object[]>of(new Object[]{COMPANY, HASH}));
        when(lockRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(0);
        when(versionRepository.deleteByDocumentsForPurge(List.of(DOC))).thenReturn(1);
        when(documentRepository.deleteByIdsForPurge(List.of(DOC))).thenReturn(1);
        when(contentRepository.findByCompanyAndHash(COMPANY, HASH))
                .thenReturn(Optional.of(content(0, "contents-key")));
        when(storage.exists(COMPANY, "contents-key")).thenReturn(false);
        when(contentRepository.deleteByCompanyAndHashForPurge(COMPANY, HASH)).thenReturn(1);

        DocumentPurgeResult result = impl.purgeDeletedBatch(NOW, COMPANY, 500);

        assertThat(result).isEqualTo(new DocumentPurgeResult(1, 1, 0, 1, 0));
        verify(storage).delete(COMPANY, "contents-key");
    }

    @Test
    @DisplayName("dangling probe reads DISTINCT (company,hash) pairs only: one exists() per distinct hash (F5)")
    void countDanglingUsesDistinctPairs() {
        when(documentRepository.findDistinctPurgeEligibleCompanyHashes(COMPANY)).thenReturn(List.of(
                new Object[]{COMPANY, HASH},
                new Object[]{COMPANY, "b".repeat(64)}));
        when(contentRepository.findByCompanyAndHash(COMPANY, HASH))
                .thenReturn(Optional.of(content(0, "contents-key")));
        when(storage.exists(COMPANY, "contents-key")).thenReturn(false);
        when(contentRepository.findByCompanyAndHash(COMPANY, "b".repeat(64)))
                .thenReturn(Optional.empty());

        assertThat(impl.countDanglingBlobs(COMPANY)).isEqualTo(2L);
        verify(documentRepository).findDistinctPurgeEligibleCompanyHashes(COMPANY);
    }

    @Test
    @DisplayName("batchLimit <= 0 is a zero no-op (orchestrator guard)")
    void whenLimitNonPositive_thenZero() {
        assertThat(impl.purgeDeletedBatch(NOW, COMPANY, 0)).isEqualTo(DocumentPurgeResult.ZERO);
        verify(documentRepository, never()).findPurgeEligibleIds(any(), any(), anyInt());
    }
}
