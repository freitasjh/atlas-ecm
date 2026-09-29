package br.com.fusionlf.ecm.metadata.impl.validation;

import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.exception.MetadataSchemaException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
}
