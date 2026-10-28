package br.com.fusionlf.ecm.metadata.impl.mapper;

import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentTypeDomainMapperTest {

    private final DocumentTypeDomainMapper mapper = DocumentTypeDomainMapper.of();

    private MetadataDefinition fullField(UUID typeId) {
        MetadataDefinition field = new MetadataDefinition();
        field.setId(UUID.randomUUID());
        field.setDocumentTypeId(typeId);
        field.setKey("VALOR_TOTAL");
        field.setLabel("Valor total");
        field.setFieldType(MetadataFieldType.NUMBER);
        field.setRequired(true);
        field.setOptions("A,B");
        field.setMulti(true);
        field.setOrdinal(7);
        field.setGroupKey("IDENTIFICACAO");
        field.setSearchable(true);
        field.setLookupTypeId(UUID.randomUUID());
        field.setValueRules(Map.of("min", 1, "max", 10));
        return field;
    }

    @Test
    @DisplayName("whenFullDomain_thenRoundTripKeepsTheSixFields")
    void whenFullDomain_thenRoundTripKeepsTheSixFields() {
        MetadataDefinition origin = fullField(UUID.randomUUID());

        MetadataDefinitionEntity entity = mapper.toEntity(origin);
        MetadataDefinition roundTrip = mapper.toDomain(entity);

        assertThat(roundTrip.isMulti()).isTrue();
        assertThat(roundTrip.getOrdinal()).isEqualTo(7);
        assertThat(roundTrip.getGroupKey()).isEqualTo("IDENTIFICACAO");
        assertThat(roundTrip.isSearchable()).isTrue();
        assertThat(roundTrip.getLookupTypeId()).isEqualTo(origin.getLookupTypeId());
        assertThat(roundTrip.getValueRules()).containsEntry("min", 1).containsEntry("max", 10);
        assertThat(roundTrip.getLabel()).isEqualTo("Valor total");
        assertThat(roundTrip.getFieldType()).isEqualTo(MetadataFieldType.NUMBER);
    }

    @Test
    @DisplayName("whenValueRulesEmpty_thenEntityReceivesEmptyMap")
    void whenValueRulesEmpty_thenEntityReceivesEmptyMap() {
        MetadataDefinition origin = fullField(UUID.randomUUID());
        origin.setValueRules(null);

        MetadataDefinitionEntity entity = mapper.toEntity(origin);

        assertThat(entity.getValueRules()).isNotNull().isEmpty();
    }

    @Test
    @DisplayName("whenNullableFieldsNull_thenRoundTripKeepsNull")
    void whenNullableFieldsNull_thenRoundTripKeepsNull() {
        MetadataDefinition origin = fullField(UUID.randomUUID());
        origin.setGroupKey(null);
        origin.setLookupTypeId(null);

        MetadataDefinition roundTrip = mapper.toDomain(mapper.toEntity(origin));

        assertThat(roundTrip.getGroupKey()).isNull();
        assertThat(roundTrip.getLookupTypeId()).isNull();
    }

    @Test
    @DisplayName("whenEntityHasNullValueRules_thenDomainReceivesEmptyMap")
    void whenEntityHasNullValueRules_thenDomainReceivesEmptyMap() {
        MetadataDefinitionEntity entity = new MetadataDefinitionEntity();
        entity.setId(UUID.randomUUID());
        entity.setValueRules(null);

        MetadataDefinition domain = mapper.toDomain(entity);

        assertThat(domain.getValueRules()).isNotNull().isEmpty();
        assertThat(domain.isMulti()).isFalse();
        assertThat(domain.getOrdinal()).isZero();
        assertThat(domain.isSearchable()).isFalse();
    }

    @Test
    @DisplayName("whenDomainValueRules_thenEntityGetsACopy")
    void whenDomainValueRules_thenEntityGetsACopy() {
        MetadataDefinition origin = fullField(UUID.randomUUID());
        origin.setValueRules(Map.of("default", List.of("a")));

        MetadataDefinitionEntity entity = mapper.toEntity(origin);

        assertThat(entity.getValueRules()).containsEntry("default", List.of("a"));
    }
}
