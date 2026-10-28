package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.metadata.api.validation.FieldViolation;
import br.com.fusionlf.ecm.metadata.api.validation.MetadataViolationReason;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Invariantes do contrato de erro do {@code 406} (SPEC §3.7): lista nunca {@code null}, sempre
 * imutavel (copia defensiva de lista mutavel do chamador), {@code message} literal e status da
 * propria excecao — as tres condicoes que o {@code extraBody()} exige para nao estourar
 * {@code NPE} dentro do handler.
 */
class MetadataInvalidExceptionTest {

    private static FieldViolation violation(String field, MetadataViolationReason reason) {
        return new FieldViolation(field, reason);
    }

    @Test
    void whenListNull_thenViolationsEmptyAndNeverNull() {
        MetadataInvalidException ex = new MetadataInvalidException(null);

        assertThat(ex.getViolations()).isNotNull().isEmpty();
        assertThat(ex.extraBody()).containsEntry("violations", List.of());
    }

    @Test
    void whenMutableList_thenDefensiveImmutableCopy() {
        List<FieldViolation> mutable = new ArrayList<>();
        mutable.add(violation("CPF", MetadataViolationReason.REQUIRED_MISSING));

        MetadataInvalidException ex = new MetadataInvalidException(mutable);
        mutable.add(violation("VALOR", MetadataViolationReason.BELOW_MIN));

        assertThat(ex.getViolations()).hasSize(1);
        assertThatThrownBy(() -> ex.getViolations().add(
                violation("OUTRO", MetadataViolationReason.ABOVE_MAX)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void whenCreated_then406WithLiteralMessageAndCode() {
        MetadataInvalidException ex = new MetadataInvalidException(
                List.of(violation("CPF", MetadataViolationReason.REQUIRED_MISSING)));

        assertThat(ex.getHttpStatus()).isEqualTo(HttpStatus.NOT_ACCEPTABLE);
        assertThat(ex.getMessage()).isEqualTo("METADATA_INVALID");
        assertThat(ex.code()).isEqualTo("METADATA_INVALID");
        assertThat(ex.extraBody()).containsKey("violations");
    }
}
