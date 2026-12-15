package br.com.fusionlf.ecm.metadata.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeFilter;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.SchemaFieldSnapshot;
import br.com.fusionlf.ecm.metadata.api.domain.SchemaSnapshot;
import br.com.fusionlf.ecm.metadata.api.events.TypeChanged;
import br.com.fusionlf.ecm.metadata.api.events.TypeCreated;
import br.com.fusionlf.ecm.metadata.api.exception.FieldImmutableException;
import br.com.fusionlf.ecm.metadata.api.exception.FieldKeyExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.SchemaDepthExceededException;
import br.com.fusionlf.ecm.metadata.api.exception.SchemaParentBlockedException;
import br.com.fusionlf.ecm.metadata.api.exception.SchemaParentCycleException;
import br.com.fusionlf.ecm.metadata.api.exception.FieldKeyRetiredException;
import br.com.fusionlf.ecm.metadata.api.exception.FieldNotFoundException;
import br.com.fusionlf.ecm.metadata.api.exception.FieldKeyImmutableException;
import br.com.fusionlf.ecm.metadata.api.exception.LookupTargetInUseException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeCodeExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeImmutableFieldException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeInUseException;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeUsageProvider;
import br.com.fusionlf.ecm.metadata.api.vo.FieldKey;
import br.com.fusionlf.ecm.metadata.api.vo.TypeCode;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeSchemaHistoryEntity;
import br.com.fusionlf.ecm.metadata.impl.domain.SchemaHasher;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;
import br.com.fusionlf.ecm.metadata.impl.mapper.DocumentTypeDomainMapper;
import br.com.fusionlf.ecm.metadata.impl.repository.DocumentTypeRepository;
import br.com.fusionlf.ecm.metadata.impl.repository.DocumentTypeSchemaHistoryRepository;
import br.com.fusionlf.ecm.metadata.impl.repository.MetadataDefinitionRepository;
import br.com.fusionlf.ecm.metadata.impl.validation.MetadataSchemaValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class DocumentTypeServiceImpl implements DocumentTypeService {

    private static final Logger log = LoggerFactory.getLogger(DocumentTypeServiceImpl.class);

    private static final String TYPE_KEY_UNIQUE = "uq_metadata_definition_type_key";
    private static final String LOOKUP_FK = "fk_metadata_definition_lookup_type";
    private static final String DOCUMENT_FK = "documents_document_type_id_fkey";

    private final DocumentTypeRepository repository;
    private final MetadataDefinitionRepository definitionRepository;
    private final DocumentTypeUsageProvider usageProvider;
    private final DomainEventPublisher publisher;
    private final DocumentTypeDomainMapper mapper;
    private final DocumentTypeSchemaHistoryRepository historyRepository;
    private final AuditRecorder auditRecorder;

    @Autowired
    public DocumentTypeServiceImpl(DocumentTypeRepository repository,
                                   MetadataDefinitionRepository definitionRepository,
                                   DocumentTypeUsageProvider usageProvider,
                                   DomainEventPublisher publisher,
                                   DocumentTypeSchemaHistoryRepository historyRepository,
                                   AuditRecorder auditRecorder) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.definitionRepository = Objects.requireNonNull(definitionRepository,
                "definitionRepository must not be null");
        this.usageProvider = Objects.requireNonNull(usageProvider, "usageProvider must not be null");
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.mapper = DocumentTypeDomainMapper.of();
        this.historyRepository = Objects.requireNonNull(historyRepository, "historyRepository must not be null");
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    /**
     * COV-003: 1 audit event per persisted write, after the mutation, inside the caller tx.
     * Batch 5.1: per-operation nonce -- the natural action+type key collided on the second
     * legitimate write to the same type (update, field add/update/remove, status patch).
     */
    private void recordAudit(AuditAction action, UUID typeId, String details) {
        auditRecorder.record(new AuditEventDraft(
                action, "DOCUMENT_TYPE", typeId, AuditOutcome.SUCCESS,
                UUID.randomUUID(), action.name().toLowerCase() + ":" + typeId + ":" + UUID.randomUUID(),
                action.name() + ":" + typeId, details, null));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentType create(DocumentType type) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            if (type == null) {
                throw new DomainException("Document type is required");
            }
            MetadataSchemaValidator.validateTypeName(type.getName());
            MetadataSchemaValidator.validateTypeDescription(type.getDescription());
            String code = TypeCode.of(type.getCode()).value();

            if (repository.existsByCompanyAndCode(companyId, code)) {
                throw new TypeCodeExistsException("Type code already exists: " + code);
            }

            DocumentTypeEntity entity = new DocumentTypeEntity();
            entity.setCompanyId(companyId);
            entity.setCode(code);
            entity.setName(type.getName().trim());
            entity.setDescription(type.getDescription());
            entity.setStatus(type.getStatus() == null ? DocumentTypeStatus.ACTIVE : type.getStatus());
            entity.setSchemaVersion(1);
            entity.setCreatedBy(CompanyContext.getCurrentUserId());

            DocumentTypeEntity saved;
            try {
                saved = repository.save(entity);
            } catch (DataIntegrityViolationException race) {
                throw new TypeCodeExistsException("Type code already exists: " + code);
            }
            log.info("type_action=create type_id={} company_id={} by={}",
                    saved.getId(), companyId, CompanyContext.getCurrentUserId());
            recordHistory(saved.getId(), companyId, 1);
            List<MetadataDefinition> fields = persistInitialFields(saved.getId(), type.getFields());
            publisher.publish(new TypeCreated(companyId, saved.getId(), saved.getCode(),
                    CompanyContext.getCurrentUserId()));
            DocumentType result = mapper.toDomain(saved);
            result.setFields(fields);
            result.setFieldCount(fields.size());
            recordAudit(AuditAction.DOCUMENT_TYPE_CREATED, saved.getId(),
                    "{\"schemaVersion\":" + saved.getSchemaVersion() + "}");
            return result;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error creating document type", e);
            throw new BaseException("Error creating document type", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentType update(UUID id, DocumentType type) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentTypeEntity existing = loadScoped(id, companyId);
            if (type == null) {
                throw new DomainException("Document type is required");
            }
            if (type.getCode() != null && !type.getCode().equals(existing.getCode())) {
                throw new TypeImmutableFieldException("code is immutable");
            }
            MetadataSchemaValidator.validateTypeName(type.getName());
            MetadataSchemaValidator.validateTypeDescription(type.getDescription());

            existing.setName(type.getName().trim());
            existing.setDescription(type.getDescription());
            if (type.getStatus() != null) {
                existing.setStatus(type.getStatus());
            }

            DocumentTypeEntity updated = repository.update(existing);
            log.info("type_action=update type_id={} company_id={} by={}",
                    id, companyId, CompanyContext.getCurrentUserId());
            publisher.publish(new TypeChanged(companyId, updated.getId(), updated.getCode(),
                    updated.getSchemaVersion() == null ? 1 : updated.getSchemaVersion(),
                    schemaHash(updated.getId()), CompanyContext.getCurrentUserId()));
            recordAudit(AuditAction.DOCUMENT_TYPE_UPDATED, updated.getId(), "{}");
            return attachFields(mapper.toDomain(updated));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error updating document type {}", id, e);
            throw new BaseException("Error updating document type", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public DocumentType findById(UUID id) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentTypeEntity entity = loadScoped(id, companyId);
            return attachFields(mapper.toDomain(entity));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error finding document type {}", id, e);
            throw new BaseException("Error finding document type", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<DocumentType> filter(DocumentTypeFilter filter, Pageable pageable) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            Pageable capped = cap(pageable);
            String q = filter == null ? null : filter.getQ();
            DocumentTypeStatus status = filter == null ? null : filter.getStatus();

            Page<DocumentTypeEntity> page = repository.findByCompany(companyId, q, status, capped);
            List<UUID> ids = page.getContent().stream().map(DocumentTypeEntity::getId).toList();
            Map<UUID, Long> counts = definitionRepository.countByTypeIds(ids);
            List<DocumentType> content = page.getContent().stream().map(entity -> {
                DocumentType domain = mapper.toDomain(entity);
                domain.setFieldCount(counts.getOrDefault(entity.getId(), 0L));
                return domain;
            }).toList();
            return new PageImpl<>(content, capped, page.getTotalElements());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error filtering document types", e);
            throw new BaseException("Error filtering document types", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentType patchStatus(UUID id, DocumentTypeStatus status) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            if (status == null) {
                throw new DomainException("status is required");
            }
            DocumentTypeEntity existing = loadScoped(id, companyId);
            existing.setStatus(status);

            DocumentTypeEntity updated = repository.update(existing);
            log.info("type_action=status type_id={} company_id={} status={} by={}",
                    id, companyId, status, CompanyContext.getCurrentUserId());
            recordAudit(AuditAction.DOCUMENT_TYPE_UPDATED, updated.getId(),
                    "{\"status\":\"" + status.name() + "\"}");
            return attachFields(mapper.toDomain(updated));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error patching document type status {}", id, e);
            throw new BaseException("Error patching document type status", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void delete(UUID id) throws BaseException {
        long allDocuments = 0L;
        try {
            UUID companyId = requireCompanyId();
            DocumentTypeEntity existing = loadScoped(id, companyId);
            long count = usageProvider.countDocumentsByType(id);
            if (count > 0) {
                throw new TypeInUseException("Type is in use by " + count + " document(s)", count);
            }
            allDocuments = usageProvider.countAllDocumentsByType(id);
            if (allDocuments > 0) {
                // Documento soft-deletado ainda segura a FK RESTRICT: recusar antes do DELETE
                // evita deixar o banco em transacao abortada e transformar o 409 em 500.
                throw new TypeInUseException("Type is in use by " + allDocuments + " document(s)", allDocuments);
            }
            // Passo 3 antes do 4: o tipo pode ter campo que aponta para si mesmo; apagar os proprios
            // campos primeiro remove a auto-referencia e evita um 409 falso (SPEC §3.6.3, INV-F10).
            definitionRepository.deleteByType(id);
            if (definitionRepository.existsByLookupTypeId(id)) {
                throw new LookupTargetInUseException();
            }
            repository.delete(existing);
            try {
                // O flush precisa acontecer DENTRO do bloco vigiado: sem ele a violacao residual de FK
                // escaparia do catch e viraria 500 (SPEC §3.6.3 passo 5, R-05).
                repository.flush();
            } catch (DataAccessException residual) {
                String constraint = constraintName(residual);
                if (LOOKUP_FK.equals(constraint)) {
                    throw new LookupTargetInUseException();
                }
                if (DOCUMENT_FK.equals(constraint)) {
                    // Divergencia consciente de .spec/backend/document-management/SPEC.md:216:
                    // la o soft-delete nao conta como "em uso"; aqui a FK RESTRICT ainda segura a
                    // linha. 409 TYPE_IN_USE com a contagem de TODOS os documentos e preferivel
                    // a 500 generica — a SPEC nao e alterada por esta decisao local.
                    long reported = Math.max(allDocuments, 1L);
                    throw new TypeInUseException("Type is in use by " + reported + " document(s)", reported);
                }
                throw residual;
            }
            log.info("type_action=delete type_id={} company_id={} by={}",
                    id, companyId, CompanyContext.getCurrentUserId());
            recordAudit(AuditAction.DOCUMENT_TYPE_DELETED, id, "{}");
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error deleting document type {}", id, e);
            throw new BaseException("Error deleting document type", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public MetadataDefinition addField(UUID typeId, MetadataDefinition field) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentTypeEntity existing = loadScoped(typeId, companyId);
            if (field == null) {
                throw new DomainException("Field definition is required");
            }
            String key = MetadataSchemaValidator.validateFieldKey(field.getKey());
            field.setKey(key);
            applyCreationDefaults(field);
            MetadataSchemaValidator.validateField(field);
            validateLookupScoped(field.getLookupTypeId(), companyId);

            if (definitionRepository.existsByTypeAndKey(existing.getId(), key)) {
                // tombstone? chave retirada -> FIELD_KEY_RETIRED (409)
                MetadataDefinitionEntity prior = definitionRepository
                        .findByTypeAndKey(existing.getId(), key).orElse(null);
                if (prior != null && prior.getDeprecatedAt() != null) {
                    throw new FieldKeyRetiredException();
                }
                throw new FieldKeyExistsException("Field key already exists: " + key);
            }

            MetadataDefinitionEntity entity = mapper.toEntity(field);
            entity.setDocumentTypeId(existing.getId());
            try {
                // savedAndFlush (nao save): o id e GenerationType.UUID e o persist nao emite o
                // INSERT, entao sem flush a violacao de uq so apareceria no commit — fora deste
                // catch, virando 500. O flush precisa acontecer DENTRO do bloco vigiado
                // (mesmo motivo do delete, SPEC §3.6.1/§3.6.3).
                existing.setSchemaVersion((existing.getSchemaVersion() == null ? 1 : existing.getSchemaVersion()) + 1);
            repository.update(existing);
            recordHistory(existing.getId(), companyId, existing.getSchemaVersion());
            MetadataDefinitionEntity saved = definitionRepository.savedAndFlush(entity);
                log.info("type_action=add_field type_id={} key={} company_id={} by={}",
                        existing.getId(), key, companyId, CompanyContext.getCurrentUserId());
                recordAudit(AuditAction.FIELD_ADDED, existing.getId(),
                        "{\"fieldKey\":\"" + key + "\"}");
                return mapper.toDomain(saved);
            } catch (DataIntegrityViolationException race) {
                if (TYPE_KEY_UNIQUE.equals(constraintName(race))) {
                    throw new FieldKeyExistsException("Field key already exists: " + key);
                }
                // Qualquer outra violacao (ck_*, fk_*) significa que a validacao de aplicacao nao
                // rodou: relancar deixa o catch externo responder 500 — bug, nao erro de cliente.
                throw race;
            }
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error adding field to type {}", typeId, e);
            throw new BaseException("Error adding field to type", e);
        }
    }

    /**
     * Passos 1-7 de SPEC §3.6.2, na ordem vinculante. A ordem e contrato: a imutabilidade
     * ({@code 409}) vem antes da semantica de schema ({@code 422}) de proposito — se o schema
     * falhasse primeiro, o cliente corrigiria o schema e continuaria bloqueado.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public MetadataDefinition updateField(UUID typeId, String key, MetadataDefinition field) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentTypeEntity existing = loadScoped(typeId, companyId);
            String pathKey = MetadataSchemaValidator.validateFieldKey(key);
            MetadataDefinitionEntity current = definitionRepository
                    .findByTypeAndKey(existing.getId(), pathKey)
                    .orElseThrow(() -> new ObjectNotFoundException("Field not found: " + key));
            if (field == null) {
                throw new DomainException("Field definition is required");
            }
            if (!pathKey.equals(FieldKey.normalize(field.getKey()))) {
                throw new FieldKeyImmutableException();
            }
            boolean lookupChanged = field.getLookupTypeId() != null
                    && !field.getLookupTypeId().equals(current.getLookupTypeId());
            if (field.getFieldType() != current.getFieldType()
                    || field.isMulti() != current.isMulti()
                    || lookupChanged) {
                throw new FieldImmutableException();
            }

            MetadataDefinition candidate = applyMutableChanges(mapper.toDomain(current), field, pathKey);
            MetadataSchemaValidator.validateField(candidate);
            validateLookupScoped(candidate.getLookupTypeId(), companyId);

            current.setLabel(candidate.getLabel());
            current.setRequired(candidate.isRequired());
            current.setOptions(candidate.getOptions());
            current.setOrdinal(candidate.getOrdinal());
            current.setGroupKey(candidate.getGroupKey());
            current.setSearchable(candidate.isSearchable());
            current.setValueRules(new LinkedHashMap<>(candidate.getValueRules()));
            existing.setSchemaVersion((existing.getSchemaVersion() == null ? 1 : existing.getSchemaVersion()) + 1);
            repository.update(existing);
            recordHistory(existing.getId(), companyId, existing.getSchemaVersion());
            MetadataDefinitionEntity updated = definitionRepository.update(current);
            log.info("type_action=update_field type_id={} key={} company_id={} by={}",
                    existing.getId(), pathKey, companyId, CompanyContext.getCurrentUserId());
            recordAudit(AuditAction.FIELD_UPDATED, existing.getId(),
                    "{\"fieldKey\":\"" + pathKey + "\"}");
            return mapper.toDomain(updated);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error updating field {} of type {}", key, typeId, e);
            throw new BaseException("Error updating field of type", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void removeField(UUID typeId, String key) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentTypeEntity existing = loadScoped(typeId, companyId);
            String normalized = MetadataSchemaValidator.validateFieldKey(key);
            MetadataDefinitionEntity entity = definitionRepository
                    .findByTypeAndKey(existing.getId(), normalized)
                    .orElseThrow(() -> new FieldNotFoundException("Field not found: " + key));
            if (entity.getDeprecatedAt() != null) {
                throw new FieldNotFoundException("Field not found: " + key);
            }
            entity.setDeprecatedAt(java.time.OffsetDateTime.now());
            entity.setSearchable(false);
            definitionRepository.update(entity);
            existing.setSchemaVersion((existing.getSchemaVersion() == null ? 1 : existing.getSchemaVersion()) + 1);
            repository.update(existing);
            recordHistory(existing.getId(), companyId, existing.getSchemaVersion());
            log.info("type_action=remove_field type_id={} key={} company_id={} by={}",
                    existing.getId(), normalized, companyId, CompanyContext.getCurrentUserId());
            recordAudit(AuditAction.FIELD_REMOVED, existing.getId(),
                    "{\"fieldKey\":\"" + normalized + "\"}");
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error removing field from type {}", typeId, e);
            throw new BaseException("Error removing field from type", e);
        }
    }

    private DocumentTypeEntity loadScoped(UUID id, UUID companyId) {
        if (id == null) {
            throw new DomainException("Document type id is required");
        }
        return repository.findByIdAndCompany(id, companyId)
                .orElseThrow(() -> new ObjectNotFoundException("Document type not found: " + id));
    }

    private List<MetadataDefinition> persistInitialFields(UUID typeId, List<MetadataDefinition> fields) {
        if (fields == null || fields.isEmpty()) {
            return List.of();
        }
        Set<String> keys = new HashSet<>();
        List<MetadataDefinition> savedFields = new ArrayList<>();
        for (MetadataDefinition field : fields) {
            if (field == null) {
                throw new DomainException("Field definition is required");
            }
            String key = MetadataSchemaValidator.validateFieldKey(field.getKey());
            if (!keys.add(key)) {
                throw new FieldKeyExistsException("Field key already exists: " + key);
            }
            field.setKey(key);
            applyCreationDefaults(field);
            MetadataSchemaValidator.validateField(field);
            MetadataDefinitionEntity entity = mapper.toEntity(field);
            entity.setDocumentTypeId(typeId);
            savedFields.add(mapper.toDomain(definitionRepository.savedAndFlush(entity)));
        }
        return savedFields;
    }

    /**
     * {@code INV-F6} — omitir no {@code POST} nao e erro. {@code multi}/{@code ordinal}/{@code
     * searchable} sao primitivos no dominio (nunca nulos, default do ADR §3.6) e a regra vazia vira
     * {@code {}} aqui, antes do {@code save}.
     */
    private void applyCreationDefaults(MetadataDefinition field) {
        field.setValueRules(new LinkedHashMap<>(field.getValueRules()));
    }

    /**
     * {@code S-4}/{@code RF-MR-11(b)} — o alvo do lookup e resolvido com o {@code companyId} do
     * tenant corrente: tipo de outro tenant responde o mesmo {@code 404} de tipo inexistente.
     */
    private void validateLookupScoped(UUID lookupTypeId, UUID companyId) {
        if (lookupTypeId == null) {
            return;
        }
        repository.findByIdAndCompany(lookupTypeId, companyId)
                .orElseThrow(() -> new ObjectNotFoundException("Document type not found: " + lookupTypeId));
    }

    private MetadataDefinition applyMutableChanges(MetadataDefinition candidate,
                                                   MetadataDefinition requested,
                                                   String key) {
        candidate.setKey(key);
        candidate.setLabel(requested.getLabel());
        candidate.setRequired(requested.isRequired());
        candidate.setOptions(requested.getOptions());
        candidate.setOrdinal(requested.getOrdinal());
        candidate.setGroupKey(requested.getGroupKey());
        candidate.setSearchable(requested.isSearchable());
        candidate.setValueRules(requested.getValueRules());
        return candidate;
    }

    /**
     * Nome da constraint violada ({@code C5}). Discriminacao estritamente tipada: so o
     * {@code getConstraintName()} do {@code org.hibernate.exception.ConstraintViolationException}
     * — preenchido pelo Hibernate a partir do campo de constraint do erro do servidor — decide.
     *
     * <p>O texto da mensagem NAO e consultado em nenhum no da cadeia. O {@code DETAIL} do
     * PostgreSQL ecoa os valores da linha, e {@code label}/{@code options} sao texto livre do
     * cliente: um literal de constraint encontrado ali converteria uma violacao <b>alheia</b> em
     * {@code 409 "field key already exists"} — motivo falso, pior que {@code 500}.
     *
     * <p>Sem nome a resposta e {@code null}; o chamador relanca (fail-closed): nunca "tudo e 409".
     */
    private static String constraintName(DataAccessException exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof org.hibernate.exception.ConstraintViolationException violation) {
                String name = violation.getConstraintName();
                if (name != null && !name.isBlank()) {
                    return name;
                }
            }
            current = current.getCause();
        }
        return null;
    }

    private DocumentType attachFields(DocumentType type) {
        if (type == null || type.getId() == null) {
            return type;
        }
        UUID companyId = CompanyContext.getCurrentCompanyId();
        List<MetadataDefinition> fields = definitionRepository.findEffectiveByType(type.getId(), companyId).stream()
                .map(entity -> {
                    MetadataDefinition field = mapper.toDomain(entity);
                    boolean inherited = !type.getId().equals(entity.getDocumentTypeId());
                    field.setInherited(inherited);
                    field.setOriginTypeId(inherited ? entity.getDocumentTypeId() : null);
                    return field;
                })
                .toList();
        type.setFields(fields);
        type.setFieldCount(fields.size());
        return type;
    }

    private String schemaHash(UUID typeId) {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        List<MetadataDefinitionEntity> fields = companyId == null
                ? definitionRepository.findByType(typeId)
                : definitionRepository.findEffectiveByType(typeId, companyId);
        List<SchemaFieldSnapshot> snapshots = fields.stream().map(f -> new SchemaFieldSnapshot(
                f.getKey(), f.getLabel(), f.getFieldType(), f.isRequired(), f.isMulti(),
                f.getOrdinal(), f.getGroupKey(), f.isSearchable(), f.getLookupTypeId(),
                f.getOptions(), f.getValueRules(), f.getDocumentTypeId(), false)).toList();
        SchemaSnapshot snapshot = new SchemaSnapshot(0, typeId, null, null, snapshots);
        return SchemaHasher.hash(snapshot);
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.clamp(pageable.getPageSize(), 1, 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public DocumentType setParent(UUID typeId, UUID parentTypeId) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentTypeEntity existing = repository.findByIdAndCompanyIdForUpdate(typeId, companyId)
                    .orElseThrow(() -> new ObjectNotFoundException("Document type not found: " + typeId));
            if (parentTypeId != null) {
                if (parentTypeId.equals(typeId)) {
                    throw new SchemaParentCycleException();
                }
                DocumentTypeEntity parent = repository.findByIdAndCompanyId(parentTypeId, companyId)
                        .orElseThrow(() -> new ObjectNotFoundException("Document type not found: " + parentTypeId));
                if (parent.getStatus() == DocumentTypeStatus.BLOCKED) {
                    throw new SchemaParentBlockedException();
                }
                // cycle detection: parent is descendant of existing?
                List<DocumentTypeEntity> descendants = repository.findDescendants(parentTypeId, companyId);
                for (DocumentTypeEntity d : descendants) {
                    if (d.getId().equals(typeId)) {
                        throw new SchemaParentCycleException();
                    }
                }
                // depth check: depth(parent)+1+height(descendants of existing) <=3
                int parentDepth = depthOf(parentTypeId, companyId);
                int height = heightOf(typeId, companyId);
                if (parentDepth + 1 + height > 3) {
                    throw new SchemaDepthExceededException();
                }
                existing.setParentTypeId(parentTypeId);
            } else {
                existing.setParentTypeId(null);
            }
            existing.setSchemaVersion((existing.getSchemaVersion() == null ? 1 : existing.getSchemaVersion()) + 1);
            DocumentTypeEntity updated = repository.update(existing);
            recordHistory(existing.getId(), companyId, existing.getSchemaVersion());
            // bump descendants
            for (DocumentTypeEntity desc : repository.findDescendants(typeId, companyId)) {
                desc.setSchemaVersion((desc.getSchemaVersion() == null ? 1 : desc.getSchemaVersion()) + 1);
                repository.update(desc);
                recordHistory(desc.getId(), companyId, desc.getSchemaVersion());
            }
            recordAudit(AuditAction.DOCUMENT_TYPE_UPDATED, updated.getId(),
                    "{\"parentTypeId\":" + (parentTypeId == null ? "null" : "\"" + parentTypeId + "\"") + "}");
            return attachFields(mapper.toDomain(updated));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error setParent {}", typeId, e);
            throw new BaseException("Error setParent", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Integer schemaVersionForWrite(UUID typeId) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            DocumentTypeEntity e = repository.findByIdAndCompanyIdForShare(typeId, companyId)
                    .orElseThrow(() -> new ObjectNotFoundException("Document type not found: " + typeId));
            return e.getSchemaVersion();
        } catch (BaseException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BaseException("Error schemaVersionForWrite", ex);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public SchemaSnapshot findSchemaSnapshot(UUID typeId, int version) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            // anti-oracle: type must belong to company
            repository.findByIdAndCompanyId(typeId, companyId)
                    .orElseThrow(() -> new ObjectNotFoundException("Document type not found: " + typeId));
            DocumentTypeSchemaHistoryEntity h = historyRepository.findByTypeAndVersion(typeId, version).orElse(null);
            if (h == null) {
                return new SchemaSnapshot(null, typeId, null, null, java.util.List.of());
            }
            // build snapshot from stored map (best effort)
            return new SchemaSnapshot(
                    h.getSchemaVersion(),
                    typeId,
                    null,
                    h.getCreatedAt() == null ? null : h.getCreatedAt().toString(),
                    deserializeFields(h.getSnapshot()));
        } catch (BaseException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BaseException("Error findSchemaSnapshot", ex);
        }
    }

    private int depthOf(UUID typeId, UUID companyId) {
        // number of ancestors
        int d = 0;
        UUID cur = typeId;
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        while (true) {
            DocumentTypeEntity e = repository.findByIdAndCompany(cur, companyId).orElse(null);
            if (e == null || e.getParentTypeId() == null) break;
            if (!seen.add(e.getParentTypeId())) break;
            d++;
            cur = e.getParentTypeId();
            if (d > 5) break;
        }
        return d;
    }

    private int heightOf(UUID typeId, UUID companyId) {
        List<DocumentTypeEntity> children = repository.findDescendants(typeId, companyId);
        // findDescendants returns all descendants; height = max depth chain from typeId.
        // Compute via children whose parent is typeId, recursively.
        int max = 0;
        for (DocumentTypeEntity d : repository.findByParentTypeId(typeId)) {
            // ensure same company
            if (!companyId.equals(d.getCompanyId())) continue;
            int h = 1 + heightOf(d.getId(), companyId);
            if (h > max) max = h;
        }
        return max;
    }

    private void recordHistory(UUID typeId, UUID companyId, int schemaVersion) {
        DocumentTypeSchemaHistoryEntity h = new DocumentTypeSchemaHistoryEntity();
        h.setDocumentTypeId(typeId);
        h.setSchemaVersion(schemaVersion);
        h.setCompanyId(companyId);
        // snapshot fields
        java.util.Map<String, Object> snap = new java.util.LinkedHashMap<>();
        List<MetadataDefinitionEntity> fields = definitionRepository.findEffectiveByType(typeId, companyId);
        List<java.util.Map<String, Object>> fieldMaps = new java.util.ArrayList<>();
        for (MetadataDefinitionEntity f : fields) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("fieldKey", f.getKey());
            m.put("label", f.getLabel());
            m.put("fieldType", f.getFieldType() == null ? null : f.getFieldType().name());
            m.put("isRequired", f.isRequired());
            m.put("isMulti", f.isMulti());
            m.put("ordinal", f.getOrdinal());
            m.put("groupKey", f.getGroupKey());
            m.put("searchable", f.isSearchable());
            m.put("lookupTypeId", f.getLookupTypeId());
            m.put("options", f.getOptions());
            m.put("valueRules", f.getValueRules());
            fieldMaps.add(m);
        }
        snap.put("fields", fieldMaps);
        h.setSnapshot(snap);
        h.setSchemaHash(schemaHash(typeId));
        h.setCreatedAt(java.time.LocalDateTime.now());
        h.setCreatedBy(CompanyContext.getCurrentUserId());
        historyRepository.save(h);
    }

    @SuppressWarnings("unchecked")
    private List<SchemaFieldSnapshot> deserializeFields(java.util.Map<String, Object> snapshot) {
        if (snapshot == null) {
            return java.util.List.of();
        }
        Object raw = snapshot.get("fields");
        if (!(raw instanceof List<?> list)) {
            return java.util.List.of();
        }
        List<SchemaFieldSnapshot> result = new java.util.ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String fieldKey = stringOrNull(m.get("fieldKey"));
            String label = stringOrNull(m.get("label"));
            String ft = stringOrNull(m.get("fieldType"));
            br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType fieldType = null;
            if (ft != null) {
                try { fieldType = br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType.valueOf(ft); } catch (Exception ignored) { fieldType = null; }
            }
            boolean isRequired = boolOr(m.get("isRequired"), false);
            boolean isMulti = boolOr(m.get("isMulti"), false);
            int ordinal = intOr(m.get("ordinal"), 0);
            String groupKey = stringOrNull(m.get("groupKey"));
            boolean searchable = boolOr(m.get("searchable"), false);
            Object lt = m.get("lookupTypeId");
            UUID lookupTypeId = null;
            if (lt != null) {
                try { lookupTypeId = lt instanceof UUID ? (UUID) lt : UUID.fromString(String.valueOf(lt)); } catch (Exception ignored) { lookupTypeId = null; }
            }
            String options = stringOrNull(m.get("options"));
            Map<String, Object> valueRules = (m.get("valueRules") instanceof Map) ? (Map<String, Object>) m.get("valueRules") : java.util.Map.of();
            result.add(new SchemaFieldSnapshot(fieldKey, label, fieldType, isRequired, isMulti, ordinal, groupKey, searchable, lookupTypeId, options, valueRules, null, false));
        }
        return result;
    }

    private static String stringOrNull(Object o) {
        return o == null ? null : String.valueOf(o);
    }
    private static boolean boolOr(Object o, boolean d) {
        if (o instanceof Boolean b) return b;
        if (o == null) return d;
        return Boolean.parseBoolean(String.valueOf(o));
    }
    private static int intOr(Object o, int d) {
        if (o instanceof Number n) return n.intValue();
        if (o == null) return d;
        try { return Integer.parseInt(String.valueOf(o)); } catch (Exception e) { return d; }
    }

    private UUID requireCompanyId() {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new DomainException("companyId is required");
        }
        return companyId;
    }
}
