package br.com.fusionlf.ecm.security.impl.permission;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SR-02, SR-03 (INV-01): a resolucao de estagio e total sobre {A, B}.
 * Somente "B" normalizado (trim + upper) liga o estagio B; todo o resto
 * produz catalogo identico ao de A (lado restritivo, fail-closed).
 */
class PermissionCatalogStageResolutionTest {

    private static final Set<String> STAGE_B_CODES = Set.of(
            "FOLDER_WRITE", "FOLDER_MOVE", "DOCUMENT_WRITE");

    @ParameterizedTest
    @ValueSource(strings = {"B", "b", " B ", "\tB\n"})
    void whenNormalizedB_thenMemberWriteGranted(String input) {
        PermissionCatalog catalog = new PermissionCatalog(input);
        STAGE_B_CODES.forEach(code ->
                assertThat(catalog.grantsRole(code, "COMPANY_MEMBER"))
                        .as("%s granted to COMPANY_MEMBER for input <%s>", code, input)
                        .isTrue());
    }

    @ParameterizedTest
    @MethodSource("nonBInputs")
    void whenNonBInput_thenCatalogIdenticalToStageA(String input) {
        PermissionCatalog actual = new PermissionCatalog(input);
        PermissionCatalog stageA = new PermissionCatalog("A");
        assertThat(actual.allCodes()).containsExactlyInAnyOrderElementsOf(stageA.allCodes());
        assertThat(actual.codesFor("COMPANY_MEMBER"))
                .containsExactlyInAnyOrderElementsOf(stageA.codesFor("COMPANY_MEMBER"));
        assertThat(actual.codesFor("COMPANY_ADMIN"))
                .containsExactlyInAnyOrderElementsOf(stageA.codesFor("COMPANY_ADMIN"));
        STAGE_B_CODES.forEach(code ->
                assertThat(actual.grantsRole(code, "COMPANY_MEMBER"))
                        .as("%s denied to COMPANY_MEMBER for input <%s>", code, input)
                        .isFalse());
    }

    static Stream<String> nonBInputs() {
        return Stream.of("", " ", "a", "A", " A ", "C", "c", "xpto", "BB", "B1");
    }

    @Test
    void whenNullInput_thenCatalogIdenticalToStageA() {
        PermissionCatalog actual = new PermissionCatalog(null);
        PermissionCatalog stageA = new PermissionCatalog("A");
        assertThat(actual.allCodes()).containsExactlyInAnyOrderElementsOf(stageA.allCodes());
        assertThat(actual.codesFor("COMPANY_MEMBER"))
                .containsExactlyInAnyOrderElementsOf(stageA.codesFor("COMPANY_MEMBER"));
    }
}
