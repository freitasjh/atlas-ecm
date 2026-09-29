package br.com.fusionlf.ecm.organization.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GroupCodeTest {

    @Test
    @DisplayName("whenNormalizeSimple_thenReturnUpperSnake")
    void whenNormalizeSimple_thenReturnUpperSnake() {
        assertThat(GroupCode.of("financeiro q1").value()).isEqualTo("FINANCEIRO_Q1");
    }

    @Test
    @DisplayName("whenNormalizeAccents_thenStripDiacritics")
    void whenNormalizeAccents_thenStripDiacritics() {
        assertThat(GroupCode.of("FINÂNCEIRO").value()).isEqualTo("FINANCEIRO");
        assertThat(GroupCode.of(" Rh - çã ").value()).isEqualTo("RH_CA");
    }

    @Test
    @DisplayName("whenNormalizeAlreadyNormalized_thenIdempotent")
    void whenNormalizeAlreadyNormalized_thenIdempotent() {
        assertThat(GroupCode.of("FINANCEIRO_Q1").value()).isEqualTo("FINANCEIRO_Q1");
        assertThat(GroupCode.normalize("FINANCEIRO_Q1")).isEqualTo("FINANCEIRO_Q1");
    }

    @Test
    @DisplayName("whenCodeTooShort_thenThrowDomainException")
    void whenCodeTooShort_thenThrowDomainException() {
        assertThatThrownBy(() -> GroupCode.of("x"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> GroupCode.of("  "))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> GroupCode.of(null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenCodeTooLong_thenThrowDomainException")
    void whenCodeTooLong_thenThrowDomainException() {
        assertThatThrownBy(() -> GroupCode.of("A".repeat(61)))
                .isInstanceOf(DomainException.class);
    }
}
