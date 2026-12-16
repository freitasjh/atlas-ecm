package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgePort;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgeResult;
import br.com.fusionlf.ecm.document.impl.entity.ContentEntity;
import br.com.fusionlf.ecm.document.impl.repository.ContentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentLockRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.DocumentVersionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * C-11/RT-005 implementation of {@link DocumentPurgePort} (SPEC §5.5/D-D):
 * one batch = one {@code REQUIRES_NEW} transaction on this bean (the bean is
 * the {@code DocumentPurgePort} proxy callers inject, so the annotation holds
 * cross-bean — the orchestrator RT-007 never wraps it in an ambient tx).
 *
 * <p>Frozen order (§5.5 steps as renumbered in TASKS RT-005 D-D):
 * <ol>
 *   <li>select eligible ids (SQL predicate: resolution TYPE&gt;TENANT&gt;GLOBAL,
 *       30d trash default, hold exclusion);</li>
 *   <li>collect distinct {@code (company_id, content_hash)} of the batch;</li>
 *   <li>null {@code documents.current_version_id} (RESTRICT deferrable) — flush
 *       (bulk update) before versions, then delete {@code document_lock} rows
 *       (base_version_id RESTRICT) before versions;</li>
 *   <li>delete versions, then documents;</li>
 *   <li>per distinct hash (F4): read {@code storage_key} (no lock), then ONE
 *       conditional contents DELETE ({@code ref_count=0 AND NOT EXISTS} live
 *       version, predicates re-evaluated under the row lock); the binary via
 *       {@code ContentStorage.delete(companyId, contents.storage_key)} — always
 *       the contents key — runs ONLY when that DELETE returned 1. Strictly
 *       better than the old read-then-delete sequence (a concurrent increment
 *       can no longer slip between the check and the delete). ACCEPTED
 *       RESIDUAL WINDOW: a concurrent upload of the identical hash that
 *       recreates the contents row (INSERT ... ON CONFLICT) after our row
 *       delete committed but before our blob delete can still dangle; the
 *       dangling probe counts it on the next run and a re-upload self-heals
 *       the deterministic key.</li>
 * </ol>
 * {@code ref_count} is READ here and NEVER decremented: soft-delete already
 * decremented once per distinct hash. Children check (verified against the
 * FK catalog): only {@code document_versions.document_id} and
 * {@code document_lock.document_id} reference {@code documents}; folders
 * reference documents never ({@code documents.parent_folder_id} points at
 * folders), so step 4 leaves no orphan.
 */
@Service
public class DocumentPurgePortImpl implements DocumentPurgePort {

    private static final Logger log = LoggerFactory.getLogger(DocumentPurgePortImpl.class);

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentLockRepository lockRepository;
    private final ContentRepository contentRepository;
    private final ContentStorage storage;

    public DocumentPurgePortImpl(DocumentRepository documentRepository,
                                 DocumentVersionRepository versionRepository,
                                 DocumentLockRepository lockRepository,
                                 ContentRepository contentRepository,
                                 ContentStorage storage) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.lockRepository = lockRepository;
        this.contentRepository = contentRepository;
        this.storage = storage;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DocumentPurgeResult purgeDeletedBatch(OffsetDateTime now, UUID companyId, int batchLimit) {
        Objects.requireNonNull(now, "now");
        if (batchLimit <= 0) {
            return DocumentPurgeResult.ZERO;
        }

        // Step 1 — eligible ids (SQL resolution + hold exclusion).
        List<UUID> ids = documentRepository.findPurgeEligibleIds(now, companyId, batchLimit);
        if (ids.isEmpty()) {
            return DocumentPurgeResult.ZERO;
        }

        // Step 2 (collect) — distinct (company_id, content_hash) of the batch's versions.
        record HashRef(UUID companyId, String hash) {
        }
        Set<HashRef> distinct = new HashSet<>();
        for (Object[] row : versionRepository.findDistinctCompanyHashesByDocuments(ids)) {
            distinct.add(new HashRef(rowCompany(row, 0), rowHash(row, 1)));
        }

        // Step 5 — null current_version_id (RESTRICT deferrable) BEFORE versions.
        documentRepository.nullCurrentVersionForPurge(ids);

        // Step 6 — locks BEFORE versions (base_version_id RESTRICT).
        long locksDeleted = lockRepository.deleteByDocumentsForPurge(ids);

        // Step 7 — versions, then documents.
        long versionsDeleted = versionRepository.deleteByDocumentsForPurge(ids);
        long documentsDeleted = documentRepository.deleteByIdsForPurge(ids);

        // Step 3 (D-D, after rows are gone in this tx): surviving-reference
        // probe must run post-version-delete, so it lives here — the frozen
        // numbering puts binaries at step 3 of the category order
        // (binarios -> documents), executed exactly once the batch's own
        // versions no longer mask the probe.
        // F4 frozen sequence: (1) SELECT storage_key (no lock); (2) ONE
        // conditional DELETE (ref_count=0 AND NOT EXISTS live version —
        // re-evaluated atomically under the row lock vs a concurrent
        // increment tx); (3) storage.delete ONLY when deleted==1.
        long contentsDeleted = 0;
        long binariesDeleted = 0;
        for (HashRef ref : distinct) {
            ContentEntity content = contentRepository
                    .findByCompanyAndHash(ref.companyId(), ref.hash())
                    .orElse(null);
            if (content == null) {
                continue;
            }
            int deleted = contentRepository.deleteByCompanyAndHashForPurge(
                    ref.companyId(), ref.hash());
            if (deleted != 1) {
                continue; // race lost (shared ref / surviving version): keep blob + row
            }
            contentsDeleted++;
            boolean existed = storage.exists(ref.companyId(), content.getStorageKey());
            storage.delete(ref.companyId(), content.getStorageKey());
            if (existed) {
                binariesDeleted++;
            }
        }

        log.info("doc_purge_batch company={} documents={} versions={} locks={} contents={} binaries={}",
                companyId, documentsDeleted, versionsDeleted, locksDeleted, contentsDeleted, binariesDeleted);
        return new DocumentPurgeResult(documentsDeleted, versionsDeleted, locksDeleted,
                contentsDeleted, binariesDeleted);
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countPurgable(OffsetDateTime now, UUID companyId) {
        Objects.requireNonNull(now, "now");
        return documentRepository.countPurgeEligible(now, companyId);
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countDanglingBlobs(UUID companyId) {
        // No Java clock here (SPEC §5): the repository predicate evaluates
        // clock_timestamp() in SQL (the signature carries no `now` parameter).
        // F5: the repository returns DISTINCT (company, hash) pairs in SQL —
        // one row per hash, never one row per version — so this loop costs
        // one exists() per distinct hash, not per version row.
        long dangling = 0;
        for (Object[] row : documentRepository.findDistinctPurgeEligibleCompanyHashes(companyId)) {
            UUID rowCompany = rowCompany(row, 0);
            String hash = rowHash(row, 1);
            ContentEntity content = contentRepository.findByCompanyAndHash(rowCompany, hash).orElse(null);
            if (content == null || !storage.exists(rowCompany, content.getStorageKey())) {
                dangling++;
            }
        }
        return dangling;
    }

    private static UUID rowCompany(Object[] row, int index) {
        Object value = row[index];
        return value instanceof UUID uuid ? uuid : UUID.fromString(String.valueOf(value));
    }

    private static String rowHash(Object[] row, int index) {
        return String.valueOf(row[index]);
    }
}
