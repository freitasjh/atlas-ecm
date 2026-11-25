package br.com.fusionlf.ecm.document.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * C-06 / D-03 — the MAJOR.MINOR label is derived from the ordered kind history.
 *
 * <p>The literals below are the contract itself: the dense {@code version_number} must never be
 * used as the minor component, and the first version is always {@code 1.0}, whatever its kind.</p>
 */
class VersionLabelTest {

    @Test
    @DisplayName("contract sequence: 1.0, 1.1, 1.3, 1.4, 2.0")
    void whenPrefixesOfContractHistory_thenLabelMatchesLiterals() {
        List<VersionKind> kinds = new ArrayList<>(List.of(VersionKind.MINOR));
        assertThat(VersionLabel.of(kinds)).isEqualTo("1.0");

        kinds.add(VersionKind.MINOR);
        assertThat(VersionLabel.of(kinds)).isEqualTo("1.1");

        kinds.add(VersionKind.MINOR);
        kinds.add(VersionKind.MINOR);
        assertThat(VersionLabel.of(kinds)).isEqualTo("1.3");

        kinds.add(VersionKind.MINOR);
        assertThat(VersionLabel.of(kinds)).isEqualTo("1.4");

        kinds.add(VersionKind.MAJOR);
        assertThat(VersionLabel.of(kinds)).isEqualTo("2.0");
    }

    @Test
    @DisplayName("first MAJOR is still 1.0, never 2.0 or 0.1")
    void whenSingleMajorVersion_thenLabelIsOneZero() {
        assertThat(VersionLabel.of(List.of(VersionKind.MAJOR))).isEqualTo("1.0");
    }

    @Test
    @DisplayName("a MINOR after a MAJOR continues from the new major")
    void whenMinorAfterMajor_thenMinorIncrementsFromZero() {
        assertThat(VersionLabel.of(List.of(
                VersionKind.MINOR, VersionKind.MAJOR, VersionKind.MINOR)))
                .isEqualTo("2.1");
    }

    @Test
    @DisplayName("an empty history has no label")
    void whenEmptyHistory_thenIllegalArgumentException() {
        assertThatThrownBy(() -> VersionLabel.of(List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("a null history has no label")
    void whenNullHistory_thenIllegalArgumentException() {
        assertThatThrownBy(() -> VersionLabel.of(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
