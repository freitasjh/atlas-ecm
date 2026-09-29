package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * L1-02 / IT-17 - INV-07: the physical root is hidden from a <em>projection</em>, never from a
 * cascade. This is the only write test of the L1 batch, and it is written <strong>before</strong>
 * the filter: no read test can see a truncated cascade, so a filter installed in
 * {@code FolderRepository} - where it would cut the ancestry {@code move} depends on - would leave
 * the whole read suite green.
 *
 * <p>What it pins, in two independent directions:</p>
 * <ul>
 *   <li><strong>positive</strong> - a move of a <em>first-level</em> folder rewrites {@code path} and
 *       {@code depth} of the <em>whole</em> subtree, and the rewritten path still carries the root
 *       segment. This is the direction that rejects the ancestry cut (the root segment dropped from
 *       the cascade prefix).</li>
 *   <li><strong>exact</strong> - the cascade touches <em>exactly</em> the subtree rows: no row inside
 *       it is skipped, and no row outside it (the root above all) is rewritten. The row set is read
 *       straight from the table (R-11 §0.2 item 3), not through the endpoint the move exercises, so
 *       the assertion cannot be satisfied by the same code path that produced the damage.</li>
 * </ul>
 *
 * <p>Note on mutation classes: a predicate of the form {@code code <> 'ROOT'} added to the
 * cascade's WHERE is an <em>equivalent mutant</em> here - the root was never in the rewritten set,
 * because the prefix is the moved folder's own path. The defect worth rejecting is the
 * <em>truncation</em>, and it is the first direction that rejects it.</p>
 */
class FolderSubtreePathRewriteIT extends AbstractIT {

    private static final String FOLDER_PREFIX = "c7a10000-0000-4000-8000-";
    private static final UUID LEVEL_1 = id(1);
    private static final UUID LEVEL_1_DEST = id(2);
    private static final UUID LEVEL_2 = id(3);
    private static final UUID LEVEL_2_SIBLING = id(4);
    private static final UUID LEVEL_3 = id(5);

    @BeforeEach
    void seedSubtreeFixture() {
        resetDatabase();
        insertTenantAndRoot();
        insertSubtree();
    }

    @Test
    @DisplayName("IT-17 INV-07 move of a first-level folder rewrites the whole subtree and keeps the root segment")
    void whenFirstLevelFolderIsMoved_thenWholeSubtreeKeepsTheRootSegment() throws Exception {
        String auth = bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP,
                "COMPANY_ADMIN");

        mockMvc.perform(post("/internal/folders/" + LEVEL_1 + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", auth)
                        .content("{\"destinationParentId\":\"" + LEVEL_1_DEST + "\"}"))
                .andExpect(status().isOk());

        String movedPrefix = "/" + FIXTURE_ROOT + "/" + LEVEL_1_DEST + "/" + LEVEL_1 + "/";
        assertThat(pathOf(LEVEL_1)).isEqualTo(movedPrefix);
        assertThat(pathOf(LEVEL_2)).isEqualTo(movedPrefix + LEVEL_2 + "/");
        assertThat(pathOf(LEVEL_2_SIBLING)).isEqualTo(movedPrefix + LEVEL_2_SIBLING + "/");
        assertThat(pathOf(LEVEL_3)).isEqualTo(movedPrefix + LEVEL_2 + "/" + LEVEL_3 + "/");

        assertThat(depthOf(LEVEL_1)).isEqualTo(2);
        assertThat(depthOf(LEVEL_2)).isEqualTo(3);
        assertThat(depthOf(LEVEL_2_SIBLING)).isEqualTo(3);
        assertThat(depthOf(LEVEL_3)).isEqualTo(4);

        assertThat(parentOf(LEVEL_1)).isEqualTo(LEVEL_1_DEST);
        assertThat(parentOf(LEVEL_2)).isEqualTo(LEVEL_1);
        assertThat(parentOf(LEVEL_3)).isEqualTo(LEVEL_2);
    }

    @Test
    @DisplayName("IT-17 INV-07 the root row survives the cascade intact - neither truncated nor duplicated")
    void whenSubtreeIsMoved_thenTheRootRowIsUntouched() throws Exception {
        String auth = bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP,
                "COMPANY_ADMIN");

