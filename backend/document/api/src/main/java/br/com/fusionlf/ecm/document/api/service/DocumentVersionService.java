package br.com.fusionlf.ecm.document.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.io.InputStream;
import java.util.UUID;

public interface DocumentVersionService {

    DocumentVersion createVersion(UUID documentId, InputStream content, String filename, String mimeType, String metadataJson) throws BaseException;

    DocumentVersion createVersion(UUID documentId, InputStream content, String filename, String mimeType,
                                  String metadataJson, VersionKind versionKind) throws BaseException;

    DocumentVersion createMetadataOnlyVersion(UUID documentId, String metadataJson) throws BaseException;

    DocumentVersion createMetadataOnlyVersion(UUID documentId, String metadataJson,
                                              VersionKind versionKind) throws BaseException;

    Page<DocumentVersion> listVersions(UUID documentId, Pageable pageable) throws BaseException;

    DocumentVersion findVersion(UUID documentId, int version) throws BaseException;

    DocumentVersion restore(UUID documentId, int version) throws BaseException;

    DocumentVersion restore(UUID documentId, int version, VersionKind versionKind) throws BaseException;

    InputStream openContent(UUID documentId, Integer version) throws BaseException;

    /**
     * Audited download (COV-008, ADR-002 section 3.4): writes the
     * DOCUMENT_DOWNLOADED proof in its own short REQUIRED write
     * transaction and only returns after that COMMIT, so no byte is
     * delivered without its row. The resource company is resolved inside
     * from the persisted document (never from client input); recorder
     * failure propagates as AuditUnavailableException (503) and the caller
     * closes the stream with zero content bytes (C-10 batch 7.1).
     */
    void recordDownload(UUID documentId, int versionNumber) throws BaseException;
}
