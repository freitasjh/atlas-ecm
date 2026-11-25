package br.com.fusionlf.ecm.document.web.internal.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prova sem Docker dos 400 do caso (a): o DTO rejeita o par acoplado incompleto, o par sem tipo,
 * o field fora do formato e o value acima de 512. O shape HTTP completo fica em MetadataFilterIT.
 */
class DocumentFilterDTOValidationTest {

    private static final UUID TYPE_ID = UUID.fromString("c05b0000-0000-4000-8000-000000000001");
    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test
    @DisplayName("ambos ou nenhum: field sozinho e value sozinho violam a regra")
    void whenPairIncomplete_thenViolation() {
        assertThat(violationProperties("CPF", null, TYPE_ID)).contains("metadataPairComplete");
        assertThat(violationProperties(null, "ALVO", TYPE_ID)).contains("metadataPairComplete");
    }

    @Test
    @DisplayName("par completo sem documentTypeId viola a regra")
    void whenPairWithoutDocumentType_thenViolation() {
        assertThat(violationProperties("CPF", "ALVO", null)).contains("metadataPairHasDocumentTypeId");
    }

    @Test
    @DisplayName("field fora de ^[A-Z0-9_]{2,80}$ viola o pattern")
    void whenFieldFormatInvalid_thenViolation() {
        assertThat(violationProperties("cpf-1", "ALVO", TYPE_ID)).contains("metadataField");
    }

    @Test
    @DisplayName("value com 513 chars viola o tamanho; 512 e aceito")
    void whenValueTooLong_thenViolation() {
        assertThat(violationProperties("CPF", "x".repeat(513), TYPE_ID)).contains("metadataValue");
        assertThat(violationProperties("CPF", "x".repeat(512), TYPE_ID)).isEmpty();
    }

    @Test
    @DisplayName("sem metadado o filtro permanece valido")
    void whenNoMetadata_thenNoViolation() {
        assertThat(violationProperties(null, null, null)).isEmpty();
    }

    private static Set<String> violationProperties(String field, String value, UUID documentTypeId) {
        DocumentFilterDTO dto = new DocumentFilterDTO();
        BeanWrapper wrapper = new BeanWrapperImpl(dto);
        if (field != null) {
            wrapper.setPropertyValue("metadataField", field);
        }
        if (value != null) {
            wrapper.setPropertyValue("metadataValue", value);
        }
        if (documentTypeId != null) {
            wrapper.setPropertyValue("documentTypeId", documentTypeId);
        }
        Set<String> properties = new LinkedHashSet<>();
        validator.validate(dto).forEach(violation ->
                properties.add(violation.getPropertyPath().toString()));
        return properties;
    }
}
