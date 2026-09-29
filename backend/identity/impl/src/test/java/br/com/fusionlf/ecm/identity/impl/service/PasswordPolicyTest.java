package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordPolicyTest {

    @Test
    void whenCompliant_thenNoThrow() {
        assertThatCode(() -> PasswordPolicy.requireCompliant("Atlas@123"))
                .doesNotThrowAnyException();
    }

    @Test
    void whenTooShort_thenThrow() {
        assertThatThrownBy(() -> PasswordPolicy.requireCompliant("At@1ab"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenMissingUppercase_thenThrow() {
        assertThatThrownBy(() -> PasswordPolicy.requireCompliant("atlas@123"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenMissingLowercase_thenThrow() {
        assertThatThrownBy(() -> PasswordPolicy.requireCompliant("ATLAS@123"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenMissingDigit_thenThrow() {
        assertThatThrownBy(() -> PasswordPolicy.requireCompliant("Atlas@xxx"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenMissingSpecial_thenThrow() {
        assertThatThrownBy(() -> PasswordPolicy.requireCompliant("Atlas1234"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenBlank_thenThrow() {
        assertThatThrownBy(() -> PasswordPolicy.requireCompliant(null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenTooLong_thenThrow() {
        assertThatThrownBy(() -> PasswordPolicy.requireCompliant("Aa1@" + "x".repeat(125)))
                .isInstanceOf(DomainException.class);
    }
}
