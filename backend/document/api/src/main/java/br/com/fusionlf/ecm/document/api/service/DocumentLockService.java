package br.com.fusionlf.ecm.document.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.domain.DocumentLock;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;

import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;

/**
 * Check-out/check-in lifecycle of a document lock. All tenant and holder values are resolved by
 * the implementation from the request context — none are accepted from the caller.
 */
public interface DocumentLockService {

    DocumentLock checkOut(UUID documentId, String comment) throws BaseException;

    Optional<DocumentLock> find(UUID documentId) throws BaseException;

    DocumentVersion checkIn(UUID documentId, UUID lockToken, String comment, InputStream content,
                            String filename, String mimeType, String metadataJson,
                            VersionKind versionKind) throws BaseException;

    void discard(UUID documentId) throws BaseException;

    void forceUnlock(UUID documentId, String reason) throws BaseException;
}
