package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * L1-01 / G-04 - RF-01 / INV-06 / INV-16: <strong>detector of root reintroduction</strong>.
 *
 * <p>It exists in L1, not in L7: a detector that arrives three batches after the invariant detects
 * nothing (R-6). The failure class it closes is "a new path that does not go through the
 * {@code ProjectionStep}" - so it asserts on the HTTP payload, at the level a client sees, and
 * covers every read that projects folders: grid (F2), tree (F3), children (F8) and breadcrumb (F9).
 *
 * <p>Expected to be GREEN on the healthy base and RED against a base with a path that reintroduces
 * the root.</p>
 *
 * <p>L1 correction (review 🔴-02 / 🟡-06): G-04 is, by construction, the <em>reintroduction</em>
 * detector - a filter installed in the repository hides the root just as well as the projection
 * does, so reintroduction and "wrong place" are the same green. Two detectors were added here so the
 * lot owns both: the <strong>price</strong> (the root is a candidate, it is not a row) and the
 * <strong>total order</strong> of the paged grid. Both are read from the listing the client sees.</p>
 */
class RootVisibilityGateIT extends AbstractIT {

    private static final String FOLDER_PREFIX = "c7a20000-0000-4000-8000-";
    private static final String BUDGET_PREFIX = "c7a2b000-0000-4000-8000-";
    private static final int CANDIDATE_BUDGET = 1000;
    private static final UUID FIRST_LEVEL = id(1);
    private static final UUID SECOND_LEVEL = id(2);
    private static final UUID THIRD_LEVEL = id(3);
    private static final UUID SIBLING = id(4);
    /** depth 1, sorts LAST by name alone - the discriminator against {@code ORDER BY name}. */
    private static final UUID SHALLOW_LAST_BY_NAME = id(5);
    /** depth 2, sorts FIRST by name alone - the other half of the same discriminator. */
    private static final UUID DEEP_FIRST_BY_NAME = id(6);

    @BeforeEach
    void seedGateFixture() {
        resetDatabase();
        insertTenantAndRoot();
        insertFolder(FIRST_LEVEL, FIXTURE_ROOT, 1);
        insertFolder(SECOND_LEVEL, FIRST_LEVEL, 2);
        insertFolder(THIRD_LEVEL, SECOND_LEVEL, 3);
        insertFolder(SIBLING, FIXTURE_ROOT, 1);
    }

    @Test
    @DisplayName("G-04 F2 the root id appears in no projected payload of the grid")
    void whenGridIsProjected_thenTheRootIdAppearsInNoPayload() throws Exception {
        String auth = admin();
        for (String query : List.of("", "?size=100", "?q=Past", "?page=0&size=1")) {
            MvcResult result = mockMvc.perform(get("/internal/folders" + query)
                            .header("Authorization", auth))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(ids(result)).as("F2 payload %s", query).doesNotContain(FIXTURE_ROOT);
        }
    }

