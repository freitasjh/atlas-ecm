package br.com.fusionlf.ecm.document.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;

import java.io.InputStream;
import java.util.UUID;

public interface DocumentVersionCheckInWriter {

    DocumentVersion createVersionForCheckIn(UUID documentId, InputStream content, String filename,
                                            String mimeType, String metadataJson,
                                            VersionKind versionKind) throws BaseException;
}
