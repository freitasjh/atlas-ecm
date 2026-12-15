package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.DocumentDownloadAuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Audited-download boundary (COV-008, ADR-002 section 3.4): the ONLY place a
 * download writes its proof. It runs in its own short WRITE transaction
 * (REQUIRED, never the SUPPORTS/readOnly transaction of {@code openContent} and
 * never the pre-load {@code ContentDownloaded} event as proof). The controller
 * calls it after the content stream opened successfully and only hands the
 * stream to the response when this method returned -- i.e. after the audit
 * COMMIT -- so no byte is ever delivered without its row. A recorder failure
 * propagates as {@code AuditUnavailableException} (503); the caller closes the
 * stream and answers 503 with zero content bytes.
 *
 * <p>C-10 batch 7.1: impl of the {@code audit/api} port -- controllers depend
 * on the API only. The draft carries {@code companyId} as the persisted
 * resource company (resolved by the caller from the document/version
 * result, never from client input) so the row satisfies
 * {@code fk_audit_event_company} even when the ambient context is absent or
 * belongs to another scope; actor/IP enrichment still comes from the
 * ambient context inside the recorder.</p>
 */
@Service
public class DocumentDownloadAuditServiceImpl implements DocumentDownloadAuditService {

    private final AuditRecorder auditRecorder;

    public DocumentDownloadAuditServiceImpl(AuditRecorder auditRecorder) {
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void recordDownload(UUID companyId, UUID documentId, int versionNumber) {
        String operationKey = "document:" + documentId + ":download:v" + versionNumber;
        auditRecorder.record(new AuditEventDraft(
                AuditAction.DOCUMENT_DOWNLOADED, "DOCUMENT", documentId, AuditOutcome.SUCCESS,
                UUID.randomUUID(), operationKey + ":" + UUID.randomUUID(),
                operationKey, "{\"versionNumber\":" + versionNumber + "}", companyId));
    }
}
