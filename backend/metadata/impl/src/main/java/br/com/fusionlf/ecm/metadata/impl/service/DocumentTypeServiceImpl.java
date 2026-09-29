package br.com.fusionlf.ecm.metadata.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeFilter;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.events.TypeChanged;
import br.com.fusionlf.ecm.metadata.api.events.TypeCreated;
import br.com.fusionlf.ecm.metadata.api.exception.FieldKeyExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeCodeExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeImmutableFieldException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeInUseException;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeUsageProvider;
import br.com.fusionlf.ecm.metadata.api.vo.TypeCode;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;
import br.com.fusionlf.ecm.metadata.impl.mapper.DocumentTypeDomainMapper;
import br.com.fusionlf.ecm.metadata.impl.repository.DocumentTypeRepository;
import br.com.fusionlf.ecm.metadata.impl.repository.MetadataDefinitionRepository;
import br.com.fusionlf.ecm.metadata.impl.validation.MetadataSchemaValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class DocumentTypeServiceImpl implements DocumentTypeService {

    private static final Logger log = LoggerFactory.getLogger(DocumentTypeServiceImpl.class);

    private final DocumentTypeRepository repository;
    private final MetadataDefinitionRepository definitionRepository;
    private final DocumentTypeUsageProvider usageProvider;
    private final DomainEventPublisher publisher;
    private final DocumentTypeDomainMapper mapper;

    public DocumentTypeServiceImpl(DocumentTypeRepository repository,
                                   MetadataDefinitionRepository definitionRepository,
                                   DocumentTypeUsageProvider usageProvider,
                                   DomainEventPublisher publisher) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.definitionRepository = Objects.requireNonNull(definitionRepository,
                "definitionRepository must not be null");
        this.usageProvider = Objects.requireNonNull(usageProvider, "usageProvider must not be null");
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.mapper = DocumentTypeDomainMapper.of();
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
            entity.setCreatedBy(CompanyContext.getCurrentUserId());

            try {
                DocumentTypeEntity saved = repository.save(entity);
                log.info("type_action=create type_id={} company_id={} by={}",
                        saved.getId(), companyId, CompanyContext.getCurrentUserId());
                publisher.publish(new TypeCreated(companyId, saved.getId(), saved.getCode(),
                        CompanyContext.getCurrentUserId()));
                DocumentType result = mapper.toDomain(saved);
                result.setFields(List.of());
                result.setFieldCount(0L);
                return result;
            } catch (DataIntegrityViolationException race) {
                throw new TypeCodeExistsException("Type code already exists: " + code);
            }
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
                    schemaHash(updated.getId()), CompanyContext.getCurrentUserId()));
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
        try {
            UUID companyId = requireCompanyId();
            DocumentTypeEntity existing = loadScoped(id, companyId);
            long count = usageProvider.countDocumentsByType(id);
            if (count > 0) {
                throw new TypeInUseException("Type is in use by " + count + " document(s)", count);
            }
            definitionRepository.deleteByType(id);
            repository.delete(existing);
            log.info("type_action=delete type_id={} company_id={} by={}",
                    id, companyId, CompanyContext.getCurrentUserId());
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
            MetadataSchemaValidator.validateField(field);

            if (definitionRepository.existsByTypeAndKey(existing.getId(), key)) {
                throw new FieldKeyExistsException("Field key already exists: " + key);
            }

            MetadataDefinitionEntity entity = mapper.toEntity(field);
            entity.setDocumentTypeId(existing.getId());
            try {
                MetadataDefinitionEntity saved = definitionRepository.save(entity);
                log.info("type_action=add_field type_id={} key={} company_id={} by={}",
                        existing.getId(), key, companyId, CompanyContext.getCurrentUserId());
                return mapper.toDomain(saved);
            } catch (DataIntegrityViolationException race) {
                throw new FieldKeyExistsException("Field key already exists: " + key);
            }
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error adding field to type {}", typeId, e);
            throw new BaseException("Error adding field to type", e);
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
                    .orElseThrow(() -> new ObjectNotFoundException("Field not found: " + key));
            definitionRepository.delete(entity);
            log.info("type_action=remove_field type_id={} key={} company_id={} by={}",
                    existing.getId(), normalized, companyId, CompanyContext.getCurrentUserId());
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

    private DocumentType attachFields(DocumentType type) {
        if (type == null || type.getId() == null) {
            return type;
        }
        List<MetadataDefinition> fields = definitionRepository.findByType(type.getId()).stream()
                .map(mapper::toDomain)
                .toList();
        type.setFields(fields);
        type.setFieldCount(fields.size());
        return type;
    }

    private String schemaHash(UUID typeId) {
        List<MetadataDefinitionEntity> fields = definitionRepository.findByType(typeId);
        int hash = fields.stream()
                .map(f -> f.getKey() + ":" + f.getFieldType() + ":" + f.isRequired())
                .sorted()
                .toList()
                .hashCode();
        return String.format("%08x", hash);
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.clamp(pageable.getPageSize(), 1, 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }

    private UUID requireCompanyId() {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new DomainException("companyId is required");
        }
        return companyId;
    }
}
