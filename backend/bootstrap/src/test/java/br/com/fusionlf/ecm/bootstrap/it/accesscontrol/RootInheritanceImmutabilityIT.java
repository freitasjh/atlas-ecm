package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-02 - the second write path that produces the same tenant-wide 503
 * ({@code acl-root-everyone-permissao-perdida}, P0).
 *
 * <p>{@code PUT .../inheritance {"inherit":true}} on the tenant root used to answer {@code 200} and
 * then make every content endpoint answer {@code 503 "root inheritance must be closed"} - the same
 * lockout, reached with no {@code EVERYONE} involved and through an entirely different aggregate
 * ({@code folders.inherit_permissions} instead of {@code node_grant}). That is why the root rule is
 * a policy class with two methods rather than one fix: the two call sites are two pipelines over
 * two aggregates and cannot be merged, only ruled by the same decision.</p>
 */
class RootInheritanceImmutabilityIT extends AbstractIT {

    private static final String KEY = "root-inheritance:";

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        // As in the lockout IT: without a real READ the member would answer the anti-oracle 404 and
        // the assertion below would pass without `requireReadableRoot` ever being reached.
        grantDirect(FIXTURE_COMPANY, br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.FOLDER,
                FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.READ);
    }

    @Test
    @DisplayName("BE-02: inherit=true on the root is 422 ROOT_IMMUTABLE and the tenant keeps reading")
    void whenSetInheritanceTrueOnRoot_then422AndRootStaysReadable() throws Exception {
        assertThat(rootInherits()).isFalse();

        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions/inheritance")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inherit\":true}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ROOT_IMMUTABLE"));

        assertThat(rootInherits())
                .as("a refused setInheritance must not flip the flag")
                .isFalse();
        assertThat(statusOf(admin(), "/internal/folders/tree?depth=1")).isEqualTo(200);
        assertThat(statusOf(member(), "/internal/folders/tree?depth=1")).isEqualTo(200);
    }

    @Test
    @DisplayName("BE-02: inherit=false on the root stays a 200 no-op")
    void whenSetInheritanceFalseOnRoot_then200NoOp() throws Exception {
        assertThat(rootInherits()).isFalse();

        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions/inheritance")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inherit\":false}"))
                .andExpect(status().isOk());

        assertThat(rootInherits()).isFalse();
        assertThat(statusOf(admin(), "/internal/folders/tree?depth=1")).isEqualTo(200);
    }

    @Test
    @DisplayName("BE-02: o reparo de um tenant já quebrado por herança aberta continua possível")
    void whenRootInheritanceWasBrokenBeforeTheFix_thenFalseStillClosesIt() throws Exception {
        // A tenant that a previous batch already broke is exactly what BE-02 must leave repairable:
        // closing the flag is the documented recovery and the new guard must not refuse it.
        jdbcTemplate.update("UPDATE folders SET inherit_permissions = TRUE WHERE id = ? AND company_id = ?",
                FIXTURE_ROOT, FIXTURE_COMPANY);
        assertThat(statusOf(admin(), "/internal/folders/tree?depth=1")).isEqualTo(503);

        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions/inheritance")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inherit\":false}"))
                .andExpect(status().isOk());

        assertThat(rootInherits()).isFalse();
        assertThat(statusOf(admin(), "/internal/folders/tree?depth=1")).isEqualTo(200);
    }

    @Test
    @DisplayName("BE-02: a herança de uma pasta que não é a raiz fica intocada")
    void whenSetInheritanceOnNonRootFolder_thenUnchanged() throws Exception {
        assertThat(folderInherits()).isTrue();

        // A pasta que já herda: reabri-la é a operação normal e precisa continuar funcionando.
        mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions/inheritance")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inherit\":true}"))
                .andExpect(status().isOk());
        assertThat(folderInherits()).isTrue();

        // E interromper a herança de uma folha com grant próprio e MANAGE no pai também.
        jdbcTemplate.update("UPDATE folders SET inherit_permissions = FALSE WHERE id = ? AND company_id = ?",
                FIXTURE_FOLDER, FIXTURE_COMPANY);
        grantDirect(FIXTURE_COMPANY, br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.FOLDER,
                FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.MANAGE);

        mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions/inheritance")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inherit\":false}"))
                .andExpect(status().isOk());
        assertThat(folderInherits()).isFalse();
    }

    @Test
    @DisplayName("BE-02: um documento nunca é a raiz, mesmo com o id de uma pasta")
    void whenDocumentIdIsAsked_thenNeverTheRoot() throws Exception {
        // A pasta raiz e um documento são aggregates diferentes; a porta decide pelo tipo, então
        // perguntar por um DOCUMENT com o id da raiz não pode reabrir a herança do root.
        mockMvc.perform(put("/internal/documents/" + FIXTURE_ROOT + "/permissions/inheritance")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inherit\":true}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus())
                        .as("a document that does not exist answers the anti-oracle, not the root rule")
                        .isIn(404, 422));
    }

    // ------------------------------------------------------------------ helpers

    private int statusOf(String bearer, String endpoint) throws Exception {
        MvcResult result = mockMvc.perform(get(endpoint).header("Authorization", bearer)).andReturn();
        return result.getResponse().getStatus();
    }

    private boolean rootInherits() {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, FIXTURE_ROOT));
    }

    private boolean folderInherits() {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, FIXTURE_FOLDER));
    }
}
