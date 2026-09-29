package br.com.fusionlf.ecm.metadata.api.converter;

import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentTypeConverterTest {

    private final DocumentTypeConverter converter = DocumentTypeConverter.of();

    @Test
    @DisplayName("whenCopyValid_thenAllFieldsCopied")
    void whenCopyValid_thenAllFieldsCopied() {
        DocumentType source = new DocumentType();
        source.setId(UUID.randomUUID());
        source.setCompanyId(UUID.randomUUID());
        source.setCode("CONTRATO");
        source.setName("Contrato");
        source.setStatus(DocumentTypeStatus.ACTIVE);
        source.setFieldCount(3L);

        DocumentType copy = converter.copy(source);

        assertThat(copy).isNotSameAs(source);
        assertThat(copy.getId()).isEqualTo(source.getId());
        assertThat(copy.getCode()).isEqualTo("CONTRATO");
        assertThat(copy.getFieldCount()).isEqualTo(3L);
    }

    @Test
    @DisplayName("whenCopyNull_thenReturnNull")
    void whenCopyNull_thenReturnNull() {
        assertThat(converter.copy(null)).isNull();
    }

    @Test
    @DisplayName("whenToStatusLowercase_thenParseUppercase")
    void whenToStatusLowercase_thenParseUppercase() {
        assertThat(converter.toStatus("blocked")).isEqualTo(DocumentTypeStatus.BLOCKED);
        assertThat(converter.toStatus(null)).isNull();
    }

    @Test
    @DisplayName("whenToFieldTypeMixed_thenParseUppercase")
    void whenToFieldTypeMixed_thenParseUppercase() {
        assertThat(converter.toFieldType("enum")).isEqualTo(MetadataFieldType.ENUM);
        assertThat(converter.toFieldType(null)).isNull();
    }

    @Test
    @DisplayName("whenToStatusUnknown_thenThrowIllegalArgument")
    void whenToStatusUnknown_thenThrowIllegalArgument() {
        assertThatThrownBy(() -> converter.toStatus("UNKNOWN")).isInstanceOf(IllegalArgumentException.class);
    }
}
