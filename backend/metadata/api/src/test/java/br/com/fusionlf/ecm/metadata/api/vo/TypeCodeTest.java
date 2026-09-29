package br.com.fusionlf.ecm.metadata.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TypeCodeTest {

    @Test
    @DisplayName("whenRawLowercaseWithDash_thenNormalizeToUpperSnake")
    void whenRawLowercaseWithDash_thenNormalizeToUpperSnake() {
        assertThat(TypeCode.of("contrato-x").value()).isEqualTo("CONTRATO_X");
    }

    @Test
    @DisplayName("whenRawWithAccentsAndSpaces_thenStripDiacriticsAndNormalize")
    void whenRawWithAccentsAndSpaces_thenStripDiacriticsAndNormalize() {
        assertThat(TypeCode.of("  certidão de óbito ").value()).isEqualTo("CERTIDAO_DE_OBITO");
    }

    @Test
    @DisplayName("whenRawAlreadyNormalized_thenKeepValue")
    void whenRawAlreadyNormalized_thenKeepValue() {
        assertThat(TypeCode.of("CONTRATO_X1").value()).isEqualTo("CONTRATO_X1");
    }

    @Test
    @DisplayName("whenRawNull_thenThrowDomainException")
    void whenRawNull_thenThrowDomainException() {
        assertThatThrownBy(() -> TypeCode.of(null)).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenRawTooShort_thenThrowDomainException")
    void whenRawTooShort_thenThrowDomainException() {
        assertThatThrownBy(() -> TypeCode.of("a")).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenRawTooLong_thenThrowDomainException")
    void whenRawTooLong_thenThrowDomainException() {
        assertThatThrownBy(() -> TypeCode.of("A".repeat(61))).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenRawOnlySeparators_thenThrowDomainException")
    void whenRawOnlySeparators_thenThrowDomainException() {
        assertThatThrownBy(() -> TypeCode.of("---")).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenSameValue_thenEqualsAndHashCodeMatch")
    void whenSameValue_thenEqualsAndHashCodeMatch() {
        assertThat(TypeCode.of("contrato")).isEqualTo(TypeCode.of("CONTRATO"));
        assertThat(TypeCode.of("contrato").hashCode()).isEqualTo(TypeCode.of("CONTRATO").hashCode());
        assertThat(TypeCode.of("contrato").toString()).isEqualTo("CONTRATO");
    }
}
