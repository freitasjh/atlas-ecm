package br.com.fusionlf.ecm.metadata.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldKeyTest {

    @Test
    @DisplayName("whenRawLowercase_thenNormalizeToUpperSnake")
    void whenRawLowercase_thenNormalizeToUpperSnake() {
        assertThat(FieldKey.of("data-assinatura").value()).isEqualTo("DATA_ASSINATURA");
    }

    @Test
    @DisplayName("whenRawWithAccents_thenStripDiacritics")
    void whenRawWithAccents_thenStripDiacritics() {
        assertThat(FieldKey.of("valôr total").value()).isEqualTo("VALOR_TOTAL");
    }

    @Test
    @DisplayName("whenRawNull_thenThrowDomainException")
    void whenRawNull_thenThrowDomainException() {
        assertThatThrownBy(() -> FieldKey.of(null)).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenRawTooShort_thenThrowDomainException")
    void whenRawTooShort_thenThrowDomainException() {
        assertThatThrownBy(() -> FieldKey.of("x")).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenRawTooLong_thenThrowDomainException")
    void whenRawTooLong_thenThrowDomainException() {
        assertThatThrownBy(() -> FieldKey.of("K".repeat(81))).isInstanceOf(DomainException.class);
    }
}
