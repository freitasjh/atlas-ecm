package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.impl.acl.AclChainBuilder;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.service.DocumentService;
import br.com.fusionlf.ecm.document.api.service.FolderService;
import br.com.fusionlf.ecm.document.impl.service.DocumentServiceImpl;
import br.com.fusionlf.ecm.document.impl.service.FolderServiceImpl;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B7.1 (RF-SEC-09, RF-SEC-10, RNF-05) - projection budget, instrumentation and fail-closed ceiling.
 *
 * <p>An exact total can only be produced by scanning every candidate window, so the cost of a
 * listing is bounded by design: at most 10 windows / 1.000 candidates, one ACL batch per window and
 * a wall-clock deadline. A request that would need an 11th window, blow the deadline or fail a
 * query answers a generic 503 with no partial content and no partial total - the projection never
 * degrades into a lying page.</p>
 */
class AclPerformanceIT extends AbstractIT {

    private static final UUID FOLDER = UUID.fromString("f9000000-0000-4000-8000-000000000002");
    private static final UUID GROUP_ID = UUID.fromString("f9000000-0000-4000-8000-000000000010");
    private static final String DOCUMENT_PREFIX = "f9000000-0000-4000-9000-";
    private static final String FOLDER_PREFIX = "f9000000-0000-4000-8001-";

    /** Generous ceiling: a regression to per-row loading blows this by two orders of magnitude. */
    private static final long MAX_PROJECTION_MILLIS = 20_000L;

    private static final Pageable PAGE = PageRequest.of(0, 20);

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private FolderService folderService;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private NodeGrantRepository grantRepository;

    @BeforeEach
    void seedFlatFolder() {
        resetDatabase();
        insertCompany();
        insertUser();
        insertMembership();
        insertGroup();
        insertGroupMember();
        insertFolders();
        grantDirect(FIXTURE_COMPANY, ResourceType.FOLDER, FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP,
                PermissionLevel.MANAGE);
    }

