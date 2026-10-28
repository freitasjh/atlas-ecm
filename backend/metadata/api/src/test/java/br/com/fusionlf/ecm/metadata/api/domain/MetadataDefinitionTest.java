package br.com.fusionlf.ecm.metadata.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MetadataDefinitionTest {

    @Test
    @DisplayName("whenNewDefinition_thenMultiDefaultsToFalse")
    void whenNewDefinition_thenMultiDefaultsToFalse() {
        assertThat(new MetadataDefinition().isMulti()).isFalse();
    }

    @Test
    @DisplayName("whenNewDefinition_thenOrdinalDefaultsToZero")
    void whenNewDefinition_thenOrdinalDefaultsToZero() {
        assertThat(new MetadataDefinition().getOrdinal()).isZero();
    }

    @Test
    @DisplayName("whenNewDefinition_thenSearchableDefaultsToFalse")
    void whenNewDefinition_thenSearchableDefaultsToFalse() {
        assertThat(new MetadataDefinition().isSearchable()).isFalse();
    }

    @Test
    @DisplayName("whenValueRulesNull_thenReturnsEmptyMap")
    void whenValueRulesNull_thenReturnsEmptyMap() {
        MetadataDefinition definition = new MetadataDefinition();

        definition.setValueRules(null);

        assertThat(definition.getValueRules()).isNotNull().isEmpty();
    }

    @Test
    @DisplayName("whenNewDefinition_thenGroupKeyIsNull")
    void whenNewDefinition_thenGroupKeyIsNull() {
        assertThat(new MetadataDefinition().getGroupKey()).isNull();
    }

    @Test
    @DisplayName("whenNewDefinition_thenLookupTypeIdIsNull")
    void whenNewDefinition_thenLookupTypeIdIsNull() {
        assertThat(new MetadataDefinition().getLookupTypeId()).isNull();
    }

    @Test
    @DisplayName("whenValueRulesSet_thenReturnsSameContent")
    void whenValueRulesSet_thenReturnsSameContent() {
        MetadataDefinition definition = new MetadataDefinition();

        definition.setValueRules(Map.of("regex", "^[0-9]{11}$"));

        assertThat(definition.getValueRules()).containsEntry("regex", "^[0-9]{11}$");
    }

    @Test
    @DisplayName("whenSettersUsed_thenSixRichFieldsRoundTrip")
    void whenSettersUsed_thenSixRichFieldsRoundTrip() {
        MetadataDefinition definition = new MetadataDefinition();
        UUID lookupTypeId = UUID.randomUUID();

        definition.setMulti(true);
        definition.setOrdinal(7);
        definition.setGroupKey("IDENTIFICACAO");
        definition.setSearchable(true);
        definition.setLookupTypeId(lookupTypeId);
        definition.setValueRules(Map.of("min", 10));

        assertThat(definition.isMulti()).isTrue();
        assertThat(definition.getOrdinal()).isEqualTo(7);
        assertThat(definition.getGroupKey()).isEqualTo("IDENTIFICACAO");
        assertThat(definition.isSearchable()).isTrue();
        assertThat(definition.getLookupTypeId()).isEqualTo(lookupTypeId);
        assertThat(definition.getValueRules()).containsEntry("min", 10);
    }

    @Test
    @DisplayName("whenMetadataFieldType_thenFiveLiteralsIncludingBoolean")
    void whenMetadataFieldType_thenFiveLiteralsIncludingBoolean() {
        assertThat(MetadataFieldType.values()).hasSize(5);
        assertThat(MetadataFieldType.values()).contains(MetadataFieldType.BOOLEAN);
    }
}
