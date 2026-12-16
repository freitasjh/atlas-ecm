package br.com.fusionlf.ecm.audit.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Value pins for the C-11 retention enums (SPEC §5.5): exact constants,
 * exact order, one enum per file.
 */
class RetentionEnumsTest {

    @Test
    @DisplayName("RetentionScope is exactly GLOBAL, TENANT, TYPE")
    void whenRetentionScopeInspected_thenFrozenValues() {
        assertThat(RetentionScope.values())
                .containsExactly(RetentionScope.GLOBAL, RetentionScope.TENANT, RetentionScope.TYPE);
    }

    @Test
    @DisplayName("RunStatus is exactly RUNNING, COMPLETED, FAILED, REJECTED")
    void whenRunStatusInspected_thenFrozenValues() {
        assertThat(RunStatus.values())
                .containsExactly(RunStatus.RUNNING, RunStatus.COMPLETED, RunStatus.FAILED, RunStatus.REJECTED);
    }

    @Test
    @DisplayName("RunKind is exactly PURGE, ERASURE")
    void whenRunKindInspected_thenFrozenValues() {
        assertThat(RunKind.values())
                .containsExactly(RunKind.PURGE, RunKind.ERASURE);
    }
}
