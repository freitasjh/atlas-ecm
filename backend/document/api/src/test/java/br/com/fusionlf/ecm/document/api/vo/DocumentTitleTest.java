package br.com.fusionlf.ecm.document.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentTitleTest {

    @Test
    @DisplayName("valid title -> trimmed value")
    void whenValidTitle_thenReturnTrimmed() {
        assertThat(DocumentTitle.of("  Contrato  ").value()).isEqualTo("Contrato");
    }

    @Test
    @DisplayName("short title -> 400")
    void whenShortTitle_thenThrow() {
        assertThatThrownBy(() -> DocumentTitle.of("A")).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("blank title -> 400")
    void whenBlankTitle_thenThrow() {
        assertThatThrownBy(() -> DocumentTitle.of("  ")).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("oversize title -> 400")
    void whenOversizeTitle_thenThrow() {
        assertThatThrownBy(() -> DocumentTitle.of("A".repeat(201))).isInstanceOf(DomainException.class);
    }
}
