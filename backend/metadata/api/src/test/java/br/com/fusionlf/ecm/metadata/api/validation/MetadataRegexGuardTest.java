package br.com.fusionlf.ecm.metadata.api.validation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MetadataRegexGuardTest {

    @Test
    @DisplayName("whenSafeRegex_thenAccepted")
    void whenSafeRegex_thenAccepted() {
        assertThat(MetadataRegexGuard.reject("^[0-9]{11}$")).isFalse();
    }

    @Test
    @DisplayName("whenBodyWithPlusAndOuterQuantifier_thenRejected")
    void whenBodyWithPlusAndOuterQuantifier_thenRejected() {
        assertThat(MetadataRegexGuard.reject("(a+)+$")).isTrue();
    }

    @Test
    @DisplayName("whenBodyWithAlternationAndOuterQuantifier_thenRejected")
    void whenBodyWithAlternationAndOuterQuantifier_thenRejected() {
        assertThat(MetadataRegexGuard.reject("(a|aa)*")).isTrue();
    }

    @Test
    @DisplayName("whenBodyWithOptionalAndOuterQuantifier_thenRejected")
    void whenBodyWithOptionalAndOuterQuantifier_thenRejected() {
        assertThat(MetadataRegexGuard.reject("(a?)+$")).isTrue();
    }

    @Test
    @DisplayName("whenBodyWithExactQuantifierAndOuterQuantifier_thenRejected")
    void whenBodyWithExactQuantifierAndOuterQuantifier_thenRejected() {
        assertThat(MetadataRegexGuard.reject("(a{2})+$")).isTrue();
    }

    @Test
    @DisplayName("whenBodyWithStarAndOuterQuantifier_thenRejected")
    void whenBodyWithStarAndOuterQuantifier_thenRejected() {
        assertThat(MetadataRegexGuard.reject("(\\d*)*")).isTrue();
    }

    @Test
    @DisplayName("whenOptionalBodyWithExactOuterQuantifier_thenRejected")
    void whenOptionalBodyWithExactOuterQuantifier_thenRejected() {
        assertThat(MetadataRegexGuard.reject("(a?){25}a{25}")).isTrue();
    }

    @Test
    @DisplayName("whenNamedGroupBodyQuantified_thenRejected")
    void whenNamedGroupBodyQuantified_thenRejected() {
        assertThat(MetadataRegexGuard.reject("(?<nome>a+)+")).isTrue();
    }

    @Test
    @DisplayName("whenNonCapturingGroupBodyQuantified_thenRejected")
    void whenNonCapturingGroupBodyQuantified_thenRejected() {
        assertThat(MetadataRegexGuard.reject("(?:a+)+")).isTrue();
    }

    @Test
    @DisplayName("whenNonCapturingGroupWithSafeBody_thenAccepted")
    void whenNonCapturingGroupWithSafeBody_thenAccepted() {
        assertThat(MetadataRegexGuard.reject("(?:ab){3,}")).isFalse();
    }

    @Test
    @DisplayName("whenEscapedPlusInBody_thenAccepted")
    void whenEscapedPlusInBody_thenAccepted() {
        assertThat(MetadataRegexGuard.reject("(\\+)+")).isFalse();
    }

    @Test
    @DisplayName("whenParenInsideCharClass_thenAccepted")
    void whenParenInsideCharClass_thenAccepted() {
        assertThat(MetadataRegexGuard.reject("[(]+")).isFalse();
    }

    @Test
    @DisplayName("whenRegexWith200Chars_thenAccepted")
    void whenRegexWith200Chars_thenAccepted() {
        assertThat(MetadataRegexGuard.reject("a".repeat(200))).isFalse();
    }

    @Test
    @DisplayName("whenRegexWith201Chars_thenRejected")
    void whenRegexWith201Chars_thenRejected() {
        assertThat(MetadataRegexGuard.reject("a".repeat(201))).isTrue();
    }

    @Test
    @DisplayName("whenInvalidSyntax_thenRejectedByCompilation")
    void whenInvalidSyntax_thenRejectedByCompilation() {
        // "a**" nao casa a denylist (nao ha grupo); a recusa vem da compilacao.
        assertThat(MetadataRegexGuard.reject("a**")).isTrue();
    }

    @Test
    @DisplayName("whenChainOfTopLevelQuantifiers_thenGuardAccepts_documentedResidual")
    void whenChainOfTopLevelQuantifiers_thenGuardAccepts_documentedResidual() {
        assertThat(MetadataRegexGuard.structuralReject(".*.*.*=")).isFalse();
    }

    @Test
    @DisplayName("whenDigitChain_thenGuardAccepts_documentedAlphabetDependentResidual")
    void whenDigitChain_thenGuardAccepts_documentedAlphabetDependentResidual() {
        // Residual declarado: as sondas so tem 'a'/'b'/'!' (nenhum digito), logo a cadeia de
        // quantificadores de nivel superior sobre alfabeto numerico nao e exercitada. Custo real
        // no upload: 16-24 ms por valor de 200 chars, cubico no tamanho do valor (RNF-MR-05).
        assertThat(MetadataRegexGuard.reject("\\d*\\d*\\d*=")).isFalse();
        assertThat(MetadataRegexGuard.reject("[0-9]*[0-9]*[0-9]*=")).isFalse();
    }

    @Test
    @DisplayName("whenProbeExceedsDeadline_thenRejectedByPublicReject")
    void whenProbeExceedsDeadline_thenRejectedByPublicReject() {
        // Camada 4 pela porta publica: ".*.*.*.*=" custa ~n^4/24 e nao fecha no orcamento de
        // 50 ms. Sem assercao de tempo de parede (SPEC RNF-MR-01): so o veredito.
        assertThat(MetadataRegexGuard.reject(".*.*.*.*=")).isTrue();
    }

    @Test
    @DisplayName("whenRejectCalledRepeatedly_thenWarmUpIsIdempotentAndVerdictIsStable")
    void whenRejectCalledRepeatedly_thenWarmUpIsIdempotentAndVerdictIsStable() {
        assertThat(MetadataRegexGuard.reject("^[0-9]{11}$")).isFalse();
        assertThat(MetadataRegexGuard.reject("^[0-9]{11}$")).isFalse();
        assertThat(MetadataRegexGuard.reject("(a+)+$")).isTrue();
    }

    @Test
    @DisplayName("whenProbeInputs_thenSixDistinctShapes")
    void whenProbeInputs_thenSixDistinctShapes() {
        assertThat(MetadataRegexGuard.PROBE_INPUTS).containsExactly(
                "a".repeat(64),
                "a".repeat(64) + "!",
                "ab".repeat(32),
                "a".repeat(24) + "b",
                "a".repeat(31) + "b",
                "a".repeat(200) + "!");
        assertThat(MetadataRegexGuard.PROBE_INPUTS).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("whenProbeDeadline_thenFiftyMillis")
    void whenProbeDeadline_thenFiftyMillis() {
        assertThat(MetadataRegexGuard.PROBE_DEADLINE_MS).isEqualTo(50L);
    }

    @Test
    @DisplayName("whenProbeDeadlineExpired_thenAbortsProbe")
    void whenProbeDeadlineExpired_thenAbortsProbe() {
        Pattern pattern = Pattern.compile("a");

        assertThatThrownBy(() -> MetadataRegexGuard.probe(pattern, System.nanoTime() - 1))
                .isInstanceOf(MetadataRegexGuard.ProbeTimeoutException.class);
    }

}
