package br.com.fusionlf.ecm.document.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FolderNameTest {

    @Test
    @DisplayName("whenNameValid_thenTrimmed")
    void whenNameValid_thenTrimmed() {
        assertThat(FolderName.of("  Financeiro  ").value()).isEqualTo("Financeiro");
    }

    @Test
    @DisplayName("whenNameBlank_thenThrowDomain")
    void whenNameBlank_thenThrowDomain() {
        assertThatThrownBy(() -> FolderName.of(" "))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenNameTooShort_thenThrowDomain")
    void whenNameTooShort_thenThrowDomain() {
        assertThatThrownBy(() -> FolderName.of("A"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenNameWithSlash_thenThrowDomain")
    void whenNameWithSlash_thenThrowDomain() {
        assertThatThrownBy(() -> FolderName.of("A/B"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenNameNull_thenThrowDomain")
    void whenNameNull_thenThrowDomain() {
        assertThatThrownBy(() -> FolderName.of(null))
                .isInstanceOf(DomainException.class);
    }
}
