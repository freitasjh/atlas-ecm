package br.com.fusionlf.ecm.security.impl.permission;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SR-10 (INV-06): uma linha INFO por construcao, com o nome da propriedade
 * e o CAMPO stage=(A|B) do valor resolvido — nunca o bruto. Assercao sobre
 * o campo (regex), nunca contains na mensagem ("ACL" contem C).
 */
@ExtendWith(OutputCaptureExtension.class)
class PermissionCatalogStageLogTest {

    private static final Pattern STAGE_FIELD = Pattern.compile("stage=(A|B)\\b");

    @ParameterizedTest
    @ValueSource(strings = {"B", "b", " B ", "\tB\n"})
    void whenNormalizedB_thenLogFieldIsStageB(String input, CapturedOutput output) {
        new PermissionCatalog(input);
        assertThat(output.getAll()).contains("atlas.acl.l1.stage");
        assertThat(STAGE_FIELD.matcher(output.getAll()).results()
                .map(m -> m.group(1)).toList()).contains("B");
        assertThat(output.getAll()).containsPattern("stage=B\\b");
    }

    @ParameterizedTest
    @MethodSource("nonBInputs")
    void whenNonBInput_thenLogFieldIsStageA(String input, CapturedOutput output) {
        new PermissionCatalog(input);
        assertThat(output.getAll()).contains("atlas.acl.l1.stage");
        assertThat(output.getAll()).containsPattern("stage=A\\b");
    }

    @Test
    void whenNullInput_thenLogFieldIsStageA(CapturedOutput output) {
        new PermissionCatalog(null);
        assertThat(output.getAll()).contains("atlas.acl.l1.stage");
        assertThat(output.getAll()).containsPattern("stage=A\\b");
    }

    @ParameterizedTest
    @MethodSource("everyInput")
    void whenAnyInput_thenNeverLogsForeignStageValue(String input, CapturedOutput output) {
        new PermissionCatalog(input);
        assertThat(output.getAll()).doesNotContain("stage=C");
    }

    @ParameterizedTest
    @MethodSource("everyInput")
    void whenAnyInput_thenLogCarriesNoSecret(String input, CapturedOutput output) {
        new PermissionCatalog(input);
        String line = output.getAll();
        assertThat(line).doesNotContain("SELECT");
        assertThat(line).doesNotContain("Exception");
        assertThat(line).doesNotContain("Bearer");
    }

    static Stream<String> nonBInputs() {
        return Stream.of("", " ", "a", "A", " A ", "C", "c", "xpto", "BB");
    }

    static Stream<String> everyInput() {
        return Stream.of("B", "b", " B ", "\tB\n", "", " ", "a", "A", " A ", "C", "xpto");
    }
}
