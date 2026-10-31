package br.com.fusionlf.ecm.metadata.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeFilter;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.SchemaSnapshot;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface DocumentTypeService {

    DocumentType create(DocumentType type) throws BaseException;

    DocumentType update(UUID id, DocumentType type) throws BaseException;

    DocumentType findById(UUID id) throws BaseException;

    Page<DocumentType> filter(DocumentTypeFilter filter, Pageable pageable) throws BaseException;

    DocumentType patchStatus(UUID id, DocumentTypeStatus status) throws BaseException;

    void delete(UUID id) throws BaseException;

    MetadataDefinition addField(UUID typeId, MetadataDefinition field) throws BaseException;

    MetadataDefinition updateField(UUID typeId, String key, MetadataDefinition field) throws BaseException;

    void removeField(UUID typeId, String key) throws BaseException;

    DocumentType setParent(UUID typeId, UUID parentTypeId) throws BaseException;

    SchemaSnapshot findSchemaSnapshot(UUID typeId, int version) throws BaseException;

    Integer schemaVersionForWrite(UUID typeId) throws BaseException;
}
