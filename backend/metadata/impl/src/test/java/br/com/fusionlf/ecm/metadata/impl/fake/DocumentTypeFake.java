package br.com.fusionlf.ecm.metadata.impl.fake;

import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;

import java.time.LocalDateTime;
import java.util.UUID;

public final class DocumentTypeFake {

    private DocumentTypeFake() {
    }

    public static UUID companyId() {
        return UUID.fromString("22222222-2222-2222-2222-222222222222");
    }

    public static DocumentType fake() {
        DocumentType type = new DocumentType();
        type.setId(UUID.randomUUID());
        type.setCompanyId(companyId());
        type.setCode("CONTRATO");
        type.setName("Contrato");
        type.setDescription("Tipo contrato");
        type.setStatus(DocumentTypeStatus.ACTIVE);
        type.setCreatedBy(UUID.randomUUID());
        type.setCreatedAt(LocalDateTime.now());
        type.setFieldCount(0L);
        return type;
    }

    public static DocumentTypeEntity fakeEntity() {
        DocumentTypeEntity entity = new DocumentTypeEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId());
        entity.setCode("CONTRATO");
        entity.setName("Contrato");
        entity.setDescription("Tipo contrato");
        entity.setStatus(DocumentTypeStatus.ACTIVE);
        entity.setCreatedBy(UUID.randomUUID());
        return entity;
    }

    public static MetadataDefinition fakeField(UUID typeId) {
        MetadataDefinition field = new MetadataDefinition();
        field.setId(UUID.randomUUID());
        field.setDocumentTypeId(typeId);
        field.setKey("DATA_ASSINATURA");
        field.setLabel("Data assinatura");
        field.setFieldType(MetadataFieldType.DATE);
        field.setRequired(true);
        field.setCreatedAt(LocalDateTime.now());
        return field;
    }

    public static MetadataDefinitionEntity fakeFieldEntity(UUID typeId) {
        MetadataDefinitionEntity entity = new MetadataDefinitionEntity();
        entity.setId(UUID.randomUUID());
        entity.setDocumentTypeId(typeId);
        entity.setKey("DATA_ASSINATURA");
        entity.setLabel("Data assinatura");
        entity.setFieldType(MetadataFieldType.DATE);
        entity.setRequired(true);
        return entity;
    }
}
