package br.com.fusionlf.ecm.metadata.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeFilter;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.exception.FieldKeyExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.MetadataSchemaException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeCodeExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeImmutableFieldException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeInUseException;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeUsageProvider;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;
import br.com.fusionlf.ecm.metadata.impl.fake.DocumentTypeFake;
import br.com.fusionlf.ecm.metadata.impl.repository.DocumentTypeRepository;
import br.com.fusionlf.ecm.metadata.impl.repository.MetadataDefinitionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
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
        doReturn(List.of()).when(definitionRepository).findByType(any());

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
        doReturn(saved).when(definitionRepository).save(any(MetadataDefinitionEntity.class));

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
                .isInstanceOf(ObjectNotFoundException.class);
    }

    @Test
    @DisplayName("whenPatchStatus_thenReturnBlocked")
    void whenPatchStatus_thenReturnBlocked() {
        DocumentTypeEntity existing = DocumentTypeFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(existing).when(repository).update(any(DocumentTypeEntity.class));
        doReturn(List.of()).when(definitionRepository).findByType(any());

        DocumentType result = service.patchStatus(existing.getId(), DocumentTypeStatus.BLOCKED);

        assertThat(result.getStatus()).isEqualTo(DocumentTypeStatus.BLOCKED);
    }
}
