package br.com.fusionlf.ecm.metadata.impl.validation;

import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.exception.MetadataSchemaException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MetadataSchemaValidatorTest {

    private MetadataDefinition validField() {
        MetadataDefinition field = new MetadataDefinition();
        field.setKey("data-assinatura");
        field.setLabel("Data assinatura");
        field.setFieldType(MetadataFieldType.DATE);
        field.setRequired(true);
        return field;
    }

    @Test
    @DisplayName("whenFieldValid_thenNoException")
    void whenFieldValid_thenNoException() {
        MetadataSchemaValidator.validateField(validField());
    }

    @Test
    @DisplayName("whenFieldNull_thenThrowSchemaInvalid")
    void whenFieldNull_thenThrowSchemaInvalid() {
        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(null))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenKeyInvalid_thenThrowSchemaInvalid")
    void whenKeyInvalid_thenThrowSchemaInvalid() {
        MetadataDefinition field = validField();
        field.setKey("x");
        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenLabelBlank_thenThrowSchemaInvalid")
    void whenLabelBlank_thenThrowSchemaInvalid() {
        MetadataDefinition field = validField();
        field.setLabel(" ");
        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenFieldTypeNull_thenThrowSchemaInvalid")
    void whenFieldTypeNull_thenThrowSchemaInvalid() {
        MetadataDefinition field = validField();
        field.setFieldType(null);
        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenEnumWithoutOptions_thenThrowSchemaInvalid")
    void whenEnumWithoutOptions_thenThrowSchemaInvalid() {
        MetadataDefinition field = validField();
        field.setFieldType(MetadataFieldType.ENUM);
        field.setOptions(" ");
        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenEnumWithOptions_thenNoException")
    void whenEnumWithOptions_thenNoException() {
        MetadataDefinition field = validField();
        field.setFieldType(MetadataFieldType.ENUM);
        field.setOptions("A,B,C");
        MetadataSchemaValidator.validateField(field);
    }

    @Test
    @DisplayName("whenTextWithOptions_thenThrowSchemaInvalid")
    void whenTextWithOptions_thenThrowSchemaInvalid() {
        MetadataDefinition field = validField();
        field.setFieldType(MetadataFieldType.TEXT);
        field.setOptions("A,B");
        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenValidateFieldKey_thenNormalizeUpperSnake")
    void whenValidateFieldKey_thenNormalizeUpperSnake() {
        assertThat(MetadataSchemaValidator.validateFieldKey("valor total")).isEqualTo("VALOR_TOTAL");
    }

    // ---------------------------------------------------------------------
    // BE-11 — value_rules / ordinal / group_key / lookup (SPEC §3.3, §3.6.1)
    // ---------------------------------------------------------------------

    private MetadataDefinition field(MetadataFieldType type) {
        MetadataDefinition field = new MetadataDefinition();
        field.setKey("CAMPO");
        field.setLabel("Campo");
        field.setFieldType(type);
        return field;
    }

    private MetadataDefinition withRules(MetadataFieldType type, Map<String, Object> rules) {
        MetadataDefinition field = field(type);
        field.setValueRules(rules);
        return field;
    }

    @Test
    @DisplayName("whenValueRulesValid_thenNoException")
    void whenValueRulesValid_thenNoException() {
        MetadataDefinition text = withRules(MetadataFieldType.TEXT, Map.of("regex", "^[0-9]{11}$"));
        MetadataSchemaValidator.validateField(text);

        MetadataDefinition number = withRules(MetadataFieldType.NUMBER, Map.of("min", 1, "max", 10));
        MetadataSchemaValidator.validateField(number);
    }

    @Test
    @DisplayName("whenValueRulesUnknownKey_thenThrowSchemaInvalid")
    void whenValueRulesUnknownKey_thenThrowSchemaInvalid() {
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("unknown", "x"));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenFifthKey_thenThrowSchemaInvalid")
    void whenFifthKey_thenThrowSchemaInvalid() {
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("default", "a");
        rules.put("regex", "^a$");
        rules.put("min", "x");
        rules.put("max", "y");
        rules.put("extra", 1);

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(withRules(MetadataFieldType.TEXT, rules)))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenValueRulesNullValue_thenTreatedAsAbsent")
    void whenValueRulesNullValue_thenTreatedAsAbsent() {
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("regex", null);

        MetadataSchemaValidator.validateField(withRules(MetadataFieldType.NUMBER, rules));
    }

    @Test
    @DisplayName("whenRegexOnNonText_thenThrowSchemaInvalid")
    void whenRegexOnNonText_thenThrowSchemaInvalid() {
        MetadataDefinition field = withRules(MetadataFieldType.NUMBER, Map.of("regex", "^[0-9]+$"));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenRegexWithLookup_thenThrowSchemaInvalid")
    void whenRegexWithLookup_thenThrowSchemaInvalid() {
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("regex", "^[0-9]+$"));
        field.setLookupTypeId(UUID.randomUUID());

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenRegexQuotedByGuard_thenThrows")
    void whenRegexQuotedByGuard_thenThrows() {
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("regex", "(a+)+$"));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenRegexAbove200Chars_thenThrowSchemaInvalid")
    void whenRegexAbove200Chars_thenThrowSchemaInvalid() {
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("regex", "a".repeat(201)));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenMinMaxOnText_thenThrowSchemaInvalid")
    void whenMinMaxOnText_thenThrowSchemaInvalid() {
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("min", 1));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenMinGreaterThanMax_thenThrows")
    void whenMinGreaterThanMax_thenThrows() {
        MetadataDefinition field = withRules(MetadataFieldType.NUMBER, Map.of("min", 10, "max", 5));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenDateBoundMalformed_thenThrows")
    void whenDateBoundMalformed_thenThrows() {
        MetadataDefinition field = withRules(MetadataFieldType.DATE, Map.of("min", "10/10/2026"));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenDateBoundsValid_thenNoException")
    void whenDateBoundsValid_thenNoException() {
        MetadataSchemaValidator.validateField(
                withRules(MetadataFieldType.DATE, Map.of("min", "2026-01-01", "max", "2026-12-31")));
    }

    @Test
    @DisplayName("whenDefaultWrongTypeForNumber_thenThrows")
    void whenDefaultWrongTypeForNumber_thenThrows() {
        MetadataDefinition field = withRules(MetadataFieldType.NUMBER, Map.of("default", "abc"));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenDefaultBooleanAsString_thenThrows")
    void whenDefaultBooleanAsString_thenThrows() {
        MetadataDefinition field = withRules(MetadataFieldType.BOOLEAN, Map.of("default", "true"));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenDefaultArrayOnSingleField_thenThrows")
    void whenDefaultArrayOnSingleField_thenThrows() {
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("default", List.of("a")));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenDefaultScalarOnMultiField_thenThrows")
    void whenDefaultScalarOnMultiField_thenThrows() {
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("default", "a"));
        field.setMulti(true);

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenDefaultArrayOnMultiField_thenNoException")
    void whenDefaultArrayOnMultiField_thenNoException() {
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("default", List.of("a", "b")));
        field.setMulti(true);

        MetadataSchemaValidator.validateField(field);
    }

    @Test
    @DisplayName("whenDefaultArrayAbove100Elements_thenThrows")
    void whenDefaultArrayAbove100Elements_thenThrows() {
        List<String> values = new ArrayList<>();
        for (int index = 0; index <= 100; index++) {
            values.add("v");
        }
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("default", values));
        field.setMulti(true);

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenDefaultStringAbove1000Chars_thenThrows")
    void whenDefaultStringAbove1000Chars_thenThrows() {
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("default", "a".repeat(1001)));

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenValueRulesAbove4096Bytes_thenThrows")
    void whenValueRulesAbove4096Bytes_thenThrows() {
        List<String> values = new ArrayList<>();
        for (int index = 0; index < 100; index++) {
            values.add("a".repeat(40));
        }
        MetadataDefinition field = withRules(MetadataFieldType.TEXT, Map.of("default", values));
        field.setMulti(true);

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenOrdinalNegative_thenThrows")
    void whenOrdinalNegative_thenThrows() {
        MetadataDefinition field = field(MetadataFieldType.TEXT);
        field.setOrdinal(-1);

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenOrdinalAboveCeiling_thenThrows")
    void whenOrdinalAboveCeiling_thenThrows() {
        MetadataDefinition field = field(MetadataFieldType.TEXT);
        field.setOrdinal(1_000_001);

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenOrdinalAtCeiling_thenNoException")
    void whenOrdinalAtCeiling_thenNoException() {
        MetadataDefinition field = field(MetadataFieldType.TEXT);
        field.setOrdinal(1_000_000);

        MetadataSchemaValidator.validateField(field);
    }

    @Test
    @DisplayName("whenGroupKeyOutsideRegex_thenThrows")
    void whenGroupKeyOutsideRegex_thenThrows() {
        MetadataDefinition field = field(MetadataFieldType.TEXT);
        field.setGroupKey("X");

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenGroupKeyValid_thenNoException")
    void whenGroupKeyValid_thenNoException() {
        MetadataDefinition field = field(MetadataFieldType.TEXT);
        field.setGroupKey("IDENTIFICACAO");

        MetadataSchemaValidator.validateField(field);
    }

    @Test
    @DisplayName("whenLookupOnNonText_thenThrows")
    void whenLookupOnNonText_thenThrows() {
        MetadataDefinition field = field(MetadataFieldType.NUMBER);
        field.setLookupTypeId(UUID.randomUUID());

        assertThatThrownBy(() -> MetadataSchemaValidator.validateField(field))
                .isInstanceOf(MetadataSchemaException.class);
    }

    @Test
    @DisplayName("whenLookupOnText_thenNoException")
    void whenLookupOnText_thenNoException() {
        MetadataDefinition field = field(MetadataFieldType.TEXT);
        field.setLookupTypeId(UUID.randomUUID());

        MetadataSchemaValidator.validateField(field);
    }
}
