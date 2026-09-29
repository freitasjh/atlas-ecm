package br.com.fusionlf.ecm.document.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.document.impl.entity.DocumentVersionEntity;
import jakarta.persistence.TypedQuery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class DocumentVersionRepository extends AbstractRepository<DocumentVersionEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<DocumentVersionEntity> findByDocumentAndNumber(UUID documentId, int versionNumber) {
        TypedQuery<DocumentVersionEntity> query = entityManager.createQuery(
                "SELECT v FROM DocumentVersionEntity v WHERE v.documentId = :docId AND v.versionNumber = :num",
                DocumentVersionEntity.class);
        query.setParameter("docId", documentId);
        query.setParameter("num", versionNumber);
        query.setMaxResults(1);
        return query.getResultList().stream().findFirst();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<String> findDistinctContentHashes(UUID documentId) {
        TypedQuery<String> query = entityManager.createQuery(
                "SELECT DISTINCT v.contentHash FROM DocumentVersionEntity v WHERE v.documentId = :docId",
                String.class);
        query.setParameter("docId", documentId);
        return query.getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public int maxVersionNumber(UUID documentId) {        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT MAX(v.versionNumber) FROM DocumentVersionEntity v WHERE v.documentId = :docId",
                Integer.class);
        query.setParameter("docId", documentId);
        Integer max = query.getSingleResult();
        return max == null ? 0 : max;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<DocumentVersionEntity> findByDocument(UUID documentId, Pageable pageable) {
        TypedQuery<DocumentVersionEntity> query = entityManager.createQuery(
                "SELECT v FROM DocumentVersionEntity v WHERE v.documentId = :docId ORDER BY v.versionNumber DESC",
                DocumentVersionEntity.class);
        query.setParameter("docId", documentId);
        List<DocumentVersionEntity> content = query
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();
        TypedQuery<Long> countQuery = entityManager.createQuery(
                "SELECT COUNT(v) FROM DocumentVersionEntity v WHERE v.documentId = :docId", Long.class);
        countQuery.setParameter("docId", documentId);
        Long total = countQuery.getSingleResult();
        return new PageImpl<>(content, pageable, total == null ? 0 : total);
    }
}
