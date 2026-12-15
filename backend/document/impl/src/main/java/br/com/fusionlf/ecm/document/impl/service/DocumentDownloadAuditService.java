package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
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
 */
@Service
public class DocumentDownloadAuditService {

    private final DocumentAuditRecorder drafts;

    public DocumentDownloadAuditService(AuditRecorder auditRecorder) {
        this.drafts = new DocumentAuditRecorder(Objects.requireNonNull(auditRecorder, "auditRecorder must not be null"));
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void recordDownload(UUID documentId, int versionNumber) {
        String operationKey = "document:" + documentId + ":download:v" + versionNumber;
        drafts.record(AuditAction.DOCUMENT_DOWNLOADED, "DOCUMENT", documentId, operationKey,
                operationKey, "{\"versionNumber\":" + versionNumber + "}");
    }
}
