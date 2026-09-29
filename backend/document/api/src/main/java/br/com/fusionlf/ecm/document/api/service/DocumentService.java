package br.com.fusionlf.ecm.document.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentFilter;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.io.InputStream;
import java.util.UUID;

public interface DocumentService {

    Document create(Document doc, InputStream content, String filename, String mimeType, String metadataJson) throws BaseException;

    Document findById(UUID id) throws BaseException;

    Page<Document> filter(DocumentFilter filter, Pageable pageable) throws BaseException;

    Document update(UUID id, Document patch) throws BaseException;

    void delete(UUID id, boolean force) throws BaseException;

    Document changeStatus(UUID id, DocumentStatus to) throws BaseException;
}
