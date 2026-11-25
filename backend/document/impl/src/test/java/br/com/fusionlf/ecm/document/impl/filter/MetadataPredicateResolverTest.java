package br.com.fusionlf.ecm.document.impl.filter;

import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.MetadataFilterFieldNotSearchableException;
import br.com.fusionlf.ecm.document.api.exception.MetadataFilterValueTypeMismatchException;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MetadataPredicateResolverTest {

    private static final UUID COMPANY_A = UUID.fromString("c05b1000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_B = UUID.fromString("c05b1000-0000-4000-8000-000000000002");
    private static final UUID TYPE_ID = UUID.fromString("c05b1000-0000-4000-8000-000000000011");

    @Mock
    private DocumentTypeService typeService;

    private MetadataPredicateResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new MetadataPredicateResolver(typeService);
    }

    @Test
    @DisplayName("TEXT searchable => string predicate, raw value preserved")
    void whenTextScalar_thenStringPredicate() {
        stubType(COMPANY_A, field("CPF", MetadataFieldType.TEXT, true, false));

        assertThat(resolver.resolve(COMPANY_A, TYPE_ID, "CPF", "ALVO"))
                .isEqualTo("{\"CPF\":\"ALVO\"}");
    }

    @Test
    @DisplayName("multi field => array predicate")
    void whenMulti_thenArrayPredicate() {
        stubType(COMPANY_A, field("CPF", MetadataFieldType.TEXT, true, true));

        assertThat(resolver.resolve(COMPANY_A, TYPE_ID, "CPF", "ALVO"))
                .isEqualTo("{\"CPF\":[\"ALVO\"]}");
    }

    @Test
    @DisplayName("NUMBER uses BigDecimal and accepts decimal forms")
    void whenNumber_thenNumericPredicate() {
        stubType(COMPANY_A, field("AMOUNT", MetadataFieldType.NUMBER, true, false));

        assertThat(resolver.resolve(COMPANY_A, TYPE_ID, "AMOUNT", "123.45"))
                .isEqualTo("{\"AMOUNT\":123.45}");
        assertThat(resolver.resolve(COMPANY_A, TYPE_ID, "AMOUNT", "1.0"))
                .isEqualTo("{\"AMOUNT\":1.0}");
    }

    @Test
    @DisplayName("DATE parses ISO yyyy-MM-dd and rejects anything else")
    void whenDate_thenIsoStringPredicate() {
        stubType(COMPANY_A, field("DUE_DATE", MetadataFieldType.DATE, true, false));

        assertThat(resolver.resolve(COMPANY_A, TYPE_ID, "DUE_DATE", "2026-11-17"))
                .isEqualTo("{\"DUE_DATE\":\"2026-11-17\"}");
        assertValueMismatch("DUE_DATE", "17/11/2026");
        assertValueMismatch("DUE_DATE", "2026-02-30");
    }

    @Test
    @DisplayName("BOOLEAN accepts only lowercase true/false")
    void whenBoolean_thenStrictLiteralPredicate() {
        stubType(COMPANY_A, field("ACTIVE", MetadataFieldType.BOOLEAN, true, false));

        assertThat(resolver.resolve(COMPANY_A, TYPE_ID, "ACTIVE", "true"))
                .isEqualTo("{\"ACTIVE\":true}");
        assertThat(resolver.resolve(COMPANY_A, TYPE_ID, "ACTIVE", "false"))
                .isEqualTo("{\"ACTIVE\":false}");
        assertValueMismatch("ACTIVE", "TRUE");
        assertValueMismatch("ACTIVE", "1");
        assertValueMismatch("ACTIVE", "0");
    }

    @Test
    @DisplayName("ENUM and lookup stay text; options and lookup UUID are never validated")
    void whenEnumOrLookup_thenNoVocabularyValidation() {
        MetadataDefinition enumField = field("STATUS", MetadataFieldType.ENUM, true, false);
        enumField.setOptions("[\"A\"]");
        MetadataDefinition lookupField = field("LOOKUP_ID", MetadataFieldType.TEXT, true, false);
        lookupField.setLookupTypeId(UUID.fromString("c05b1000-0000-4000-8000-000000000099"));
        stubType(COMPANY_A, enumField, lookupField);

        assertThat(resolver.resolve(COMPANY_A, TYPE_ID, "STATUS", "FORA_DO_OPTIONS"))
                .isEqualTo("{\"STATUS\":\"FORA_DO_OPTIONS\"}");
        assertThat(resolver.resolve(COMPANY_A, TYPE_ID, "LOOKUP_ID", "not-a-uuid"))
                .isEqualTo("{\"LOOKUP_ID\":\"not-a-uuid\"}");
    }

    @Test
    @DisplayName("unknown key, searchable=false and tombstone share one 422 code")
    void whenFieldNotEligible_thenSingleFieldNotSearchable() {
        MetadataDefinition hidden = field("HIDDEN", MetadataFieldType.TEXT, false, false);
        MetadataDefinition tomb = field("GONE", MetadataFieldType.TEXT, true, false);
        tomb.setDeprecatedAt(LocalDateTime.now());
        stubType(COMPANY_A, hidden, tomb);

        assertFieldNotSearchable("NAO_EXISTE");
        assertFieldNotSearchable("HIDDEN");
        assertFieldNotSearchable("GONE");
    }

    @Test
    @DisplayName("invalid NUMBER value => 422 without echoing the submitted value")
    void whenInvalidNumber_thenValueMismatchWithoutEcho() {
        stubType(COMPANY_A, field("AMOUNT", MetadataFieldType.NUMBER, true, false));

        assertValueMismatch("AMOUNT", "secret-value-42");
    }

    @Test
    @DisplayName("missing type and type of another tenant => byte-identical 404")
    void whenTypeOutOfScope_thenUniformNotFound() {
        when(typeService.findById(TYPE_ID)).thenThrow(new ObjectNotFoundException("different message"))
                .thenReturn(type(COMPANY_B, field("CPF", MetadataFieldType.TEXT, true, false)));

        String expected = "Document type not found: " + TYPE_ID;
        assertThatThrownBy(() -> resolver.resolve(COMPANY_A, TYPE_ID, "CPF", "ALVO"))
                .isInstanceOf(ObjectNotFoundException.class)
                .hasMessage(expected);
        assertThatThrownBy(() -> resolver.resolve(COMPANY_A, TYPE_ID, "CPF", "ALVO"))
                .isInstanceOf(ObjectNotFoundException.class)
                .hasMessage(expected);
    }

    @Test
    @DisplayName("new exceptions carry a static code, 422 and no CodedException")
    void whenRefusalExceptions_thenStableContract() {
        MetadataFilterFieldNotSearchableException fieldRefusal =
                new MetadataFilterFieldNotSearchableException();
        MetadataFilterValueTypeMismatchException valueRefusal =
                new MetadataFilterValueTypeMismatchException();

        assertThat(fieldRefusal.getMessage())
                .isEqualTo(MetadataFilterFieldNotSearchableException.CODE)
                .isEqualTo("METADATA_FIELD_NOT_SEARCHABLE");
        assertThat(valueRefusal.getMessage())
                .isEqualTo(MetadataFilterValueTypeMismatchException.CODE)
                .isEqualTo("METADATA_VALUE_TYPE_MISMATCH");
        assertThat(fieldRefusal.getHttpStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(valueRefusal.getHttpStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(fieldRefusal).isNotInstanceOf(CodedException.class);
        assertThat(valueRefusal).isNotInstanceOf(CodedException.class);
    }

    private void stubType(UUID companyId, MetadataDefinition... fields) {
        when(typeService.findById(TYPE_ID)).thenReturn(type(companyId, fields));
    }

    private DocumentType type(UUID companyId, MetadataDefinition... fields) {
        DocumentType type = new DocumentType();
        type.setId(TYPE_ID);
        type.setCompanyId(companyId);
        type.setFields(List.of(fields));
        return type;
    }

    private MetadataDefinition field(String key, MetadataFieldType fieldType,
                                     boolean searchable, boolean multi) {
        MetadataDefinition field = new MetadataDefinition();
        field.setKey(key);
        field.setFieldType(fieldType);
        field.setSearchable(searchable);
        field.setMulti(multi);
        return field;
    }

    private void assertFieldNotSearchable(String key) {
        assertThatThrownBy(() -> resolver.resolve(COMPANY_A, TYPE_ID, key, "submitted-secret"))
                .isInstanceOf(MetadataFilterFieldNotSearchableException.class)
                .hasMessage(MetadataFilterFieldNotSearchableException.CODE)
                .hasMessageNotContaining("submitted-secret");
    }

    private void assertValueMismatch(String key, String rawValue) {
        assertThatThrownBy(() -> resolver.resolve(COMPANY_A, TYPE_ID, key, rawValue))
                .isInstanceOf(MetadataFilterValueTypeMismatchException.class)
                .hasMessage(MetadataFilterValueTypeMismatchException.CODE)
                .hasMessageNotContaining(rawValue);
    }
}