    @Test
    @DisplayName("IT-01 / G-04 F2 INV-09 the total of the grid is the size of the set already filtered")
    void whenGridIsProjected_thenTheTotalIsTheFilteredTotal() throws Exception {
        mockMvc.perform(get("/internal/folders").param("size", "100").header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.page.totalElements").value(4));
    }

    @Test
    @DisplayName("IT-02 / G-04 F3 INV-09 the tree starts on the first level and the root is never a node")
    void whenTreeIsProjected_thenItStartsOnTheFirstLevel() throws Exception {
        MvcResult result = mockMvc.perform(get("/internal/folders/tree").param("depth", "10")
                        .header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].id").value(org.hamcrest.Matchers.containsInAnyOrder(
                        FIRST_LEVEL.toString(), SIBLING.toString())))
                .andExpect(jsonPath("$[*].depth").value(org.hamcrest.Matchers.contains(1, 1)))
                .andReturn();

        assertThat(ids(result)).doesNotContain(FIXTURE_ROOT);
        assertThat(result.getResponse().getContentAsString()).doesNotContain("\"depth\":0");
    }

    /**
     * REVIEW-L1-022-CONFIRMATION §3.3 - the <strong>published</strong> half of the hidden root.
     *
     * <p>The test above fixes the hidden half: the root is not a node. This one fixes the published
     * half, which is a distinct contract and was fixed by nothing. {@code SPEC-022:189} requires
     * that a first-level folder answers {@code parentId} = the root's id, and {@code SPEC-022:469}
     * explains why the id of a node the listing never returns is still published: it is what
     * {@code parentVisible} (RF-06, batch L6) will later qualify.</p>
     *
     * <p><strong>Why it has to be asserted here and not in L6.</strong> The root id is not an
     * endpoint, so the client derives it: {@code resolveTopLevelId} in {@code folder.ts} reads the
     * {@code parentId} of the first node of depth 1 and sends it as {@code destinationParentId} when
     * moving a folder to the top. The L6 implementer holds the assertion "first level answers
     * {@code parentVisible = false}" and can satisfy it by emitting {@code parentId = null} plus
     * {@code parentVisible = false}. No backend test would go red, {@code resolveTopLevelId} would
     * return {@code null} in <em>every</em> tenant, and the move drawer would silently lose its
     * top-level destination. The backend would not notice either: {@code FolderServiceImpl.tree}
     * mounts a top-level node because its parent is absent from the map, and a {@code null} parent is
     * absent from the map too - the same silent deformation on both sides.</p>
     *
     * <p><strong>Why the id is read from the database</strong> and not from
     * {@link #FIXTURE_ROOT}: the constant is what this test seeds, so comparing against it would
     * only prove the fixture agrees with itself. The row is read through JDBC, which also proves the
     * value is the <em>physical</em> root - a fixture constant could be stale after a root repair,
     * and the client would then be pointed at an id that no longer exists.</p>
     *
     * <p>Mutation proof: making the web mapper emit {@code parentId = null} for a first-level node
     * turns this test red (the two jsonPath expectations stop matching), while every other test in
     * the suite stays green.</p>
     */
    @Test
    @DisplayName("G-04 a first-level folder publishes the physical root id as its parentId")
    void whenFirstLevelFolderIsProjected_thenItPublishesTheRootIdAsParent() throws Exception {
        UUID rootIdInDatabase = readRootIdFromDatabase();
        assertThat(rootIdInDatabase)
                .as("the banked root row is the one this test seeded")
                .isEqualTo(FIXTURE_ROOT);

        mockMvc.perform(get("/internal/folders/tree").param("depth", "10")
                        .header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].depth").value(1))
                .andExpect(jsonPath("$[0].parentId").value(rootIdInDatabase.toString()))
                .andExpect(jsonPath("$[1].depth").value(1))
                .andExpect(jsonPath("$[1].parentId").value(rootIdInDatabase.toString()));
    }

    /**
     * The physical root, read from the row rather than from the fixture constant.
     *
     * <p>The predicate is the one the projection hides on: {@code code = 'ROOT'}. Selecting by
     * {@code parent_id IS NULL} instead would pass even if the row were no longer the structural
     * root, and the whole point of the assertion is that the client is handed <em>that</em> id.</p>
     */
    private UUID readRootIdFromDatabase() {
        UUID id = jdbcTemplate.queryForObject(
                "SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT'",
                UUID.class, FIXTURE_COMPANY);
        assertThat(id).as("the tenant must have a physical root row").isNotNull();
        return id;
    }

    /**
     * 🟢-03 of the review, adopted: the breadcrumb <em>of the root itself</em>.
     *
     * <p>The root's {@code path} has a single segment - its own id - and the predicate removes it, so
     * the answer is an empty list. That is the coherent reading ("there is no crumb above the top")
     * and it is what {@code isAtRoot} on the client reads, but nothing fixed it, so a future change
     * that made the root its own crumb would pass unnoticed.</p>
     */
    @Test
    @DisplayName("G-04 F9 the breadcrumb of the root itself is empty - the root is not its own crumb")
    void whenBreadcrumbOfTheRootItself_thenItIsEmpty() throws Exception {
        mockMvc.perform(get("/internal/folders/" + FIXTURE_ROOT + "/breadcrumb")
                        .header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0))
                .andExpect(jsonPath("$[*].id").value(org.hamcrest.Matchers.empty()));
    }

    @Test
    @DisplayName("IT-02 / G-04 F3 INV-06 the tree of a subtree root does not invent a synthetic ancestor")
    void whenTreeStartsBelowTheRoot_thenNoSyntheticAncestorAppears() throws Exception {
        MvcResult result = mockMvc.perform(get("/internal/folders/tree")
                        .param("depth", "10").param("rootId", SECOND_LEVEL.toString())
                        .header("Authorization", admin()))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(ids(result)).containsExactlyInAnyOrder(SECOND_LEVEL, THIRD_LEVEL);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(FIXTURE_ROOT.toString());
    }

    @Test
    @DisplayName("G-04 F8 the children of the root are the first-level folders, never the root")
    void whenChildrenOfTheRootAreListed_thenTheRootIsNotAnItem() throws Exception {
        MvcResult result = mockMvc.perform(get("/internal/folders/" + FIXTURE_ROOT + "/children")
                        .param("size", "100").header("Authorization", admin()))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(ids(result)).doesNotContain(FIXTURE_ROOT)
                .containsExactlyInAnyOrder(FIRST_LEVEL, SIBLING);
    }

    @Test
    @DisplayName("G-04 F8 the children of a first-level folder never carry the root")
    void whenChildrenOfALevelFolderAreListed_thenTheRootIsNotAnItem() throws Exception {
        MvcResult result = mockMvc.perform(get("/internal/folders/" + FIRST_LEVEL + "/children")
                        .param("size", "100").header("Authorization", admin()))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(ids(result)).containsExactly(SECOND_LEVEL).doesNotContain(FIXTURE_ROOT);
    }

    @Test
    @DisplayName("IT-03 / G-04 F9 INV-06 the breadcrumb of a first-level folder has exactly one item")
    void whenBreadcrumbOfALevelFolder_thenItHasOneItem() throws Exception {
        MvcResult result = mockMvc.perform(get("/internal/folders/" + FIRST_LEVEL + "/breadcrumb")
                        .header("Authorization", admin()))
                .andExpect(status().isOk())
                .andReturn();

        // INV-07: the root segment legitimately lives inside `path`; what RF-01 removes is the CRUMB.
        assertThat(ids(result)).containsExactly(FIRST_LEVEL);
    }

    @Test
    @DisplayName("G-04 F9 the breadcrumb of a deep folder stops one below the root")
    void whenBreadcrumbOfADeepFolder_thenTheRootCrumbIsAbsent() throws Exception {
        MvcResult result = mockMvc.perform(get("/internal/folders/" + THIRD_LEVEL + "/breadcrumb")
                        .header("Authorization", admin()))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(ids(result)).containsExactly(FIRST_LEVEL, SECOND_LEVEL, THIRD_LEVEL);
    }

    @Test
    @DisplayName("G-04 INV-08 hiding the row does not switch the readiness off: an unrepaired root still fails closed")
    void whenRootIsNotReady_thenEveryFolderReadStillFailsClosed() throws Exception {
        jdbcTemplate.update("UPDATE folders SET inherit_permissions = TRUE WHERE id = ?", FIXTURE_ROOT);
        String auth = admin();

        mockMvc.perform(get("/internal/folders").header("Authorization", auth))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/internal/folders/tree").header("Authorization", auth))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/internal/folders/" + FIXTURE_ROOT + "/children")
                        .header("Authorization", auth))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/internal/folders/" + FIRST_LEVEL + "/breadcrumb")
                        .header("Authorization", auth))
                .andExpect(status().isServiceUnavailable());
    }

    /**
     * L1 correction (review 🔴-02) - the detector for <em>where</em> the filter lives, which G-04 was
     * structurally unable to be.
     *
     * <p>The root is a <strong>candidate</strong> that is not a <strong>row</strong> (INV-11, the
     * documented 1/1000 price). So 1.000 folders plus the root are 1.001 candidates and the listing
     * must refuse with the generic 503. If the hidden-row predicate is installed in the repository's
     * candidate window instead of in the {@code ProjectionStep}, the root stops being a candidate,
     * the count drops to 1.000 and the listing answers 200 with 1.000 rows - the very defect M-03
     * names, now RED here and not only in {@code AclPerformanceIT}.</p>
     */
    @Test
    @DisplayName("G-04 INV-11 the hidden root still costs one candidate slot of the projection budget")
    void whenTheBudgetFoldersPlusTheRoot_thenTheListingIsRefused() throws Exception {
        seedExactlyBudgetFolders();

        mockMvc.perform(get("/internal/folders").param("size", "20").header("Authorization", admin()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("ACL projection budget exceeded"));
    }

    /**
     * INV-11 also declares the total order {@code (depth, name, id)} <strong>structural</strong>, and
     * nothing pinned it: changing the window order to {@code ORDER BY name} left the whole suite
     * green, because no test compared the <em>sequence</em> of a paged listing - they compared sizes,
     * which a stable-per-page reordering can still satisfy.
     *
     * <p>The fixture is adversarial on purpose: a depth-2 folder named {@code Aaa} and a depth-1
     * folder named {@code Zzz}. Under {@code (depth, name, id)} the depth-1 row comes first; under
     * {@code name} alone it comes last. So the sequence below cannot be produced by any other
     * ordering.</p>
     */
    @Test
    @DisplayName("G-04 INV-11 the paged grid keeps the total order (depth, name, id) across windows")
    void whenTheGridIsPaged_thenTheTotalOrderIsPreserved() throws Exception {
        insertFolder(SHALLOW_LAST_BY_NAME, FIXTURE_ROOT, 1, "Zzz");
        insertFolder(DEEP_FIRST_BY_NAME, FIRST_LEVEL, 2, "Aaa");

        List<UUID> collected = new ArrayList<>();
        for (int page = 0; page < 2; page++) {
            MvcResult result = mockMvc.perform(get("/internal/folders")
                            .param("size", "3").param("page", String.valueOf(page))
                            .header("Authorization", admin()))
                    .andExpect(status().isOk())
                    .andReturn();
            collected.addAll(ids(result));
        }

        assertThat(collected).containsExactly(
                FIRST_LEVEL, SIBLING, SHALLOW_LAST_BY_NAME,
                DEEP_FIRST_BY_NAME, SECOND_LEVEL,
                THIRD_LEVEL);
    }

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP,
                "COMPANY_ADMIN");
    }

    /**
     * The fixture is seeded here and not by {@code seedAclFixtureRows()} so that the number of
     * folders of this tenant is exactly the one the tests assert on: a shared fixture folder would
     * make every total ambiguous.
     */
    private void insertTenantAndRoot() {
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, 'Root Gate', 'Root Gate', '90000000000771', 'root-gate', 'ACTIVE', "
                        + "'LEGAL_ENTITY', 'root-gate@example.invalid', '{}'::jsonb, 'America/Sao_Paulo', "
                        + "'pt_BR', '{}'::jsonb) ON CONFLICT DO NOTHING", FIXTURE_COMPANY);
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, 'root-gate-admin@example.invalid', 'Root Gate Admin', 'ACTIVE') "
                        + "ON CONFLICT DO NOTHING", FIXTURE_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                FIXTURE_ADMIN_MEMBERSHIP, FIXTURE_COMPANY, FIXTURE_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE) "
                        + "ON CONFLICT DO NOTHING", FIXTURE_ROOT, FIXTURE_COMPANY, "/" + FIXTURE_ROOT + "/");
        grantRootManage(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP);
    }

    private void insertFolder(UUID id, UUID parentId, int depth) {
        insertFolder(id, parentId, depth, "Pasta " + id);
    }

    private void insertFolder(UUID id, UUID parentId, int depth, String name) {
        String parentPath = jdbcTemplate.queryForObject("SELECT path FROM folders WHERE id = ?",
                String.class, parentId);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', ?, ?, ?, TRUE)",
                id, FIXTURE_COMPANY, parentId, name, parentPath + id + "/", depth);
    }

    /**
     * Exactly {@link #CANDIDATE_BUDGET} folders plus the root, and nothing else, so the candidate
     * count of the listing is 1.001. The shared fixture is cleared first: this gate seeds its own
     * tenant precisely so folder counts are exact.
     */
    private void seedExactlyBudgetFolders() {
        jdbcTemplate.update("DELETE FROM folders WHERE company_id = ? AND id <> ?", FIXTURE_COMPANY,
                FIXTURE_ROOT);
        for (int i = 0; i < CANDIDATE_BUDGET; i++) {
            insertFolder(UUID.fromString(BUDGET_PREFIX + String.format("%012d", i)), FIXTURE_ROOT, 1);
        }
        assertThat(countFolders()).isEqualTo(CANDIDATE_BUDGET + 1);
    }

    private int countFolders() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM folders WHERE company_id = ?",
                Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }

    /** Every {@code id} field of the payload, in document order. */
    private List<UUID> ids(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        List<UUID> ids = new ArrayList<>();
        int index = body.indexOf("\"id\":\"");
        while (index >= 0) {
            int start = index + 6;
            int end = body.indexOf('"', start);
            ids.add(UUID.fromString(body.substring(start, end)));
            index = body.indexOf("\"id\":\"", end);
        }
        return ids;
    }

    private static UUID id(int n) {
        return UUID.fromString(FOLDER_PREFIX + String.format("%012d", n));
    }
}
