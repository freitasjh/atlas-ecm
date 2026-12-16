package br.com.fusionlf.ecm.document.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class DocumentRepository extends AbstractRepository<DocumentEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<DocumentEntity> findActiveByIdAndCompany(UUID id, UUID companyId) {
        TypedQuery<DocumentEntity> query = entityManager.createQuery(
                "SELECT d FROM DocumentEntity d WHERE d.id = :id AND d.companyId = :companyId AND d.deletedAt IS NULL",
                DocumentEntity.class);
        query.setParameter("id", id);
        query.setParameter("companyId", companyId);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    /**
     * Persisted company of one document (C-10 batch 7.1): the download
     * audit resolves its company here -- from the persisted result, never
     * from client input and never from a possibly absent/foreign ambient
     * context -- so the audit row satisfies fk_audit_event_company.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<UUID> findCompanyIdById(UUID id) {
        if (id == null) {
            return Optional.empty();
        }
        TypedQuery<UUID> query = entityManager.createQuery(
                "SELECT d.companyId FROM DocumentEntity d WHERE d.id = :id",
                UUID.class);
        query.setParameter("id", id);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    /**
     * Single read point of a metadata lookup target (ADENDO-03 §3.1(5)): tenant-scoped and
     * deliberately <b>without</b> the {@code deleted_at IS NULL} predicate, so a soft-deleted target
     * stays resolvable for the historical reference.
     *
     * <p>Never reuse {@code AbstractRepository.findByIdIncludingDeleted}: that query is native, keys
     * on {@code id} only and would answer a row of another tenant (cross-tenant oracle).</p>
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<DocumentEntity> findByIdAndCompanyIncludingDeleted(UUID id, UUID companyId) {
        TypedQuery<DocumentEntity> query = entityManager.createQuery(
                "SELECT d FROM DocumentEntity d WHERE d.id = :id AND d.companyId = :companyId",
                DocumentEntity.class);
        query.setParameter("id", id);
        query.setParameter("companyId", companyId);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countByType(UUID documentTypeId, UUID companyId) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(d) FROM DocumentEntity d WHERE d.documentTypeId = :typeId AND d.companyId = :companyId AND d.deletedAt IS NULL",
                Long.class);
        query.setParameter("typeId", documentTypeId);
        query.setParameter("companyId", companyId);
        Long total = query.getSingleResult();
        return total == null ? 0 : total;
    }

    /**
     * B7.1 candidate window of the tenant document listing. Candidates are selected by company,
     * live state and business filter only - never by permission - and carry the total order
     * {@code createdAt DESC, id ASC} so consecutive windows of the same snapshot can neither
     * duplicate nor omit a row. The {@code id} tie-breaker keeps the order stable when several
     * documents share the same {@code createdAt}.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<DocumentEntity> findActiveByCompanyWindow(UUID companyId, String q, DocumentStatus status,
                                                          UUID documentTypeId, int offset, int limit) {
        StringBuilder jpql = new StringBuilder(
                "SELECT d FROM DocumentEntity d WHERE d.companyId = :companyId AND d.deletedAt IS NULL");
        if (q != null && !q.isBlank()) {
            jpql.append(" AND LOWER(d.title) LIKE :q");
        }
        if (status != null) {
            jpql.append(" AND d.status = :status");
        }
        if (documentTypeId != null) {
            jpql.append(" AND d.documentTypeId = :typeId");
        }
        jpql.append(" ORDER BY d.createdAt DESC, d.id ASC");

        TypedQuery<DocumentEntity> query = entityManager.createQuery(jpql.toString(), DocumentEntity.class);
        query.setParameter("companyId", companyId);
        bind(query, q, status, documentTypeId);
        return query.setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    /**
     * Existence probe for the candidate budget: is there at least one more candidate after
     * {@code offset}? Lets the caller tell exactly-at-budget from over-budget without scanning a
     * further window.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean hasActiveByCompanyCandidateBeyond(UUID companyId, String q, DocumentStatus status,
                                                      UUID documentTypeId, int offset) {
        return !findActiveByCompanyWindow(companyId, q, status, documentTypeId, offset, 1).isEmpty();
    }

    /**
     * ADR-003 §3.5.4 — native sibling of {@link #findActiveByCompanyWindow(UUID, String,
     * DocumentStatus, UUID, int, int)} for the metadata containment predicate. The tenant,
     * live-state and type cuts stay in the same SQL as the JSONB predicate; the total order
     * {@code created_at DESC, id ASC} keeps consecutive windows duplicate-free and omission-free.
     * The non-metadata JPQL path above is deliberately untouched.
     */
    @SuppressWarnings("unchecked")
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<DocumentEntity> findActiveByCompanyWindowWithMetadata(UUID companyId, String q,
                                                                      DocumentStatus status,
                                                                      UUID documentTypeId,
                                                                      String metadataPredicateJson,
                                                                      int offset, int limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT d.* FROM documents d JOIN document_versions v ON v.id = d.current_version_id "
                        + "WHERE d.company_id = :companyId AND d.deleted_at IS NULL "
                        + "AND d.document_type_id = :documentTypeId "
                        + "AND v.metadata_json @> CAST(:metadataPredicate AS jsonb)");
        if (q != null && !q.isBlank()) {
            sql.append(" AND LOWER(d.title) LIKE :q");
        }
        if (status != null) {
            sql.append(" AND d.status = :status");
        }
        sql.append(" ORDER BY d.created_at DESC, d.id ASC");

        jakarta.persistence.Query query = entityManager.createNativeQuery(sql.toString(), DocumentEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("documentTypeId", documentTypeId);
        query.setParameter("metadataPredicate", metadataPredicateJson);
        bindMetadataWindow(query, q, status);
        return (List<DocumentEntity>) query.setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    /** Existence probe for the metadata candidate budget; reuses the exact window above with limit 1. */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean hasActiveByCompanyCandidateBeyondWithMetadata(UUID companyId, String q,
                                                                 DocumentStatus status,
                                                                 UUID documentTypeId,
                                                                 String metadataPredicateJson,
                                                                 int offset) {
        return !findActiveByCompanyWindowWithMetadata(companyId, q, status, documentTypeId,
                metadataPredicateJson, offset, 1).isEmpty();
    }

    /** B7.1 candidate window of the documents-in-folder listing, same total order. */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<DocumentEntity> findLiveByFolderWindow(UUID companyId, UUID folderId, int offset, int limit) {
        TypedQuery<DocumentEntity> query = entityManager.createQuery(
                "SELECT d FROM DocumentEntity d WHERE d.companyId = :companyId"
                        + " AND d.parentFolderId = :folderId AND d.deletedAt IS NULL"
                        + " ORDER BY d.createdAt DESC, d.id ASC",
                DocumentEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("folderId", folderId);
        return query.setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    /** B7.1 existence probe for the documents-in-folder candidate budget. */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean hasLiveByFolderCandidateBeyond(UUID companyId, UUID folderId, int offset) {
        return !findLiveByFolderWindow(companyId, folderId, offset, 1).isEmpty();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countLiveInSubtree(UUID companyId, List<UUID> folderIds) {
        if (folderIds == null || folderIds.isEmpty()) {
            return 0;
        }
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(d) FROM DocumentEntity d WHERE d.companyId = :companyId AND d.parentFolderId IN :folders AND d.deletedAt IS NULL",
                Long.class);
        query.setParameter("companyId", companyId);
        query.setParameter("folders", folderIds);
        Long total = query.getSingleResult();
        return total == null ? 0 : total;
    }

    private void bind(jakarta.persistence.Query query, String q, DocumentStatus status, UUID typeId) {
        if (q != null && !q.isBlank()) {
            query.setParameter("q", "%" + q.trim().toLowerCase() + "%");
        }
        if (status != null) {
            query.setParameter("status", status);
        }
        if (typeId != null) {
            query.setParameter("typeId", typeId);
        }
    }

    private void bindMetadataWindow(jakarta.persistence.Query query, String q, DocumentStatus status) {
        if (q != null && !q.isBlank()) {
            query.setParameter("q", "%" + q.trim().toLowerCase() + "%");
        }
        if (status != null) {
            query.setParameter("status", status.name());
        }
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<DocumentEntity> findByIds(UUID companyId, java.util.Collection<UUID> ids) {
        if (companyId == null || ids == null || ids.isEmpty()) {
            return List.of();
        }
        TypedQuery<DocumentEntity> query = entityManager.createQuery(
                "SELECT d FROM DocumentEntity d WHERE d.companyId = :companyId AND d.id IN :ids",
                DocumentEntity.class);
        query.setParameter("companyId", companyId);
        query.setParameter("ids", List.copyOf(ids));
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<UUID> findIdsByFolderIds(UUID companyId, List<UUID> folderIds) {
        if (companyId == null || folderIds == null || folderIds.isEmpty()) {
            return List.of();
        }
        TypedQuery<UUID> query = entityManager.createQuery(
                "SELECT d.id FROM DocumentEntity d WHERE d.companyId = :companyId "
                        + "AND d.parentFolderId IN :folders AND d.deletedAt IS NULL",
                UUID.class);
        query.setParameter("companyId", companyId);
        query.setParameter("folders", folderIds);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int resetInheritInDocuments(UUID companyId, java.util.Collection<UUID> ids) {
        if (companyId == null || ids == null || ids.isEmpty()) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE DocumentEntity d SET d.inheritPermissions = true "
                        + "WHERE d.companyId = :companyId AND d.id IN :ids")
                .setParameter("companyId", companyId)
                .setParameter("ids", List.copyOf(ids))
                .executeUpdate();
    }

    // ---------------------------------------------------------------------------
    // C-11 / ADR-001 (RT-005): purge eligibility — ONE frozen predicate (SPEC
    // §5.5 D-D) shared verbatim by batch selection, the dry-run count mirror and
    // the dangling-blob probe of DocumentPurgePortImpl. Resolution
    // TYPE > TENANT > GLOBAL is computed in SQL; the 30-day trash default is
    // the sole fail-closed exception (§3.1): it applies only when NO enabled
    // policy row matches the document at all. All intervals are SQL INTERVALs
    // over timestamptz columns; Java never computes a cutoff.
    // ---------------------------------------------------------------------------

    private static String eligibleFromWhere(boolean tenantScoped) {
        return eligibleFromWhere(tenantScoped, "", false);
    }

    private static String eligibleFromWhere(boolean tenantScoped, String joinClause, boolean dbNow) {
        String nowExpr = dbNow ? "clock_timestamp()" : ":now";
        StringBuilder sql = new StringBuilder(
                " FROM documents d" + joinClause
                        + " WHERE d.deleted_at IS NOT NULL"
                        + " AND d.deleted_at + COALESCE("
                        + " (SELECT p.retention_interval FROM retention_policy p"
                        + "   WHERE p.enabled AND p.scope = 'TYPE'"
                        + "     AND p.company_id = d.company_id AND p.document_type_id = d.document_type_id),"
                        + " (SELECT p.retention_interval FROM retention_policy p"
                        + "   WHERE p.enabled AND p.scope = 'TENANT' AND p.company_id = d.company_id),"
                        + " (SELECT p.retention_interval FROM retention_policy p"
                        + "   WHERE p.enabled AND p.scope = 'GLOBAL'),"
                        + " INTERVAL '30 days') <= " + nowExpr
                        + " AND NOT EXISTS (SELECT 1 FROM legal_hold h"
                        + "   WHERE h.company_id = d.company_id AND h.released_at IS NULL"
                        + "     AND (h.expires_at IS NULL OR h.expires_at > " + nowExpr + ")"
                        + "     AND ((h.resource_type IS NULL AND h.resource_id IS NULL AND h.document_type_id IS NULL)"
                        + "       OR (h.resource_type = 'DOCUMENT' AND h.resource_id = d.id)"
                        + "       OR (h.document_type_id IS NOT NULL AND h.document_type_id = d.document_type_id)))");
        if (tenantScoped) {
            sql.append(" AND d.company_id = :companyId");
        }
        return sql.toString();
    }

    /**
     * Eligible document ids of one purge batch, keyset {@code (deleted_at, id)}
     * (SPEC §5.5 step 1). {@code companyId == null} = global (all tenants).
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    @SuppressWarnings("unchecked")
    public List<UUID> findPurgeEligibleIds(OffsetDateTime now, UUID companyId, int batchLimit) {
        String sql = "SELECT d.id" + eligibleFromWhere(companyId != null)
                + " ORDER BY d.deleted_at ASC, d.id ASC";
        jakarta.persistence.Query query = entityManager.createNativeQuery(sql);
        query.setParameter("now", now);
        if (companyId != null) {
            query.setParameter("companyId", companyId);
        }
        return (List<UUID>) query.setMaxResults(batchLimit).getResultList();
    }

    /** Dry-run mirror of {@link #findPurgeEligibleIds} selection (SPEC §7.2 parity obligation). */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countPurgeEligible(OffsetDateTime now, UUID companyId) {
        String sql = "SELECT COUNT(*)" + eligibleFromWhere(companyId != null);
        jakarta.persistence.Query query = entityManager.createNativeQuery(sql);
        query.setParameter("now", now);
        if (companyId != null) {
            query.setParameter("companyId", companyId);
        }
        Object total = query.getSingleResult();
        return total == null ? 0 : ((Number) total).longValue();
    }

    /**
     * DISTINCT {@code [companyId, contentHash]} pairs of versions of eligible
     * documents (F5) — the population {@code countDanglingBlobs} probes for a
     * missing blob (§5.4 dangling B4 window definition), one row PER HASH
     * (SQL DISTINCT), never one row per version. The eligibility predicate is
     * the SAME builder text as selection/count (no duplication); its clock is
     * SQL {@code clock_timestamp()} because this probe's signature carries no
     * {@code now} parameter — never a Java-computed cutoff (SPEC §5 header).
     * Replaces the unbounded per-version-rows probe.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    @SuppressWarnings("unchecked")
    public List<Object[]> findDistinctPurgeEligibleCompanyHashes(UUID companyId) {
        String sql = "SELECT DISTINCT d.company_id, v.content_hash"
                + eligibleFromWhere(companyId != null,
                        " JOIN document_versions v ON v.document_id = d.id", true);
        jakarta.persistence.Query query = entityManager.createNativeQuery(sql);
        if (companyId != null) {
            query.setParameter("companyId", companyId);
        }
        return (List<Object[]>) query.getResultList();
    }

    /** Frozen step 5 of §5.5: null the RESTRICT pointer before versions go (also flushed by bulk delete). */
    @Transactional(propagation = Propagation.REQUIRED)
    public int nullCurrentVersionForPurge(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return entityManager.createNativeQuery(
                        "UPDATE documents SET current_version_id = NULL WHERE id IN :ids")
                .setParameter("ids", ids)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int deleteByIdsForPurge(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return entityManager.createNativeQuery("DELETE FROM documents WHERE id IN :ids")
                .setParameter("ids", ids)
                .executeUpdate();
    }
}
