package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * L1-07 / IT-29, IT-30 - ADR-022 §6 item 1: <strong>esconder não é existir</strong>.
 *
 * <p>Hiding the root from a projection does not turn the row into a ghost: {@code GET /{id}} on it
 * still answers {@code 200} (R-5 accepted, the root is a readable structural resource), and the
 * three write routes still answer the immutability error. "Fixing" the 200 would break
 * {@code RootClosedIT} and would make the readiness check unreachable by id.</p>
 */
class RootRowExistenceIT extends AbstractIT {

    @BeforeEach
    void seedRootFixture() {
        resetDatabase();
        seedAclFixtureRows();
        grantRootManage(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP);
    }

    @Test
    @DisplayName("IT-29 GET of the root is still 200 - hidden is not nonexistent")
    void whenRootIsFetchedById_thenItIsStill200() throws Exception {
        MvcResult result = mockMvc.perform(get("/internal/folders/" + FIXTURE_ROOT)
                        .header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(FIXTURE_ROOT.toString()))
                .andExpect(jsonPath("$.code").value("ROOT"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).isNotBlank();
        assertThat(rootCount()).isOne();
    }

    @Test
    @DisplayName("IT-29 the root row is still physically present after every projection was served")
    void whenProjectionsAreServed_thenTheRootRowStillExists() throws Exception {
        mockMvc.perform(get("/internal/folders").header("Authorization", admin()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/folders/tree").header("Authorization", admin()))
                .andExpect(status().isOk());

        assertThat(pathOfRoot()).isEqualTo("/" + FIXTURE_ROOT + "/");
        assertThat(rootCount()).isOne();
    }

    @Test
    @DisplayName("IT-30 rename of the root is still ROOT_IMMUTABLE")
    void whenRootIsRenamed_thenItIsRefused() throws Exception {
        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", admin())
                        .content("{\"name\":\"Outro\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message", org.hamcrest.Matchers.containsString("ROOT_IMMUTABLE")));

        assertThat(pathOfRoot()).isEqualTo("/" + FIXTURE_ROOT + "/");
        assertThat(rootCount()).isOne();
    }

    @Test
    @DisplayName("IT-30 move of the root is still ROOT_IMMUTABLE")
    void whenRootIsMoved_thenItIsRefused() throws Exception {
        mockMvc.perform(post("/internal/folders/" + FIXTURE_ROOT + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", admin())
                        .content("{\"destinationParentId\":\"" + FIXTURE_FOLDER + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message", org.hamcrest.Matchers.containsString("ROOT_IMMUTABLE")));

        assertThat(pathOfRoot()).isEqualTo("/" + FIXTURE_ROOT + "/");
        assertThat(rootCount()).isOne();
    }

    @Test
    @DisplayName("IT-30 delete of the root, even forced, is still ROOT_IMMUTABLE")
    void whenRootIsDeleted_thenItIsRefused() throws Exception {
        mockMvc.perform(delete("/internal/folders/" + FIXTURE_ROOT).param("force", "true")
                        .header("Authorization", admin()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message", org.hamcrest.Matchers.containsString("ROOT_IMMUTABLE")));

        assertThat(pathOfRoot()).isEqualTo("/" + FIXTURE_ROOT + "/");
        assertThat(rootCount()).isOne();
    }

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP,
                "COMPANY_ADMIN");
    }

    private String pathOfRoot() {
        return jdbcTemplate.queryForObject("SELECT path FROM folders WHERE id = ?", String.class, FIXTURE_ROOT);
    }

    private int rootCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND code = 'ROOT'",
                Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }
}
