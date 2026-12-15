package br.com.fusionlf.ecm.audit.api.service;

import java.util.UUID;

/**
 * Audited-download port (COV-008, ADR-002 section 3.4; moved to
 * {@code audit/api} in C-10 batch 7.1 so controllers reach it through the
 * API only): the ONLY place a download writes its proof. It runs in its
 * own short WRITE transaction (REQUIRED, never the SUPPORTS/readOnly
 * transaction of {@code openContent} and never the pre-load
 * {@code ContentDownloaded} event as proof). The controller calls it after
 * the content stream opened successfully and only hands the stream to the
 * response when this returned -- i.e. after the audit COMMIT -- so no byte
 * is ever delivered without its row. A recorder failure propagates as
 * {@code AuditUnavailableException} (503); the caller closes the stream
 * and answers 503 with zero content bytes.
 *
 * <p>The {@code companyId} is ALWAYS the persisted resource company
 * (resolved by the caller from the document/version result, never from
 * client input): the row must satisfy the
 * {@code fk_audit_event_company} even when the ambient context is absent
 * or belongs to another scope (C-10 batch 7.1).</p>
 */
public interface DocumentDownloadAuditService {

    void recordDownload(UUID companyId, UUID documentId, int versionNumber);
}
