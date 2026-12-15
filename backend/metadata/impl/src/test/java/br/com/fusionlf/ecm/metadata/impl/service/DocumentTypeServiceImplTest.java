package br.com.fusionlf.ecm.metadata.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;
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
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.exception.FieldImmutableException;
import br.com.fusionlf.ecm.metadata.api.exception.FieldKeyExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.FieldNotFoundException;
import br.com.fusionlf.ecm.metadata.api.exception.FieldKeyImmutableException;
import br.com.fusionlf.ecm.metadata.api.exception.LookupTargetInUseException;
import br.com.fusionlf.ecm.metadata.api.exception.MetadataSchemaException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeCodeExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeImmutableFieldException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeInUseException;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeUsageProvider;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeSchemaHistoryEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;
import br.com.fusionlf.ecm.metadata.impl.fake.DocumentTypeFake;
import br.com.fusionlf.ecm.metadata.impl.repository.DocumentTypeRepository;
import br.com.fusionlf.ecm.metadata.impl.repository.DocumentTypeSchemaHistoryRepository;
import br.com.fusionlf.ecm.metadata.impl.repository.MetadataDefinitionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class DocumentTypeServiceImplTest {

    @Mock
    private DocumentTypeRepository repository;
    @Mock
    private MetadataDefinitionRepository definitionRepository;
    @Mock
    private DocumentTypeUsageProvider usageProvider;
    @Mock
    private DomainEventPublisher publisher;
    @Mock
    private DocumentTypeSchemaHistoryRepository historyRepository;
    @Mock
    private AuditRecorder auditRecorder;

    @InjectMocks
    private DocumentTypeServiceImpl service;

    @BeforeEach
    void setUp() {
        CompanyContext.set(DocumentTypeFake.companyId(), UUID.randomUUID(), List.of("TENANT_ADMIN"));
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenCreateValid_thenNormalizeCodeAndReturnSuccess")
    void whenCreateValid_thenNormalizeCodeAndReturnSuccess() {
        DocumentType input = DocumentTypeFake.fake();
        input.setCode("contrato-x");
        DocumentTypeEntity saved = DocumentTypeFake.fakeEntity();
        saved.setCode("CONTRATO_X");
        doReturn(false).when(repository).existsByCompanyAndCode(any(), any());
        doReturn(saved).when(repository).save(any(DocumentTypeEntity.class));

        DocumentType result = service.create(input);

        assertThat(result.getCode()).isEqualTo("CONTRATO_X");
        assertThat(result.getStatus()).isEqualTo(DocumentTypeStatus.ACTIVE);
        verify(publisher).publish(any());
    }

    @Test
    @DisplayName("whenCreateWithSchemaFields_thenPersistDefinitions")
    void whenCreateWithSchemaFields_thenPersistDefinitions() {
        DocumentType input = DocumentTypeFake.fake();
        MetadataDefinition field = DocumentTypeFake.fakeField(input.getId());
        field.setKey("departamento");
        field.setLabel("Departamento");
        field.setFieldType(MetadataFieldType.TEXT);
        field.setRequired(false);
        input.setFields(List.of(field));
        DocumentTypeEntity saved = DocumentTypeFake.fakeEntity();
        saved.setCode("CONTRATO");
        doReturn(false).when(repository).existsByCompanyAndCode(any(), any());
        doReturn(saved).when(repository).save(any(DocumentTypeEntity.class));
        doAnswer(invocation -> {
            MetadataDefinitionEntity entity = invocation.getArgument(0);
            entity.setId(UUID.randomUUID());
            return entity;
        }).when(definitionRepository).savedAndFlush(any(MetadataDefinitionEntity.class));

        DocumentType result = service.create(input);

        ArgumentCaptor<MetadataDefinitionEntity> captor = ArgumentCaptor.forClass(MetadataDefinitionEntity.class);
        verify(definitionRepository).savedAndFlush(captor.capture());
        assertThat(captor.getValue().getDocumentTypeId()).isEqualTo(saved.getId());
        assertThat(captor.getValue().getKey()).isEqualTo("DEPARTAMENTO");
        assertThat(captor.getValue().getFieldType()).isEqualTo(MetadataFieldType.TEXT);
        assertThat(result.getFields()).hasSize(1);
        assertThat(result.getFieldCount()).isEqualTo(1L);
        verify(publisher).publish(any());
    }

    @Test
    @DisplayName("whenCreateWithSchemaFields_thenRecordV1BeforePersistingFields")
    void whenCreateWithSchemaFields_thenRecordV1BeforePersistingFields() {
        DocumentType input = DocumentTypeFake.fake();
        MetadataDefinition field = DocumentTypeFake.fakeField(input.getId());
        field.setKey("departamento");
        field.setFieldType(MetadataFieldType.TEXT);
        field.setRequired(false);
        input.setFields(List.of(field));
        DocumentTypeEntity saved = DocumentTypeFake.fakeEntity();
        doReturn(false).when(repository).existsByCompanyAndCode(any(), any());
        doReturn(saved).when(repository).save(any(DocumentTypeEntity.class));
        doReturn(List.of()).when(definitionRepository).findEffectiveByType(any(), any());
        doAnswer(invocation -> {
            MetadataDefinitionEntity entity = invocation.getArgument(0);
            entity.setId(UUID.randomUUID());
            return entity;
        }).when(definitionRepository).savedAndFlush(any(MetadataDefinitionEntity.class));

        service.create(input);

        ArgumentCaptor<DocumentTypeSchemaHistoryEntity> captor =
                ArgumentCaptor.forClass(DocumentTypeSchemaHistoryEntity.class);
        InOrder order = inOrder(historyRepository, definitionRepository);
        order.verify(historyRepository).save(captor.capture());
        order.verify(definitionRepository).savedAndFlush(any(MetadataDefinitionEntity.class));
        assertThat(captor.getValue().getSchemaVersion()).isEqualTo(1);
        assertThat(captor.getValue().getCompanyId()).isEqualTo(DocumentTypeFake.companyId());
        assertThat(captor.getValue().getSnapshot().get("fields")).isEqualTo(List.of());
    }

    @Test
    @DisplayName("whenCreateDuplicateCode_thenThrowTypeCodeExists")
    void whenCreateDuplicateCode_thenThrowTypeCodeExists() {
        doReturn(true).when(repository).existsByCompanyAndCode(any(), any());

        assertThatThrownBy(() -> service.create(DocumentTypeFake.fake()))
                .isInstanceOf(TypeCodeExistsException.class);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("whenCreateRaceConflict_thenThrowTypeCodeExists")
    void whenCreateRaceConflict_thenThrowTypeCodeExists() {
        doReturn(false).when(repository).existsByCompanyAndCode(any(), any());
        doThrow(new DataIntegrityViolationException("uq")).when(repository).save(any());

        assertThatThrownBy(() -> service.create(DocumentTypeFake.fake()))
                .isInstanceOf(TypeCodeExistsException.class);
    }

    @Test
    @DisplayName("whenCreateInvalidCode_thenThrowDomainException")
    void whenCreateInvalidCode_thenThrowDomainException() {
        DocumentType input = DocumentTypeFake.fake();
        input.setCode("x");

        assertThatThrownBy(() -> service.create(input)).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenCreateBlankName_thenThrowDomainException")
    void whenCreateBlankName_thenThrowDomainException() {
        DocumentType input = DocumentTypeFake.fake();
        input.setName(" ");

        assertThatThrownBy(() -> service.create(input)).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenUpdateCodeDivergent_thenThrowImmutableField")
    void whenUpdateCodeDivergent_thenThrowImmutableField() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());

        DocumentType patch = new DocumentType();
        patch.setCode("OUTRO");
        patch.setName("Novo");

        assertThatThrownBy(() -> service.update(existing.getId(), patch))
                .isInstanceOf(TypeImmutableFieldException.class);
    }

    @Test
    @DisplayName("whenUpdateValid_thenReturnUpdated")
    void whenUpdateValid_thenReturnUpdated() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(existing).when(repository).update(any(DocumentTypeEntity.class));
        doReturn(List.of()).when(definitionRepository).findEffectiveByType(any(), any());

        DocumentType patch = new DocumentType();
        patch.setName("Contrato Novo");

        DocumentType result = service.update(existing.getId(), patch);

        assertThat(result.getName()).isEqualTo("Contrato Novo");
        verify(publisher).publish(any());
    }

    @Test
    @DisplayName("whenFindByIdCrossTenant_thenThrowNotFound")
    void whenFindByIdCrossTenant_thenThrowNotFound() {
        doReturn(Optional.empty()).when(repository).findByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.findById(UUID.randomUUID()))
                .isInstanceOf(ObjectNotFoundException.class);
    }

    @Test
    @DisplayName("whenPlatformAdminForeignType_thenThrowNotFoundNoBypass")
    void whenPlatformAdminForeignType_thenThrowNotFoundNoBypass() {
        CompanyContext.set(DocumentTypeFake.companyId(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        UUID id = UUID.randomUUID();
        doReturn(Optional.empty()).when(repository).findByIdAndCompany(id, DocumentTypeFake.companyId());

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(ObjectNotFoundException.class);
        org.mockito.Mockito.verify(repository, org.mockito.Mockito.never()).findById(any());
    }

    @Test
    @DisplayName("whenFilter_thenReturnPageWithFieldCounts")
    void whenFilter_thenReturnPageWithFieldCounts() {
        DocumentTypeEntity entity = DocumentTypeFake.fakeEntity();
        Page<DocumentTypeEntity> page = new PageImpl<>(List.of(entity));
        doReturn(page).when(repository).findByCompany(any(), any(), any(), any());

        Page<DocumentType> result = service.filter(new DocumentTypeFilter(), PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(definitionRepository).countByTypeIds(any());
    }

    @Test
    @DisplayName("whenDeleteInUse_thenThrowTypeInUseWithCount")
    void whenDeleteInUse_thenThrowTypeInUseWithCount() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(4L).when(usageProvider).countDocumentsByType(any());

        assertThatThrownBy(() -> service.delete(existing.getId()))
                .isInstanceOf(TypeInUseException.class)
                .hasMessageContaining("4");
        verify(repository, never()).delete(any());
    }

    @Test
    @DisplayName("whenDeleteFree_thenCascadeFieldsAndDelete")
    void whenDeleteFree_thenCascadeFieldsAndDelete() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(usageProvider).countDocumentsByType(any());

        service.delete(existing.getId());

        verify(definitionRepository).deleteByType(existing.getId());
        verify(repository).delete(existing);
    }

    @Test
    @DisplayName("whenAddFieldDuplicateKey_thenThrowFieldKeyExists")
    void whenAddFieldDuplicateKey_thenThrowFieldKeyExists() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(true).when(definitionRepository).existsByTypeAndKey(any(), any());

        assertThatThrownBy(() -> service.addField(existing.getId(), DocumentTypeFake.fakeField(existing.getId())))
                .isInstanceOf(FieldKeyExistsException.class);
    }

    @Test
    @DisplayName("whenAddFieldEnumWithoutOptions_thenThrowSchemaInvalid")
    void whenAddFieldEnumWithoutOptions_thenThrowSchemaInvalid() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());

        MetadataDefinition field = DocumentTypeFake.fakeField(existing.getId());
        field.setFieldType(MetadataFieldType.ENUM);
        field.setOptions(null);

        assertThatThrownBy(() -> service.addField(existing.getId(), field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenAddFieldValid_thenNormalizeKeyAndReturn")
    void whenAddFieldValid_thenNormalizeKeyAndReturn() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(false).when(definitionRepository).existsByTypeAndKey(any(), any());
        MetadataDefinitionEntity saved = DocumentTypeFake.fakeFieldEntity(existing.getId());
        doReturn(saved).when(definitionRepository).savedAndFlush(any(MetadataDefinitionEntity.class));

        MetadataDefinition input = DocumentTypeFake.fakeField(existing.getId());
        input.setKey("data assinatura");

        MetadataDefinition result = service.addField(existing.getId(), input);

        assertThat(result.getKey()).isEqualTo("DATA_ASSINATURA");
    }

    @Test
    @DisplayName("whenRemoveFieldMissing_thenThrowNotFound")
    void whenRemoveFieldMissing_thenThrowNotFound() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.empty()).when(definitionRepository).findByTypeAndKey(any(), any());

        assertThatThrownBy(() -> service.removeField(existing.getId(), "AUSENTE"))
                .isInstanceOf(FieldNotFoundException.class)
                .hasMessageContaining("AUSENTE");
    }

    @Test
    @DisplayName("whenFindByIdWithInheritedField_thenDeriveInheritedAndOrigin")
    void whenFindByIdWithInheritedField_thenDeriveInheritedAndOrigin() {
        DocumentTypeEntity child = DocumentTypeFake.fakeEntity();
        UUID parentId = UUID.randomUUID();
        MetadataDefinitionEntity own = DocumentTypeFake.fakeFieldEntity(child.getId());
        MetadataDefinitionEntity inherited = DocumentTypeFake.fakeFieldEntity(parentId);
        inherited.setKey("HERDADO");
        doReturn(Optional.of(child)).when(repository).findByIdAndCompany(any(), any());
        doReturn(List.of(own, inherited)).when(definitionRepository).findEffectiveByType(any(), any());

        DocumentType result = service.findById(child.getId());

        assertThat(result.getFields()).extracting(MetadataDefinition::isInherited).containsExactly(false, true);
        assertThat(result.getFields().get(0).getOriginTypeId()).isNull();
        assertThat(result.getFields().get(1).getOriginTypeId()).isEqualTo(parentId);
    }

    @Test
    @DisplayName("whenPatchStatus_thenReturnBlocked")
    void whenPatchStatus_thenReturnBlocked() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(existing).when(repository).update(any(DocumentTypeEntity.class));
        doReturn(List.of()).when(definitionRepository).findEffectiveByType(any(), any());

        DocumentType result = service.patchStatus(existing.getId(), DocumentTypeStatus.BLOCKED);

        assertThat(result.getStatus()).isEqualTo(DocumentTypeStatus.BLOCKED);
    }

    // ---------------------------------------------------------------------
    // BE-14 — addField: defaults, catch discriminado, lookup escopado (SPEC §3.6.1/§3.10)
    // ---------------------------------------------------------------------

    private DataIntegrityViolationException integrityFailure(String constraintName) {
        SQLException sqlException = new SQLException("ERROR: violates constraint " + constraintName);
        return new DataIntegrityViolationException("could not execute statement",
                new org.hibernate.exception.ConstraintViolationException(
                        "could not execute statement", sqlException, constraintName));
    }

    /**
     * Violacao cuja mensagem ecoa, no {@code DETAIL}, o literal da constraint de unicidade — o
     * PostgreSQL poe os valores da linha ali, e {@code label}/{@code options} sao texto livre do
     * cliente. O nome tipado vem {@code null} (driver/proxy que nao preenche o campo).
     */
    private DataIntegrityViolationException integrityFailureEchoingTypeKey() {
        SQLException sqlException = new SQLException(
                "ERROR: new row for relation \"metadata_definition\" violates check constraint "
                        + "\"ck_metadata_definition_ordinal\"\n"
                        + "  Detail: Failing row contains (…, 'uq_metadata_definition_type_key', …).");
        return new DataIntegrityViolationException("could not execute statement",
                new org.hibernate.exception.ConstraintViolationException(
                        "could not execute statement", sqlException, (String) null));
    }

    private DataIntegrityViolationException integrityFailureEchoingLookupFk() {
        SQLException sqlException = new SQLException(
                "ERROR: update or delete on table \"document_type\" violates foreign key constraint "
                        + "\"documents_document_type_id_fkey\" on table \"document\"\n"
                        + "  Detail: Key (label)=(fk_metadata_definition_lookup_type) is still referenced.");
        return new DataIntegrityViolationException("could not execute statement", sqlException);
    }

    private MetadataDefinitionEntity definitionEntity(UUID typeId) {
        MetadataDefinitionEntity entity = new MetadataDefinitionEntity();
        entity.setId(UUID.randomUUID());
        entity.setDocumentTypeId(typeId);
        entity.setKey("DATA_ASSINATURA");
        entity.setLabel("Data assinatura");
        entity.setFieldType(MetadataFieldType.DATE);
        entity.setRequired(true);
        entity.setMulti(false);
        entity.setOrdinal(0);
        entity.setSearchable(false);
        entity.setValueRules(new java.util.LinkedHashMap<>());
        return entity;
    }

    @Test
    @DisplayName("whenAddFieldDeclaredRules_thenPersistedWithDefaultsAndScopedArgument")
    void whenAddFieldDeclaredRules_thenPersistedWithDefaultsAndScopedArgument() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        // O corpo carrega um tipo DIFERENTE do path: e a unica forma de a prova de escopo ser
        // falsificavel — se a implementacao usasse field.getDocumentTypeId() (entrada do
        // cliente), o captor abaixo acusaria o id do corpo (RF-MR-11(b), EX-01).
        UUID bodyTypeId = UUID.randomUUID();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(false).when(definitionRepository).existsByTypeAndKey(any(), any());
        doReturn(definitionEntity(existing.getId())).when(definitionRepository)
                .savedAndFlush(any(MetadataDefinitionEntity.class));

        MetadataDefinition input = DocumentTypeFake.fakeField(bodyTypeId);
        input.setFieldType(MetadataFieldType.NUMBER);
        input.setRequired(false);
        input.setValueRules(Map.of("min", 1));
        input.setKey("valor total");

        service.addField(existing.getId(), input);

        ArgumentCaptor<MetadataDefinitionEntity> captor = ArgumentCaptor.forClass(MetadataDefinitionEntity.class);
        verify(definitionRepository).savedAndFlush(captor.capture());
        MetadataDefinitionEntity persisted = captor.getValue();
        assertThat(persisted.getDocumentTypeId()).isEqualTo(existing.getId());
        assertThat(persisted.getDocumentTypeId()).isNotEqualTo(bodyTypeId);
        assertThat(persisted.getKey()).isEqualTo("VALOR_TOTAL");
        assertThat(persisted.isMulti()).isFalse();
        assertThat(persisted.isSearchable()).isFalse();
        assertThat(persisted.getOrdinal()).isZero();
        assertThat(persisted.getValueRules()).containsEntry("min", 1);
        verify(definitionRepository).existsByTypeAndKey(eq(existing.getId()), eq("VALOR_TOTAL"));
        verify(definitionRepository, never()).existsByTypeAndKey(eq(bodyTypeId), any());
        // F-1: save() sem flush deixaria a violacao de uq para o commit, fora do catch.
        verify(definitionRepository, never()).save(any(MetadataDefinitionEntity.class));
    }

    @Test
    @DisplayName("whenUniqueTypeKeyViolated_thenFieldKeyExists")
    void whenUniqueTypeKeyViolated_thenFieldKeyExists() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(false).when(definitionRepository).existsByTypeAndKey(any(), any());
        doThrow(integrityFailure("uq_metadata_definition_type_key")).when(definitionRepository)
                .savedAndFlush(any(MetadataDefinitionEntity.class));

        assertThatThrownBy(() -> service.addField(existing.getId(), DocumentTypeFake.fakeField(existing.getId())))
                .isInstanceOf(FieldKeyExistsException.class);
    }

    @Test
    @DisplayName("whenConstraintNotTypeKey_thenRethrows")
    void whenConstraintNotTypeKey_thenRethrows() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(false).when(definitionRepository).existsByTypeAndKey(any(), any());
        DataIntegrityViolationException checkViolation = integrityFailure("ck_metadata_definition_ordinal");
        doThrow(checkViolation).when(definitionRepository).savedAndFlush(any(MetadataDefinitionEntity.class));

        assertThatThrownBy(() -> service.addField(existing.getId(), DocumentTypeFake.fakeField(existing.getId())))
                .isInstanceOf(BaseException.class)
                .isNotInstanceOf(FieldKeyExistsException.class)
                .hasCause(checkViolation);
    }

    @Test
    @DisplayName("whenDetailEchoesTypeKeyAndNameAbsent_thenRethrowsNot409")
    void whenDetailEchoesTypeKeyAndNameAbsent_thenRethrowsNot409() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(false).when(definitionRepository).existsByTypeAndKey(any(), any());
        // O nome tipado NAO chegou (driver/proxy) e o DETAIL ecoa o literal da uq. Antes do fix o
        // scan da mensagem devolvia "uq_metadata_definition_type_key" e mentia 409; a violacao
        // real e a CHECK do ordinal, entao o unico desfecho honesto e relancar.
        DataIntegrityViolationException misleading = integrityFailureEchoingTypeKey();
        doThrow(misleading).when(definitionRepository).savedAndFlush(any(MetadataDefinitionEntity.class));

        assertThatThrownBy(() -> service.addField(existing.getId(), DocumentTypeFake.fakeField(existing.getId())))
                .as("DETAIL ecoado nao decide nada: sem nome tipado, relanca")
                .isInstanceOf(BaseException.class)
                .isNotInstanceOf(FieldKeyExistsException.class)
                .hasCause(misleading);
    }

    @Test
    @DisplayName("whenLookupTypeFromOtherTenant_thenNotFound")
    void whenLookupTypeFromOtherTenant_thenNotFound() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        UUID lookupTypeId = UUID.randomUUID();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(eq(existing.getId()), any());
        doReturn(Optional.empty()).when(repository).findByIdAndCompany(eq(lookupTypeId), any());

        MetadataDefinition input = DocumentTypeFake.fakeField(existing.getId());
        input.setFieldType(MetadataFieldType.TEXT);
        input.setLookupTypeId(lookupTypeId);

        assertThatThrownBy(() -> service.addField(existing.getId(), input))
                .isInstanceOf(ObjectNotFoundException.class);
        verify(definitionRepository, never()).savedAndFlush(any(MetadataDefinitionEntity.class));
    }

    @Test
    @DisplayName("whenLookupTypeScoped_thenSaved")
    void whenLookupTypeScoped_thenSaved() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        DocumentTypeEntity lookupTarget = DocumentTypeFake.fakeEntity();
        UUID lookupTypeId = lookupTarget.getId();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(eq(existing.getId()), any());
        doReturn(Optional.of(lookupTarget)).when(repository).findByIdAndCompany(eq(lookupTypeId), any());
        doReturn(false).when(definitionRepository).existsByTypeAndKey(any(), any());
        doReturn(definitionEntity(existing.getId())).when(definitionRepository)
                .savedAndFlush(any(MetadataDefinitionEntity.class));

        MetadataDefinition input = DocumentTypeFake.fakeField(existing.getId());
        input.setFieldType(MetadataFieldType.TEXT);
        input.setLookupTypeId(lookupTypeId);

        service.addField(existing.getId(), input);

        verify(repository).findByIdAndCompany(eq(lookupTypeId), eq(DocumentTypeFake.companyId()));
        verify(definitionRepository).savedAndFlush(any(MetadataDefinitionEntity.class));
    }

    @Test
    @DisplayName("whenTwoErrorsCoexist_thenExactlyOneOf422Or404AndNoWrite")
    void whenTwoErrorsCoexist_thenExactlyOneOf422Or404AndNoWrite() {
        // L-3: a ordem do addField NAO esta congelada (SPEC §3.6.2 vale so para o updateField).
        // O que se exige: um unico status do conjunto {422, 404}, nunca 500, e nenhuma linha gravada.
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        UUID foreignLookupTypeId = UUID.randomUUID();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(eq(existing.getId()), any());
        // lenient de proposito: a ordem do addField NAO esta congelada (L-3), logo o stub do lookup
        // pode ou nao ser consumido dependendo do vencedor.
        org.mockito.Mockito.lenient()
                .doReturn(Optional.empty())
                .when(repository).findByIdAndCompany(eq(foreignLookupTypeId), any());

        MetadataDefinition input = DocumentTypeFake.fakeField(existing.getId());
        input.setFieldType(MetadataFieldType.NUMBER);
        input.setLookupTypeId(foreignLookupTypeId);
        input.setValueRules(Map.of("min", 10, "max", 5));

        assertThatThrownBy(() -> service.addField(existing.getId(), input))
                .satisfies(error -> assertThat(error).isInstanceOfAny(
                        MetadataSchemaException.class, ObjectNotFoundException.class));
        verify(definitionRepository, never()).savedAndFlush(any(MetadataDefinitionEntity.class));
    }

    // ---------------------------------------------------------------------
    // BE-15 — updateField: 7 passos na ordem vinculante (SPEC §3.6.2)
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("whenUpdateFieldMutables_thenPersistedWithoutEvent")
    void whenUpdateFieldMutables_thenPersistedWithoutEvent() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));
        doReturn(current).when(definitionRepository).update(any(MetadataDefinitionEntity.class));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("data-assinatura");
        input.setLabel("Data nova");
        input.setFieldType(MetadataFieldType.DATE);
        input.setRequired(false);
        input.setOrdinal(5);
        input.setSearchable(true);
        input.setValueRules(Map.of("min", "2026-01-01", "max", "2026-12-31"));

        MetadataDefinition result = service.updateField(existing.getId(), "DATA_ASSINATURA", input);

        assertThat(result.getLabel()).isEqualTo("Data nova");
        assertThat(result.getOrdinal()).isEqualTo(5);
        assertThat(result.isSearchable()).isTrue();
        assertThat(result.getValueRules()).containsEntry("min", "2026-01-01");
        verify(publisher, never()).publish(any());
    }

    @Test
    @DisplayName("whenKeyDivergesFromPath_thenUnprocessableAndFieldUntouched")
    void whenKeyDivergesFromPath_thenUnprocessableAndFieldUntouched() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("OUTRA_CHAVE");
        input.setLabel("Data nova");
        input.setFieldType(MetadataFieldType.DATE);
        input.setMulti(false);
        input.setSearchable(false);
        input.setValueRules(Map.of());

        assertThatThrownBy(() -> service.updateField(existing.getId(), "DATA_ASSINATURA", input))
                .isInstanceOf(FieldKeyImmutableException.class);
        verify(definitionRepository, never()).update(any());
    }

    @Test
    @DisplayName("whenFieldTypeChanges_thenConflict")
    void whenFieldTypeChanges_thenConflict() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("DATA_ASSINATURA");
        input.setLabel("Data assinatura");
        input.setFieldType(MetadataFieldType.TEXT);
        input.setMulti(false);
        input.setSearchable(false);
        input.setValueRules(Map.of());

        assertThatThrownBy(() -> service.updateField(existing.getId(), "DATA_ASSINATURA", input))
                .isInstanceOf(FieldImmutableException.class);
        verify(definitionRepository, never()).update(any());
    }

    @Test
    @DisplayName("whenMultiChanges_thenConflict")
    void whenMultiChanges_thenConflict() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("DATA_ASSINATURA");
        input.setLabel("Data assinatura");
        input.setFieldType(MetadataFieldType.DATE);
        input.setMulti(true);
        input.setSearchable(false);
        input.setValueRules(Map.of());

        assertThatThrownBy(() -> service.updateField(existing.getId(), "DATA_ASSINATURA", input))
                .isInstanceOf(FieldImmutableException.class);
        verify(definitionRepository, never()).update(any());
    }

    @Test
    @DisplayName("whenLookupTypeChanges_thenConflict")
    void whenLookupTypeChanges_thenConflict() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        current.setFieldType(MetadataFieldType.TEXT);
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("DATA_ASSINATURA");
        input.setLabel("Data assinatura");
        input.setFieldType(MetadataFieldType.TEXT);
        input.setMulti(false);
        input.setSearchable(false);
        input.setLookupTypeId(UUID.randomUUID());
        input.setValueRules(Map.of());

        assertThatThrownBy(() -> service.updateField(existing.getId(), "DATA_ASSINATURA", input))
                .isInstanceOf(FieldImmutableException.class);
        verify(definitionRepository, never()).update(any());
    }

    @Test
    @DisplayName("whenLookupOmitted_thenNoOp")
    void whenLookupOmitted_thenNoOp() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        DocumentTypeEntity lookupTarget = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        current.setFieldType(MetadataFieldType.TEXT);
        current.setLookupTypeId(lookupTarget.getId());
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(eq(existing.getId()), any());
        doReturn(Optional.of(lookupTarget)).when(repository)
                .findByIdAndCompany(eq(lookupTarget.getId()), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));
        doReturn(current).when(definitionRepository).update(any(MetadataDefinitionEntity.class));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("DATA_ASSINATURA");
        input.setLabel("Data assinatura");
        input.setFieldType(MetadataFieldType.TEXT);
        input.setMulti(false);
        input.setSearchable(false);
        input.setLookupTypeId(null);
        input.setValueRules(Map.of());

        MetadataDefinition result = service.updateField(existing.getId(), "DATA_ASSINATURA", input);

        assertThat(result.getLookupTypeId()).isEqualTo(lookupTarget.getId());
        verify(publisher, never()).publish(any());
    }

    @Test
    @DisplayName("whenFieldMissing_thenNotFound")
    void whenFieldMissing_thenNotFound() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.empty()).when(definitionRepository).findByTypeAndKey(any(), any());

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("DATA_ASSINATURA");

        assertThatThrownBy(() -> service.updateField(existing.getId(), "DATA_ASSINATURA", input))
                .isInstanceOf(ObjectNotFoundException.class);
    }

    @Test
    @DisplayName("whenFieldTypeChangesAndSchemaInvalid_thenConflictWinsOverSchema")
    void whenFieldTypeChangesAndSchemaInvalid_thenConflictWinsOverSchema() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("DATA_ASSINATURA");
        input.setLabel("Data assinatura");
        input.setFieldType(MetadataFieldType.TEXT);
        input.setMulti(false);
        input.setSearchable(false);
        input.setValueRules(Map.of("min", 1));

        assertThatThrownBy(() -> service.updateField(existing.getId(), "DATA_ASSINATURA", input))
                .as("409 FIELD_IMMUTABLE antes do 422 de schema (§3.6.2, ordem vinculante)")
                .isInstanceOf(FieldImmutableException.class);
    }

    @Test
    @DisplayName("whenKeyDivergentAndFieldTypeChanged_thenUnprocessableWins")
    void whenKeyDivergentAndFieldTypeChanged_thenUnprocessableWins() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("OUTRA_CHAVE");
        input.setLabel("Data assinatura");
        input.setFieldType(MetadataFieldType.TEXT);
        input.setMulti(false);
        input.setSearchable(false);
        input.setValueRules(Map.of());

        assertThatThrownBy(() -> service.updateField(existing.getId(), "DATA_ASSINATURA", input))
                .isInstanceOf(FieldKeyImmutableException.class);
    }

    @Test
    @DisplayName("whenSchemaInvalidAndLookupForeign_thenSchemaWins")
    void whenSchemaInvalidAndLookupForeign_thenSchemaWins() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        UUID foreignLookupTypeId = UUID.randomUUID();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        current.setFieldType(MetadataFieldType.TEXT);
        current.setLookupTypeId(foreignLookupTypeId);
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(eq(existing.getId()), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("DATA_ASSINATURA");
        input.setLabel("Data assinatura");
        input.setFieldType(MetadataFieldType.TEXT);
        input.setMulti(false);
        input.setSearchable(false);
        input.setLookupTypeId(foreignLookupTypeId);
        input.setValueRules(Map.of("min", 1));

        assertThatThrownBy(() -> service.updateField(existing.getId(), "DATA_ASSINATURA", input))
                .as("422 de schema antes do lookup de §3.6.2 passo 6")
                .isInstanceOf(MetadataSchemaException.class);
        verify(repository, never()).findByIdAndCompany(eq(foreignLookupTypeId), any());
    }

    @Test
    @DisplayName("whenSevenSteps_thenInOrder")
    void whenSevenSteps_thenInOrder() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        DocumentTypeEntity lookupTarget = DocumentTypeFake.fakeEntity();
        UUID lookupTypeId = lookupTarget.getId();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        current.setFieldType(MetadataFieldType.TEXT);
        current.setLookupTypeId(lookupTypeId);
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(eq(existing.getId()), any());
        doReturn(Optional.of(lookupTarget)).when(repository).findByIdAndCompany(eq(lookupTypeId), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));
        doReturn(current).when(definitionRepository).update(any(MetadataDefinitionEntity.class));

        MetadataDefinition input = new MetadataDefinition();
        input.setKey("DATA_ASSINATURA");
        input.setLabel("Data assinatura");
        input.setFieldType(MetadataFieldType.TEXT);
        input.setMulti(false);
        input.setSearchable(true);
        input.setLookupTypeId(lookupTypeId);
        input.setValueRules(Map.of());

        service.updateField(existing.getId(), "DATA_ASSINATURA", input);

        InOrder order = inOrder(repository, definitionRepository);
        order.verify(repository).findByIdAndCompany(eq(existing.getId()), any());
        order.verify(definitionRepository).findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));
        order.verify(repository).findByIdAndCompany(eq(lookupTypeId), any());
        order.verify(definitionRepository).update(any(MetadataDefinitionEntity.class));
    }

    // ---------------------------------------------------------------------
    // BE-16 — delete: deleteByType antes de existsByLookupTypeId + flush vigiado
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("whenDeleteFree_thenDeleteByTypeBeforeLookupCheckAndFlushInsideBlock")
    void whenDeleteFree_thenDeleteByTypeBeforeLookupCheckAndFlushInsideBlock() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(usageProvider).countDocumentsByType(any());

        service.delete(existing.getId());

        InOrder order = inOrder(definitionRepository, repository);
        order.verify(definitionRepository).deleteByType(existing.getId());
        order.verify(definitionRepository).existsByLookupTypeId(existing.getId());
        order.verify(repository).delete(existing);
        order.verify(repository).flush();
    }

    @Test
    @DisplayName("whenLookupReferenceExists_thenLookupTargetInUse")
    void whenLookupReferenceExists_thenLookupTargetInUse() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(usageProvider).countDocumentsByType(any());
        doReturn(true).when(definitionRepository).existsByLookupTypeId(any());

        assertThatThrownBy(() -> service.delete(existing.getId()))
                .isInstanceOf(LookupTargetInUseException.class);
        verify(repository, never()).delete(any());
        verify(repository, never()).flush();
    }

    @Test
    @DisplayName("whenSelfReferencing_thenDeleted")
    void whenSelfReferencing_thenDeleted() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(usageProvider).countDocumentsByType(any());
        doReturn(false).when(definitionRepository).existsByLookupTypeId(any());

        service.delete(existing.getId());

        verify(definitionRepository).deleteByType(existing.getId());
        verify(repository).delete(existing);
        verify(repository).flush();
    }

    @Test
    @DisplayName("whenFkViolationOnFlush_thenMapped")
    void whenFkViolationOnFlush_thenMapped() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(usageProvider).countDocumentsByType(any());
        doReturn(false).when(definitionRepository).existsByLookupTypeId(any());
        doThrow(integrityFailure("fk_metadata_definition_lookup_type")).when(repository).flush();

        assertThatThrownBy(() -> service.delete(existing.getId()))
                .as("corrida entre o passo 4 e o 5: a FK violada no flush vira 409, nunca 500")
                .isInstanceOf(LookupTargetInUseException.class);
    }

    @Test
    @DisplayName("whenSoftDeletedDocumentExists_thenTypeInUseWithAllDocumentsCount")
    void whenSoftDeletedDocumentExists_thenTypeInUseWithAllDocumentsCount() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(usageProvider).countDocumentsByType(any());
        doReturn(1L).when(usageProvider).countAllDocumentsByType(any());

        assertThatThrownBy(() -> service.delete(existing.getId()))
                .as("documento soft-deletado: recusa antes do DELETE, 409 TYPE_IN_USE com contagem total, nunca 500")
                .isInstanceOf(TypeInUseException.class)
                .hasMessageContaining("1");
        verify(usageProvider).countAllDocumentsByType(existing.getId());
        verify(repository, never()).delete(any());
    }

    @Test
    @DisplayName("whenDetailEchoesLookupFkAndNameAbsent_thenRethrowsNot409")
    void whenDetailEchoesLookupFkAndNameAbsent_thenRethrowsNot409() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(usageProvider).countDocumentsByType(any());
        doReturn(false).when(definitionRepository).existsByLookupTypeId(any());
        // FK real e a de documents; o DETAIL ecoa o literal da FK de lookup num valor da linha.
        DataIntegrityViolationException misleading = integrityFailureEchoingLookupFk();
        doThrow(misleading).when(repository).flush();

        assertThatThrownBy(() -> service.delete(existing.getId()))
                .as("eco do DETAIL nao pode virar LOOKUP_TARGET_IN_USE")
                .isInstanceOf(BaseException.class)
                .isNotInstanceOf(LookupTargetInUseException.class)
                .hasCause(misleading);
    }

    // ---------------------------------------------------------------------
    // COV-003 — audit coverage: 1 record per persisted write,
    // fail-closed on recorder failure, 0 on reads.
    // ---------------------------------------------------------------------

    private AuditEventDraft capturedDraft() {
        ArgumentCaptor<AuditEventDraft> captor = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("audit: create records DOCUMENT_TYPE_CREATED once")
    void whenCreateAudit_thenRecordsCreatedOnce() {
        DocumentType input = DocumentTypeFake.fake();
        DocumentTypeEntity saved = DocumentTypeFake.fakeEntity();
        saved.setCode("CONTRATO");
        doReturn(false).when(repository).existsByCompanyAndCode(any(), any());
        doReturn(saved).when(repository).save(any(DocumentTypeEntity.class));

        service.create(input);

        AuditEventDraft draft = capturedDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.DOCUMENT_TYPE_CREATED);
        assertThat(draft.resourceType()).isEqualTo("DOCUMENT_TYPE");
        assertThat(draft.resourceId()).isEqualTo(saved.getId());
        assertThat(draft.outcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(draft.companyId()).isNull();
    }

    @Test
    @DisplayName("audit: recorder failure on create propagates 503")
    void whenCreateRecorderFails_thenPropagates() {
        DocumentType input = DocumentTypeFake.fake();
        DocumentTypeEntity saved = DocumentTypeFake.fakeEntity();
        saved.setCode("CONTRATO");
        doReturn(false).when(repository).existsByCompanyAndCode(any(), any());
        doReturn(saved).when(repository).save(any(DocumentTypeEntity.class));
        doThrow(new AuditUnavailableException("audit unavailable"))
                .when(auditRecorder).record(any(AuditEventDraft.class));

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(AuditUnavailableException.class);
    }

    @Test
    @DisplayName("audit: update records DOCUMENT_TYPE_UPDATED once")
    void whenUpdateAudit_thenRecordsUpdatedOnce() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(existing).when(repository).update(any(DocumentTypeEntity.class));
        doReturn(List.of()).when(definitionRepository).findEffectiveByType(any(), any());
        DocumentType patch = new DocumentType();
        patch.setName("Contrato Novo");

        service.update(existing.getId(), patch);

        AuditEventDraft draft = capturedDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.DOCUMENT_TYPE_UPDATED);
        assertThat(draft.resourceId()).isEqualTo(existing.getId());
    }

    @Test
    @DisplayName("audit: patchStatus records DOCUMENT_TYPE_UPDATED once")
    void whenPatchStatusAudit_thenRecordsUpdatedOnce() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(existing).when(repository).update(any(DocumentTypeEntity.class));
        doReturn(List.of()).when(definitionRepository).findEffectiveByType(any(), any());

        service.patchStatus(existing.getId(), DocumentTypeStatus.BLOCKED);

        AuditEventDraft draft = capturedDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.DOCUMENT_TYPE_UPDATED);
        assertThat(draft.resourceId()).isEqualTo(existing.getId());
        assertThat(draft.details()).contains("BLOCKED");
    }

    @Test
    @DisplayName("audit: delete records DOCUMENT_TYPE_DELETED once")
    void whenDeleteAudit_thenRecordsDeletedOnce() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(usageProvider).countDocumentsByType(any());
        doReturn(false).when(definitionRepository).existsByLookupTypeId(any());

        service.delete(existing.getId());

        AuditEventDraft draft = capturedDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.DOCUMENT_TYPE_DELETED);
        assertThat(draft.resourceId()).isEqualTo(existing.getId());
    }

    @Test
    @DisplayName("audit: addField records FIELD_ADDED once")
    void whenAddFieldAudit_thenRecordsAddedOnce() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(false).when(definitionRepository).existsByTypeAndKey(any(), any());
        MetadataDefinitionEntity saved = DocumentTypeFake.fakeFieldEntity(existing.getId());
        doReturn(saved).when(definitionRepository).savedAndFlush(any(MetadataDefinitionEntity.class));
        MetadataDefinition input = DocumentTypeFake.fakeField(existing.getId());
        input.setKey("data-assinatura");

        service.addField(existing.getId(), input);

        AuditEventDraft draft = capturedDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.FIELD_ADDED);
        assertThat(draft.resourceType()).isEqualTo("DOCUMENT_TYPE");
        assertThat(draft.resourceId()).isEqualTo(existing.getId());
    }

    @Test
    @DisplayName("audit: updateField records FIELD_UPDATED once")
    void whenUpdateFieldAudit_thenRecordsUpdatedOnce() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));
        doReturn(current).when(definitionRepository).update(any(MetadataDefinitionEntity.class));
        MetadataDefinition input = new MetadataDefinition();
        input.setKey("data-assinatura");
        input.setLabel("Data nova");
        input.setFieldType(MetadataFieldType.DATE);
        input.setRequired(false);
        input.setOrdinal(5);
        input.setSearchable(true);
        input.setValueRules(Map.of());

        service.updateField(existing.getId(), "DATA_ASSINATURA", input);

        AuditEventDraft draft = capturedDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.FIELD_UPDATED);
        assertThat(draft.resourceId()).isEqualTo(existing.getId());
    }

    @Test
    @DisplayName("audit: removeField records FIELD_REMOVED once")
    void whenRemoveFieldAudit_thenRecordsRemovedOnce() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        MetadataDefinitionEntity current = definitionEntity(existing.getId());
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(Optional.of(current)).when(definitionRepository)
                .findByTypeAndKey(eq(existing.getId()), eq("DATA_ASSINATURA"));
        doReturn(current).when(definitionRepository).update(any(MetadataDefinitionEntity.class));

        service.removeField(existing.getId(), "DATA_ASSINATURA");

        AuditEventDraft draft = capturedDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.FIELD_REMOVED);
        assertThat(draft.resourceId()).isEqualTo(existing.getId());
    }

    @Test
    @DisplayName("audit: reads record nothing")
    void whenReadsAudit_thenRecordsNothing() throws Exception {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(List.of()).when(definitionRepository).findEffectiveByType(any(), any());
        Page<DocumentTypeEntity> page = new PageImpl<>(List.of(existing));
        doReturn(page).when(repository).findByCompany(any(), any(), any(), any());

        service.findById(existing.getId());
        service.filter(new DocumentTypeFilter(), PageRequest.of(0, 20));

        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
    }
}
