package br.com.fusionlf.ecm.bootstrap.it.security;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.security.impl.permission.PermissionCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage A override, sibling of {@code L1EnforcementIT} (SPEC §9.5 fallback).
 *
 * <p>The negative case was prescribed as a {@code @Nested} class of {@code L1EnforcementIT}
 * (T3-04), but the nested override demonstrably does not hold there: the context detector
 * ({@code catalog.stage()}) answered {@code B} inside the nested class and the request answered
 * 400 instead of the L1 403 — the silent same-stage collapse that OP-3 exists to denounce (the
 * outer class carries {@code @TestInstance(PER_CLASS)}; the otherwise identical
 * {@code L1StageBRollbackIT @Nested StageAOverride} holds A). Per the prescribed correction, the
 * case lives here as a top-level class with a class-level pin. {@code L1EnforcementIT} itself
 * stays override-free, so the T3-04 prohibition (no class-level annotation there) still holds and
 * the T3-03 default case cannot silently run under A.</p>
 *
 * <p>Override accounting (SR-17): this is the 6th stage-A class (4 prescribed + option (a) of
 * T3-10 + this sibling). The {@code =A} grep must be recalculated in VERIFY.</p>
 */
@TestPropertySource(properties = "atlas.acl.l1.stage=A")
class L1StageAOverrideIT extends AbstractIT {

    @Autowired
    private PermissionCatalog catalog;

    @Test
    @DisplayName("context detector: resolved stage is A and member lacks FOLDER_WRITE")
    void whenContext_thenStageADetector() {
        assertThat(catalog.stage()).isEqualTo("A");
        assertThat(catalog.grantsRole("FOLDER_WRITE", "COMPANY_MEMBER")).isFalse();
    }

    @Test
    @DisplayName("COMPANY_MEMBER FOLDER_WRITE in stage A -> 403 by L1")
    void whenMemberFolderWriteStageA_then403() throws Exception {
        mockMvc.perform(post("/internal/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .header("Authorization", bearer("COMPANY_MEMBER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }
}