        mockMvc.perform(post("/internal/folders/" + LEVEL_1 + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", auth)
                        .content("{\"destinationParentId\":\"" + LEVEL_1_DEST + "\"}"))
                .andExpect(status().isOk());

        assertThat(rootCount()).isOne();
        assertThat(pathOf(FIXTURE_ROOT)).isEqualTo("/" + FIXTURE_ROOT + "/");
        assertThat(depthOf(FIXTURE_ROOT)).isZero();
        assertThat(parentOf(FIXTURE_ROOT)).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM folders WHERE company_id = ?",
                Integer.class, FIXTURE_COMPANY)).isEqualTo(6);
    }

    @Test
    @DisplayName("IT-17 INV-07 the moved subtree is still reachable by GET and by the tree")
    void whenSubtreeIsMoved_thenItIsStillReachable() throws Exception {
        String auth = bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP,
                "COMPANY_ADMIN");

        mockMvc.perform(post("/internal/folders/" + LEVEL_1 + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", auth)
                        .content("{\"destinationParentId\":\"" + LEVEL_1_DEST + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/internal/folders/" + LEVEL_3).header("Authorization", auth))
                .andExpect(status().isOk());
        MvcResult tree = mockMvc.perform(get("/internal/folders/tree").param("depth", "10")
                        .header("Authorization", auth))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(tree.getResponse().getContentAsString()).contains(LEVEL_3.toString());
    }

    /**
     * L1 correction (review 🔴-02): the two tests above prove the cascade <em>did</em> the work; they
     * cannot prove the cascade did not do work it should not have. This one pins the row set exactly,
     * read straight from the table instead of from the endpoint under test.
     */
    @Test
    @DisplayName("IT-17 INV-07 the cascade rewrites exactly the subtree rows - none skipped, none outside")
    void whenSubtreeIsMoved_thenExactlyTheSubtreeRowsAreRewritten() throws Exception {
        String auth = bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP,
                "COMPANY_ADMIN");

        Map<UUID, String> before = pathsById();
        assertThat(before).hasSize(6);

        mockMvc.perform(post("/internal/folders/" + LEVEL_1 + "/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", auth)
                        .content("{\"destinationParentId\":\"" + LEVEL_1_DEST + "\"}"))
                .andExpect(status().isOk());

        Map<UUID, String> after = pathsById();
        assertThat(after).hasSize(6);

        List<UUID> rewritten = after.entrySet().stream()
                .filter(entry -> !Objects.equals(before.get(entry.getKey()), entry.getValue()))
                .map(Map.Entry::getKey)
                .toList();

        assertThat(rewritten)
                .as("the cascade must touch the moved subtree and nothing else")
                .containsExactlyInAnyOrder(LEVEL_1, LEVEL_2, LEVEL_2_SIBLING, LEVEL_3);
        assertThat(rewritten).doesNotContain(FIXTURE_ROOT);
        assertThat(pathOf(FIXTURE_ROOT)).isEqualTo("/" + FIXTURE_ROOT + "/");
        // And no rewritten path lost its ancestry: the root segment is what a truncated cascade drops.
        assertThat(rewritten).allSatisfy(id ->
                assertThat(after.get(id)).as("rewritten path of %s", id).startsWith("/" + FIXTURE_ROOT + "/"));
    }

    /** Every {@code path} of the tenant, read from the table and not through the API. */
    private Map<UUID, String> pathsById() {
        Map<UUID, String> paths = new LinkedHashMap<>();
        jdbcTemplate.query("SELECT id, path FROM folders WHERE company_id = ? ORDER BY id",
                rs -> {
                    paths.put(rs.getObject("id", UUID.class), rs.getString("path"));
                }, FIXTURE_COMPANY);
        return paths;
    }

    /** Exactly the tenant the test needs: no shared fixture folder, so the row count is exact. */
    private void insertTenantAndRoot() {
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, 'Subtree IT', 'Subtree IT', '90000000000772', 'subtree-it', 'ACTIVE', "
                        + "'LEGAL_ENTITY', 'subtree-it@example.invalid', '{}'::jsonb, 'America/Sao_Paulo', "
                        + "'pt_BR', '{}'::jsonb) ON CONFLICT DO NOTHING", FIXTURE_COMPANY);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, 'subtree-admin@example.invalid', 'Subtree Admin', 'ACTIVE') "
                        + "ON CONFLICT DO NOTHING", FIXTURE_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                FIXTURE_ADMIN_MEMBERSHIP, FIXTURE_COMPANY, FIXTURE_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE) "
                        + "ON CONFLICT DO NOTHING", FIXTURE_ROOT, FIXTURE_COMPANY, "/" + FIXTURE_ROOT + "/");
        grantRootManage(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP);
    }

    private void insertSubtree() {
        insertFolder(LEVEL_1, FIXTURE_ROOT, 1);
        insertFolder(LEVEL_1_DEST, FIXTURE_ROOT, 1);
        insertFolder(LEVEL_2, LEVEL_1, 2);
        insertFolder(LEVEL_2_SIBLING, LEVEL_1, 2);
        insertFolder(LEVEL_3, LEVEL_2, 3);
    }

    private void insertFolder(UUID id, UUID parentId, int depth) {
        String parentPath = pathOf(parentId);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', ?, ?, ?, TRUE)",
                id, FIXTURE_COMPANY, parentId, "Pasta " + id, parentPath + id + "/", depth);
    }

    private String pathOf(UUID id) {
        return jdbcTemplate.queryForObject("SELECT path FROM folders WHERE id = ?", String.class, id);
    }

    private int depthOf(UUID id) {
        return jdbcTemplate.queryForObject("SELECT depth FROM folders WHERE id = ?", Integer.class, id);
    }

    private UUID parentOf(UUID id) {
        return (UUID) jdbcTemplate.queryForObject("SELECT parent_id FROM folders WHERE id = ?",
                UUID.class, id);
    }

    private int rootCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND code = 'ROOT'",
                Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }

    private static UUID id(int n) {
        return UUID.fromString(FOLDER_PREFIX + String.format("%012d", n));
    }
}
