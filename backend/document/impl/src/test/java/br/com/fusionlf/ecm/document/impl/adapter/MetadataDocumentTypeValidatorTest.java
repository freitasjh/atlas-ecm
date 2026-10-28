package br.com.fusionlf.ecm.document.impl.adapter;

import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.MetadataInvalidException;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.port.MetadataLookupResolver;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService;
import br.com.fusionlf.ecm.metadata.api.validation.FieldViolation;
import br.com.fusionlf.ecm.metadata.api.validation.MetadataViolationReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Adapter do ponto unico de validacao (SPEC §3.6, §3.7). O teste prova o contrato do
 * {@code DocumentTypeValidator}: JSON malformado vira {@code 406} com lista vazia, tipo de outro
 * tenant vira {@code 404}, e a delegacao real ao {@link br.com.fusionlf.ecm.metadata.api.validation.MetadataValueValidator}
 * aparece pela consulta a porta de lookup.
 */
@ExtendWith(MockitoExtension.class)
class MetadataDocumentTypeValidatorTest {

    private static final UUID TYPE_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID COMPANY_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID OTHER_COMPANY_ID = UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID LOOKUP_TYPE_ID = UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final UUID TARGET_ID = UUID.fromString("55555555-5555-4555-8555-555555555555");

    @Mock
    private DocumentTypeService typeService;
    @Mock
    private MetadataLookupResolver lookup;

    private MetadataDocumentTypeValidator validator;

    @BeforeEach
    void setUp() {
        validator = new MetadataDocumentTypeValidator(typeService, lookup);
    }

    private static DocumentType typeWith(MetadataDefinition... fields) {
        DocumentType type = new DocumentType();
        type.setId(TYPE_ID);
        type.setCompanyId(COMPANY_ID);
        type.setFields(List.of(fields));
        return type;
    }

    private static MetadataDefinition field(String key, MetadataFieldType fieldType, boolean required, int ordinal) {
        MetadataDefinition definition = new MetadataDefinition();
        definition.setKey(key);
        definition.setFieldType(fieldType);
        definition.setRequired(required);
        definition.setOrdinal(ordinal);
        definition.setValueRules(Map.of());
        return definition;
    }

    private static MetadataDefinition lookupField(String key, UUID lookupTypeId) {
        MetadataDefinition definition = field(key, MetadataFieldType.TEXT, false, 0);
        definition.setLookupTypeId(lookupTypeId);
        return definition;
    }

    @Test
    @DisplayName("malformed metadata json -> 406 with EMPTY violations, never 500")
    void whenMalformedJson_then406WithEmptyViolations() {
        doReturn(typeWith(field("CPF", MetadataFieldType.TEXT, true, 0)))
                .when(typeService).findById(TYPE_ID);

        MetadataInvalidException thrown = catchThrowableOfType(
                () -> validator.validate(TYPE_ID, "{not a json", COMPANY_ID),
                MetadataInvalidException.class);

        assertThat(thrown).isNotNull();
        assertThat(thrown.getHttpStatus()).isEqualTo(HttpStatus.NOT_ACCEPTABLE);
        assertThat(thrown.getViolations()).isNotNull().isEmpty();
        assertThat(thrown.code()).isEqualTo("METADATA_INVALID");
        assertThat(thrown.extraBody()).containsEntry("violations", List.of());
        verifyNoInteractions(lookup);
    }

    @Test
    @DisplayName("required field null -> 406 with one REQUIRED_MISSING violation and literal message")
    void whenRequiredMissing_then406WithOneViolation() {
        doReturn(typeWith(field("CPF", MetadataFieldType.TEXT, true, 0)))
                .when(typeService).findById(TYPE_ID);

        MetadataInvalidException thrown = catchThrowableOfType(
                () -> validator.validate(TYPE_ID, "{\"CPF\":null}", COMPANY_ID),
                MetadataInvalidException.class);

        assertThat(thrown).isNotNull();
        assertThat(thrown.getViolations()).containsExactly(
                new FieldViolation("CPF", MetadataViolationReason.REQUIRED_MISSING));
        // A mensagem e literal: nao concatena campo, motivo nem valor (INV-F5).
        assertThat(thrown.getMessage()).isEqualTo("METADATA_INVALID");
    }

    @Test
    @DisplayName("two invalid fields -> immutable copy of two violations")
    void whenTwoInvalidFields_thenImmutableCopyOfTwoViolations() {
        doReturn(typeWith(
                field("CPF", MetadataFieldType.TEXT, true, 0),
                field("VALOR", MetadataFieldType.NUMBER, true, 1)))
                .when(typeService).findById(TYPE_ID);

        MetadataInvalidException thrown = catchThrowableOfType(
                () -> validator.validate(TYPE_ID, "{}", COMPANY_ID),
                MetadataInvalidException.class);

        assertThat(thrown).isNotNull();
        assertThat(thrown.getViolations()).hasSize(2);
        assertThat(thrown.getViolations().get(0).campo()).isEqualTo("CPF");
        assertThat(thrown.getViolations().get(1).campo()).isEqualTo("VALOR");
        assertThatThrownBy(() -> thrown.getViolations().add(
                new FieldViolation("X", MetadataViolationReason.ABOVE_MAX)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("valid payload -> exactly one findById and no exception")
    void whenValidPayload_thenSingleFindById() {
        doReturn(typeWith(field("CPF", MetadataFieldType.TEXT, true, 0)))
                .when(typeService).findById(TYPE_ID);

        validator.validate(TYPE_ID, "{\"CPF\":\"12345678901\"}", COMPANY_ID);

        verify(typeService, times(1)).findById(TYPE_ID);
        verifyNoInteractions(lookup);
    }

    @Test
    @DisplayName("type of another tenant -> 404 without touching the value validator")
    void whenOtherTenantType_then404() {
        DocumentType foreign = new DocumentType();
        foreign.setId(TYPE_ID);
        foreign.setCompanyId(OTHER_COMPANY_ID);
        foreign.setFields(List.of(field("CPF", MetadataFieldType.TEXT, true, 0)));
        doReturn(foreign).when(typeService).findById(TYPE_ID);

        assertThatThrownBy(() -> validator.validate(TYPE_ID, "{}", COMPANY_ID))
                .isInstanceOf(ObjectNotFoundException.class);
        verifyNoInteractions(lookup);
    }

    @Test
    @DisplayName("lookup field -> delegates to MetadataValueValidator (port consulted)")
    void whenLookupNotResolvable_thenLookupNotFoundProvesDelegation() {
        doReturn(typeWith(lookupField("ALVO", LOOKUP_TYPE_ID)))
                .when(typeService).findById(TYPE_ID);
        doReturn(false).when(lookup).canReference(TARGET_ID, LOOKUP_TYPE_ID, COMPANY_ID);

        MetadataInvalidException thrown = catchThrowableOfType(
                () -> validator.validate(TYPE_ID, "{\"ALVO\":\"" + TARGET_ID + "\"}", COMPANY_ID),
                MetadataInvalidException.class);

        assertThat(thrown).isNotNull();
        assertThat(thrown.getViolations()).containsExactly(
                new FieldViolation("ALVO", MetadataViolationReason.LOOKUP_NOT_FOUND));
        verify(lookup).canReference(TARGET_ID, LOOKUP_TYPE_ID, COMPANY_ID);
    }

    @Test
    @DisplayName("no document type -> validation is skipped (no lookup, no findById)")
    void whenNoDocumentType_thenSkips() {
        validator.validate(null, "{\"CPF\":null}", COMPANY_ID);

        verify(typeService, never()).findById(any());
        verifyNoInteractions(lookup);
    }
}