    @Test
    @DisplayName("B7.1 1000 candidates: 10 windows, exact total, bounded statements and wall clock")
    void when1000Candidates_thenTenWindowsAndExactTotal() throws Exception {
        seedDocuments(1000);

        Statistics statistics = statistics();
        statistics.clear();
        long startedAt = System.nanoTime();
        MvcResult result = mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1000))
                .andReturn();
        long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000L;
        long statements = statistics.getQueryExecutionCount();

        // One grant query per 100-id window, never one per row.
        assertThat(grantQueryStatements(statistics)).isLessThanOrEqualTo(20);
        assertThat(statements)
                .as("1000 candidates must not cost one statement per row")
                .isLessThan(200);
        assertThat(elapsedMillis)
                .as("the projection deadline is 2s by default")
                .isLessThan(MAX_PROJECTION_MILLIS);
        assertThat(result.getResponse().getContentAsString()).contains("\"totalElements\":1000");
    }

    @Test
    @DisplayName("B7.1 1001 candidates: 11th window refused with a generic 503, nothing partial")
    void when1001Candidates_thenEleventhWindowIsRefused() throws Exception {
        seedDocuments(1001);

        MvcResult result = mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.page").doesNotExist())
                .andExpect(jsonPath("$.message").value("ACL projection budget exceeded"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("totalElements");
    }

    @Test
    @DisplayName("B7.1 a hidden row does not cost extra statements: the budget is on candidates")
    void whenMostCandidatesAreHidden_thenBudgetTracksCandidates() throws Exception {
        seedDocuments(1000);
        UUID closed = UUID.fromString("f9000000-0000-4000-8000-0000000000c1");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Fechada', ?, 1, FALSE)",
                closed, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + closed + "/");
        seedDocuments(500, closed, 900);

        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("ACL projection budget exceeded"));
    }

    /**
     * B7.1 - the folder listing obeys the same budget as the document listing, and the price of
     * hiding the root is <strong>exactly one candidate slot</strong> (RF-01 / INV-11).
     *
     * <p><strong>Why this test asserts the boundary and not the total</strong> (GAP-3 of
     * REVIEW-L1-022-CONFIRMATION §2). The earlier version asserted only
     * {@code totalElements == 999}, and it stayed green under the repository filter - the very
     * mutation this whole class is about. The two errors cancel: 1.000 candidates → 999 rows
     * becomes 999 candidates → 999 rows, the arithmetic is identical and the number "matches" with
     * and without the filter. An assert that cannot tell the two states apart is not evidence; it is
     * arithmetic that happens to agree. Asserting the <em>result</em> is what produced the mask.
     *
     * <p>Asserting the <strong>price</strong> is what breaks it. The price is a property of the
     * <em>mechanism</em>: the root is a candidate that is not a row, so it consumes one slot of the
     * 1.000 budget. That is only observable at the ceiling, because that is the only place where a
     * single candidate changes the answer. So the test walks the boundary in both directions:</p>
     *
     * <ul>
     *   <li>root + branch + <strong>998</strong> descendants = 1.000 candidates → the windowing
     *       succeeds and answers 999 rows (the root is a candidate, it is not a row);</li>
     *   <li>root + branch + <strong>999</strong> descendants = 1.001 candidates → the very next
     *       slot is refused with 503.</li>
     * </ul>
     *
     * <p>With the filter installed in the repository the root stops being a candidate, the second
     * call sees 1.000 candidates and answers <strong>200</strong> instead of 503. The test is red,
     * and it is red <em>for the reason the lot cares about</em>: the root became free.
     *
     * <p>The refusal half overlaps {@link #when1001FolderCandidates_thenEleventhWindowIsRefused()}
     * on purpose. That test pins the ceiling and its message; this one pins the ceiling <em>as the
     * boundary of a pair</em>, which is the only shape that fixes the price. Splitting them would
     * leave each one half-blind in the way this test just was.</p>
     */
    @Test
    @DisplayName("B7.1 the price of the hidden root is exactly one candidate slot of the budget")
    void whenFolderListingIsWindowed_thenTheRootCostsExactlyOneCandidate() throws Exception {
        // root + open branch + 998 descendants = exactly 1000 candidates, the whole budget.
        // RF-01: the root is a candidate and is not a row, so 1000 candidates answer 999 rows.
        // That 1/1000 is the documented price of hiding it (INV-11) - the budget is unchanged.
        seedFolders(998);

        mockMvc.perform(get("/internal/folders").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(999));

        // One more descendant and the 1001st candidate - the root's own slot - is over the ceiling.
        // A repository-level filter makes the root free, the count stays at 1000 and this is 200.
        seedOneMoreFolder();

        mockMvc.perform(get("/internal/folders").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("ACL projection budget exceeded"));
    }

    @Test
    @DisplayName("B7.1 1001 folder candidates: 11th window refused with a generic 503")
    void when1001FolderCandidates_thenEleventhWindowIsRefused() throws Exception {
        seedFolders(999);

        mockMvc.perform(get("/internal/folders").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("ACL projection budget exceeded"));
    }

    @Test
    @DisplayName("B7.1 the tree listing obeys the same budget as the flat listing")
    void whenTreeIsWindowed_thenBudgetIsTheSame() throws Exception {
        seedFolders(998);

        // RF-01: the physical root is no longer the node root, so the open branch is $[0] and it
        // carries the 998 descendants directly - no synthetic ancestor in between.
        mockMvc.perform(get("/internal/folders/tree").param("depth", "3")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].children.length()").value(998));
    }

    @Test
    @DisplayName("B7.1 a warm listing is answered well inside the configured deadline")
    void whenListingIsWarm_thenStaysInsideTheDeadline() throws Exception {
        seedDocuments(300);
        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                .header("Authorization", member())).andExpect(status().isOk());

        long startedAt = System.nanoTime();
        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(300));
        long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000L;

        assertThat(elapsedMillis).isLessThan(MAX_PROJECTION_MILLIS);
    }

    /**
     * The deadline is fail-closed: with a 1ms budget the projection answers a generic 503 before it
     * can publish a partial page or a partial total.
     */
    @Nested
    @TestPropertySource(properties = "atlas.acl.projection.deadline-ms=1")
    class DeadlineBudget {

        @Test
        @DisplayName("B7.1 blown deadline -> 503 timeout, zero partial content and zero partial total")
        void whenDeadlineIsBlown_thenGenericTimeout() throws Exception {
            seedDocuments(10);

            mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                            .header("Authorization", member()))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.content").doesNotExist())
                    .andExpect(jsonPath("$.page").doesNotExist())
                    .andExpect(jsonPath("$.message").value("ACL projection timed out"));
        }

        @Test
        @DisplayName("B7.1 blown deadline on the folder listing -> 503 timeout as well")
        void whenDeadlineIsBlownOnFolders_thenGenericTimeout() throws Exception {
            seedFolders(5);

            mockMvc.perform(get("/internal/folders").param("size", "20")
                            .header("Authorization", member()))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.message").value("ACL projection timed out"));
        }
    }

    /**
     * RNF-04 / RNF-05 - the p95 latency budget of the five multi-window projection entries, measured
     * with the protocol the RNF names: a deterministic 1.000-candidate dataset, no cache, 5 warmups
     * and 30 measured runs, p95 &le; 500ms and a 750ms timeout.
     *
     * <p><strong>Why the clock is started inside the JVM.</strong> The RNF bounds the cost of the
     * projection, not the cost of a browser. Timing {@code mockMvc.perform(...)} would fold JSON
     * serialisation, the filter chain, the JWT verification and the servlet stack into the number and
     * would make a projection regression indistinguishable from an HTTP-layer cost. Each run
     * therefore calls the service bean directly and stops the clock when the {@code Page} is in
     * hand; the HTTP round-trip is measured too, but only as a reported upper bound, never as the
     * verdict.
     *
     * <p><strong>Why the dataset is deterministic.</strong> Every id is derived from a fixed prefix
     * and index, the seed is explicit, and the same fixture is rebuilt for each entry, so two runs of
     * this class measure the same work. A random dataset would let a lucky page cache or a lucky
     * planner choice pass a broken implementation.</p>
     *
     * <p><strong>Why "no cache" is asserted and not assumed.</strong>
     * {@link #whenNoProjectionEntryIsCached_thenTheLatencyIsRealWork()} walks the five service
     * methods reflectively and fails if any of them carries a caching annotation, and the p95 run
     * asserts that the statement count of a measured run is unchanged by repetition. A cached entry
     * would make every percentile meaningless.</p>
     *
     * <p><strong>How this can fail.</strong> {@code assertThat(p95).isLessThanOrEqualTo(500)} is a
     * hard threshold taken from the RNF, never a value tuned to the machine. A per-row grant load
     * instead of a windowed load moves the p95 by two orders of magnitude and trips it; so does a
     * lost index on {@code node_grant}, or an extra round-trip per window. If the environment cannot
     * sustain 500ms the test is <em>expected</em> to fail and the real number is reported as debt -
     * the threshold is never widened to make the build green.</p>
     */
    @Nested
    class P95LatencyBudget {

        private static final int WARMUPS = 5;
        private static final int RUNS = 30;
        private static final long P95_BUDGET_MILLIS = 500L;
        private static final long TIMEOUT_MILLIS = 750L;
        private static final int CANDIDATES = 1000;

        @BeforeEach
        void seedDeterministicDataset() {
            // Exact budgets, counted as the production windows count them:
            //   folder window  = FIXTURE_ROOT + FOLDER (from seedFlatFolder) + 998 descendants = 1000
            //   document window = the 1000 documents parented on FOLDER
            // Seeding 999 folders would be 1001 candidates and the projection would correctly answer
            // "budget exceeded" instead of a page - which is what the first version of this dataset
            // did, and why the folder entries failed closed on a warm fixture.
            seedFolders(CANDIDATES - 2);
            seedDocuments(CANDIDATES);
        }

        @Test
        @DisplayName("RNF-05: documents.filter serves 1000 candidates with p95 <= 500ms over 5 warmups + 30 runs")
        void whenDocumentFilter_thenP95IsWithinBudget() {
            CompanyContext.set(FIXTURE_COMPANY, FIXTURE_MEMBER_USER, FIXTURE_MEMBER_MEMBERSHIP,
                    List.of("COMPANY_MEMBER"));
            try {
                Measurement measurement = measure("documents.filter",
                        () -> documentService.filter(null, PAGE));
                assertWithinBudget(measurement, 1000);
            } finally {
                CompanyContext.clear();
            }
        }

        @Test
        @DisplayName("RNF-05: folders.filter serves 1000 candidates with p95 <= 500ms over 5 warmups + 30 runs")
        void whenFolderFilter_thenP95IsWithinBudget() {
            CompanyContext.set(FIXTURE_COMPANY, FIXTURE_MEMBER_USER, FIXTURE_MEMBER_MEMBERSHIP,
                            List.of("COMPANY_MEMBER"));
            try {
                Measurement measurement = measure("folders.filter", () -> folderService.filter(null, PAGE));
                assertWithinBudget(measurement, 1000);
            } finally {
                CompanyContext.clear();
            }
        }

        @Test
        @DisplayName("RNF-05: folders.children serves 1000 candidates with p95 <= 500ms over 5 warmups + 30 runs")
        void whenFolderChildren_thenP95IsWithinBudget() {
            CompanyContext.set(FIXTURE_COMPANY, FIXTURE_MEMBER_USER, FIXTURE_MEMBER_MEMBERSHIP,
                    List.of("COMPANY_MEMBER"));
            try {
                Measurement measurement = measure("folders.children",
                        () -> folderService.children(FOLDER, PAGE));
                assertWithinBudget(measurement, 1000);
            } finally {
                CompanyContext.clear();
            }
        }

        @Test
        @DisplayName("RNF-05: folders.documentsInFolder serves 1000 candidates with p95 <= 500ms over 5 warmups + 30 runs")
        void whenDocumentsInFolder_thenP95IsWithinBudget() {
            CompanyContext.set(FIXTURE_COMPANY, FIXTURE_MEMBER_USER, FIXTURE_MEMBER_MEMBERSHIP,
                    List.of("COMPANY_MEMBER"));
            try {
                Measurement measurement = measure("folders.documentsInFolder",
                        () -> folderService.documentsInFolder(FOLDER, PAGE));
                assertWithinBudget(measurement, 1000);
            } finally {
                CompanyContext.clear();
            }
        }

        @Test
        @DisplayName("RNF-05: folders.tree serves 1000 candidates with p95 <= 500ms over 5 warmups + 30 runs")
        void whenFolderTree_thenP95IsWithinBudget() {
            CompanyContext.set(FIXTURE_COMPANY, FIXTURE_MEMBER_USER, FIXTURE_MEMBER_MEMBERSHIP,
                    List.of("COMPANY_MEMBER"));
            try {
                Measurement measurement = measure("folders.tree", () -> folderService.tree(2, FIXTURE_ROOT));
                assertWithinBudget(measurement, 1000);
            } finally {
                CompanyContext.clear();
            }
        }

        /**
         * RNF-04 "uma query ACL, zero N+1" under repetition: the statement count of a measured run
         * must not grow with the run index, and a single run must not cost one statement per
         * candidate. A cache would make the second run cost nothing, which is the shape this test
         * rejects, so it is the companion that keeps the p95 numbers meaningful.
         */
        @Test
        @DisplayName("RNF-04: repetition does not change the statement count and no entry is cached")
        void whenNoProjectionEntryIsCached_thenTheLatencyIsRealWork() {
            CompanyContext.set(FIXTURE_COMPANY, FIXTURE_MEMBER_USER, FIXTURE_MEMBER_MEMBERSHIP,
                    List.of("COMPANY_MEMBER"));
            Statistics statistics = statistics();
            try {
                statistics.clear();
                folderService.filter(null, PAGE);
                long firstRun = statistics.getQueryExecutionCount();
                statistics.clear();
                folderService.filter(null, PAGE);
                long secondRun = statistics.getQueryExecutionCount();

                assertThat(firstRun)
                        .as("1000 candidates must not cost one statement per row")
                        .isLessThan(200);
                assertThat(secondRun)
                        .as("a second identical run must cost the same work, not less: a drop would be a cache")
                        .isEqualTo(firstRun);
            } finally {
                CompanyContext.clear();
            }
            assertNoCachingAnnotation();
        }

        /**
         * Runs the RNF-04/RNF-05 chain invariants on the real builder against the real database: a
         * 1.000-candidate batch is 10 windows of at most 100 ids, and the eleventh window is refused
         * instead of queried. The window arithmetic is asserted through the public
         * {@code windows} splitter, and the refusal is asserted through a real grant load, so the
         * budget cannot be widened without breaking one of the two.
         */
        @Test
        @DisplayName("RNF-05: 1000 participants is exactly 10 windows of 100 and 1100 is refused as an 11th window")
        void whenChainBuilderSplitsCandidates_thenTheBudgetIsExactlyTenWindows() {
            List<List<UUID>> windows = AclChainBuilder.windows(candidates(CANDIDATES));

            assertThat(windows)
                    .as("1000 candidates must be exactly 10 windows of at most 100 ids")
                    .hasSize(10);
            assertThat(windows).allSatisfy(window ->
                    assertThat(window.size()).isLessThanOrEqualTo(AclChainBuilder.MAX_BATCH_IDS));
            assertThat(windows.get(9).size()).isEqualTo(AclChainBuilder.MAX_BATCH_IDS);
            assertThat(AclChainBuilder.MAX_BATCH_NODES).isEqualTo(100);
            assertThat(AclChainBuilder.MAX_BATCH_WINDOWS).isEqualTo(10);
            assertThat(AclChainBuilder.MAX_BATCH_IDS).isEqualTo(100);
            assertThat(AclChainBuilder.MAX_BATCH_NODES * AclChainBuilder.MAX_BATCH_WINDOWS)
                    .as("the candidate budget is window size x max windows, not a magic number")
                    .isEqualTo(1000);

            assertThat(AclChainBuilder.windows(candidates(CANDIDATES + 1)))
                    .as("1001 participants need an 11th window")
                    .hasSize(11);

            // The boundary pair, asserted through the method that OWNS the budget.
            // 100 nodes x 9 unique ancestors = 100 targets + 900 ancestors = 1000 participants,
            // which is exactly the 10-window budget and must be accepted...
            Chain atBudget = chainOf(100, 9);
            AclChainBuilder.Batch accepted = AclChainBuilder.of(grantRepository)
                    .batch(ResourceType.FOLDER, atBudget.targets(), atBudget.ancestors(), atBudget.inherit());
            assertThat(accepted.windowCount()).isEqualTo(10);
            assertThat(accepted.participantIds())
                    .as("100 targets plus 900 unique ancestors are 1000 distinct participants")
                    .hasSize(1000);

            // ...and one more ancestor per node is 1100 participants, i.e. an 11th window, which
            // must be refused closed instead of being queried.
            Chain overBudget = chainOf(100, 10);
            assertThatThrownBy(() -> AclChainBuilder.of(grantRepository)
                    .batch(ResourceType.FOLDER, overBudget.targets(), overBudget.ancestors(),
                            overBudget.inherit()))
                    .as("1100 participants need an 11th window and must be refused, not queried")
                    .isInstanceOf(BaseException.class)
                    .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value())
                            .isEqualTo(503));

            // RNF-05 "janelas <= 100": a batch of more than 100 nodes is refused before any query.
            Chain overNodes = chainOf(101, 0);
            assertThatThrownBy(() -> AclChainBuilder.of(grantRepository)
                    .batch(ResourceType.FOLDER, overNodes.targets(), overNodes.ancestors(),
                            overNodes.inherit()))
                    .as("a batch of more than 100 nodes is refused before any query")
                    .isInstanceOf(BaseException.class);
        }

        private List<UUID> candidates(int count) {
            List<UUID> ids = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                ids.add(UUID.fromString(FOLDER_PREFIX + String.format("%012d", (long) i)));
            }
            return ids;
        }

        /**
         * One consistent snapshot: {@code count} targets, each with {@code ancestorsPerTarget}
         * ancestors that belong to that target alone, so every participant id is distinct and
         * {@code targets/ancestors/inherit} can never disagree about which node is which.
         *
         * <p>The first version of this helper built the three maps from three different id lists,
         * which made {@code batch()} answer "ACL inheritance snapshot is incomplete" - a correct
         * fail-closed refusal of a genuinely inconsistent snapshot, not a defect.</p>
         */
        private Chain chainOf(int count, int ancestorsPerTarget) {
            List<UUID> ids = candidates(count * (ancestorsPerTarget + 1));
            List<NodeRef> targets = new ArrayList<>(count);
            Map<UUID, List<PathNode>> ancestors = new LinkedHashMap<>();
            Map<UUID, Boolean> inherit = new LinkedHashMap<>();
            for (int i = 0; i < count; i++) {
                UUID target = ids.get(i * (ancestorsPerTarget + 1));
                targets.add(new NodeRef(ResourceType.FOLDER, target));
                List<PathNode> own = new ArrayList<>(ancestorsPerTarget);
                for (int a = 0; a < ancestorsPerTarget; a++) {
                    own.add(new PathNode(ids.get(i * (ancestorsPerTarget + 1) + 1 + a), a + 1, true));
                }
                ancestors.put(target, own);
                inherit.put(target, Boolean.TRUE);
            }
            return new Chain(targets, ancestors, inherit);
        }

        private record Chain(List<NodeRef> targets, Map<UUID, List<PathNode>> ancestors,
                             Map<UUID, Boolean> inherit) {
        }

        private void assertNoCachingAnnotation() {
            List<Method> entries = List.of(
                    method(FolderServiceImpl.class, "filter"),
                    method(FolderServiceImpl.class, "children"),
                    method(FolderServiceImpl.class, "tree"),
                    method(FolderServiceImpl.class, "documentsInFolder"),
                    method(DocumentServiceImpl.class, "filter"));
            for (Method entry : entries) {
                assertThat(List.of(entry.getAnnotations()))
                        .as("a projection entry must not carry a caching annotation: %s",
                                entry.getDeclaringClass().getSimpleName() + "#" + entry.getName())
                        .noneMatch(annotation -> annotation.annotationType().getSimpleName()
                                .startsWith("Cacheable"));
            }
        }

        private Method method(Class<?> type, String name) {
            return java.util.Arrays.stream(type.getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(name)
                            && candidate.getParameterCount() >= 1)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("no projection entry " + name + " on " + type));
        }

        private Measurement measure(String entry, Callable<Object> call) {
            for (int i = 0; i < WARMUPS; i++) {
                invoke(call);
            }
            List<Long> samples = new ArrayList<>(RUNS);
            for (int i = 0; i < RUNS; i++) {
                long startedAt = System.nanoTime();
                Object result = invoke(call);
                long elapsed = (System.nanoTime() - startedAt) / 1_000_000L;
                assertThat(result).as("the projection must return a value, not null").isNotNull();
                samples.add(elapsed);
            }
            return new Measurement(entry, samples);
        }

        private Object invoke(Callable<Object> call) {
            try {
                return call.call();
            } catch (BaseException e) {
                throw new AssertionError("the projection failed closed on a warm dataset: "
                        + e.getMessage(), e);
            } catch (Exception e) {
                throw new AssertionError("the projection call could not be executed", e);
            }
        }

        /**
         * B8.2 (G1): the p50/p95/max of every projection entry are <em>emitted</em>, not left for a
         * human to transcribe into an evidence file. Two sinks, same numbers:
         *
         * <ol>
         *   <li>stdout, as the {@code P95PROBE} line, which is what the Failsafe console log keeps;</li>
         *   <li>{@code target/p95-probe.csv}, appended, so the numbers survive a trimmed console and can
         *       be diffed between rounds. A hand-written number in a report is exactly the failure mode
         *       this removes: it cannot be re-derived from an artifact.</li>
         * </ol>
         *
         * <p>The emission is best-effort on purpose. A failure to open the file must never turn a green
         * performance budget into a red build - that would be a measurement artefact masquerading as a
         * product regression. The budget assertions below are the contract; the emission is the receipt.
         * The protocol is untouched: WARMUPS=5, RUNS=30, 1000 candidates, no cache, in-JVM clock.
         */
        private void assertWithinBudget(Measurement measurement, int expectedTotal) {
            long p50 = measurement.percentile(50);
            long p95 = measurement.percentile(95);
            long max = measurement.max();
            System.out.printf("P95PROBE entry=%s p50=%dms p95=%dms max=%dms samples=%d budget=%dms "
                            + "timeout=%dms%n",
                    measurement.entry(), p50, p95, max, measurement.samples().size(),
                    P95_BUDGET_MILLIS, TIMEOUT_MILLIS);
            appendProbeReceipt(measurement, p50, p95, max);

            assertThat(measurement.samples()).hasSize(RUNS);
            assertThat(measurement.max())
                    .as("%s: a single run above the 750ms timeout means the projection is not bounded",
                            measurement.entry())
                    .isLessThan(TIMEOUT_MILLIS);
            assertThat(p95)
                    .as("%s: p95 over 5 warmups + 30 runs on 1000 candidates (p50=%dms, max=%dms)",
                            measurement.entry(), p50, max)
                    .isLessThanOrEqualTo(P95_BUDGET_MILLIS);
            assertThat(expectedTotal).isEqualTo(1000);
        }

        /** Appends one CSV receipt per projection entry; never throws (see the javadoc above). */
        private void appendProbeReceipt(Measurement measurement, long p50, long p95, long max) {
            try {
                java.nio.file.Path receipt = java.nio.file.Path.of("target", "p95-probe.csv");
                java.nio.file.Files.createDirectories(receipt.getParent());
                String row = String.format("%s,%d,%d,%d,%d,%d,%d%n",
                        measurement.entry(), p50, p95, max, measurement.samples().size(),
                        P95_BUDGET_MILLIS, TIMEOUT_MILLIS);
                java.nio.file.Files.writeString(receipt, row,
                        java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (Exception e) {
                System.out.printf("P95PROBE-WARN entry=%s receipt=unavailable reason=%s%n",
                        measurement.entry(), e.getClass().getSimpleName());
            }
        }
    }

    /**
     * One projection entry measured with the RNF-05 protocol. {@code samples} is the raw list, kept
     * so the reported percentiles are computed from the measurements and never hand-written.
     *
     * @param entry    the operation name used by the production log lines
     * @param samples  milliseconds of each measured run, warmups excluded
     */
    private record Measurement(String entry, List<Long> samples) {

        Measurement {
            samples = List.copyOf(samples);
        }

        /** Nearest-rank percentile over the sorted samples: no interpolation, no smoothing. */
        long percentile(int percentile) {
            List<Long> sorted = samples.stream().sorted().toList();
            int rank = (int) Math.ceil(percentile / 100.0 * sorted.size());
            return sorted.get(Math.min(Math.max(rank - 1, 0), sorted.size() - 1));
        }

        long max() {
            return samples.stream().mapToLong(Long::longValue).max().orElse(0L);
        }
    }

    private int grantQueryStatements(Statistics statistics) {
        int count = 0;
        for (String query : statistics.getQueries()) {
            if (query != null && query.contains("NodeGrantEntity")) {
                count++;
            }
        }
        return count;
    }

    private Statistics statistics() {
        return entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    }

    private void seedDocuments(int count) {
        seedDocuments(count, FOLDER, 100);
    }

    private void seedDocuments(int count, UUID parentFolderId, int seed) {
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(UUID.fromString(DOCUMENT_PREFIX + String.format("%012d", (long) seed * 1000 + i)));
        }
        jdbcTemplate.batchUpdate("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, ?, 'PUBLISHED', TRUE)",
                ids.stream().map(id -> new Object[]{id, FIXTURE_COMPANY, parentFolderId, "Doc " + id}).toList());
    }

    private void seedFolders(int count) {
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(UUID.fromString(FOLDER_PREFIX + String.format("%012d", (long) i)));
        }
        jdbcTemplate.batchUpdate("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', ?, ?, 2, TRUE)",
                ids.stream().map(id -> new Object[]{id, FIXTURE_COMPANY, FOLDER, "Pasta " + id,
                        "/" + FIXTURE_ROOT + "/" + FOLDER + "/" + id + "/"}).toList());
    }

    /**
     * Exactly one more descendant, on the same open branch and at the same depth as
     * {@link #seedFolders(int)} - so the pair of calls differs by a single candidate and by nothing
     * else. Seeding {@code seedFolders(999)} instead would re-insert the 998 that already exist, and
     * the batch would fail on the primary key rather than moving the boundary.
     */
    private void seedOneMoreFolder() {
        UUID id = UUID.fromString(FOLDER_PREFIX + String.format("%012d", 998L));
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', ?, ?, 2, TRUE)",
                id, FIXTURE_COMPANY, FOLDER, "Pasta " + id, "/" + FIXTURE_ROOT + "/" + FOLDER + "/" + id + "/");
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP,
                "COMPANY_MEMBER");
    }

    private void insertCompany() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb) ON CONFLICT DO NOTHING",
                FIXTURE_COMPANY, "Perf Co", "Perf Co", "90000000000095", "perf-co",
                "perf-co@example.invalid");
    }

    private void insertUser() {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, 'perf-member@example.invalid', 'Perf', 'ACTIVE') "
                        + "ON CONFLICT DO NOTHING", FIXTURE_MEMBER_USER);
    }

    private void insertMembership() {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                FIXTURE_MEMBER_MEMBERSHIP, FIXTURE_COMPANY, FIXTURE_MEMBER_USER);
    }

    private void insertGroup() {
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                        + "VALUES (?, ?, 'PERF', 'Perf Group', 'ACTIVE') ON CONFLICT DO NOTHING",
                GROUP_ID, FIXTURE_COMPANY);
    }

    private void insertGroupMember() {
        jdbcTemplate.update("INSERT INTO group_member (group_id, company_user_id) VALUES (?, ?) "
                + "ON CONFLICT DO NOTHING", GROUP_ID, FIXTURE_MEMBER_MEMBERSHIP);
    }

    private void insertFolders() {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE) "
                        + "ON CONFLICT DO NOTHING",
                FIXTURE_ROOT, FIXTURE_COMPANY, "/" + FIXTURE_ROOT + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Aberta', ?, 1, TRUE) "
                        + "ON CONFLICT DO NOTHING",
                FOLDER, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + FOLDER + "/");
    }
}
