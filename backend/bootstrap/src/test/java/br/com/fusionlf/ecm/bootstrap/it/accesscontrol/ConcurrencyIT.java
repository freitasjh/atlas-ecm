package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * B8.1 / SEC-14 - the replace-all is serialized: concurrency ends in a complete set.
 *
 * <p>RF-SEC-14 requires that concurrent PUTs on the same node never leave a partial or mixed grant
 * set, never answer {@code 500}/{@code 503} and keep a controlled {@code 409} when the same
 * idempotency key is reused with a different canonical fingerprint. Every writer works on its own
 * HTTP request against the real container, so the real {@code SELECT ... FOR UPDATE} write lock of
 * {@code NodeGrantRepository} is exercised, not a mock.</p>
 *
 * <p>B8.1 review (C-1): the first version of this class submitted six <em>byte-identical</em>
 * payloads (only the idempotency key changed), so "the final state is one of the submitted sets"
 * was a tautology - every answer satisfied it, including a broken interleaving. The matrix now
 * submits genuinely different grant shapes and asserts that the committed set is <em>exactly</em>
 * one of them and is not the union, which is what "no mixed set" means.</p>
 *
 * <p>B8.1-fix (BF-01): the key-reuse case was itself non-deterministic and asserted a guarantee
 * that does not exist. Four racers shared one idempotency key and one of them requested EVERYONE
 * with {@code confirmPublicExposure=true}; {@code acquireWriteLock} does not order the threads, so
 * if the EVERYONE payload took the write lock first it was a <em>legitimate</em> winner (200,
 * {@code {MANAGE, EVERYONE}} committed, the other three 409) - and the {@code everyoneRows()==0}
 * assertion failed roughly one run in four. A test that asserts "the public-exposure payload can
 * never win the race of a shared key" is a false security claim, because nothing in the design
 * prevents it: whoever serializes first under a free key wins. The case is now <strong>sequential
 * and therefore deterministic</strong> - request 1 reserves the key, request 2 reuses it with a
 * different fingerprint - which is what actually proves the property: a reserved key is never
 * rewritten, so a public exposure cannot escape by reusing someone else's key.</p>
 */
class ConcurrencyIT extends AbstractIT {

    private static final int WRITERS = 6;
    private static final String KEY = "concurrency:";

    /** A third active membership, needed so three genuinely different grant shapes can race. */
    private static final UUID MEMBER2_USER = UUID.fromString("b0000000-0000-4000-8000-000000000012");
    private static final UUID MEMBER2_MEMBERSHIP = UUID.fromString("b0000000-0000-4000-8000-000000000032");

    /** Canonical, order-independent description of a committed grant set. */
    private static String shape(String... rows) {
        return String.join("|", new TreeSet<>(List.of(rows)));
    }

    /** The three racing shapes of {@link #whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet()}. */
    private static final String SHAPE_ADMIN_ONLY = shape("u:" + FIXTURE_ADMIN_MEMBERSHIP + ":4");
    private static final String SHAPE_ADMIN_AND_MEMBER = shape(
            "u:" + FIXTURE_ADMIN_MEMBERSHIP + ":4", "u:" + FIXTURE_MEMBER_MEMBERSHIP + ":1");
    private static final String SHAPE_ADMIN_AND_MEMBER2 = shape(
            "u:" + FIXTURE_ADMIN_MEMBERSHIP + ":4", "u:" + MEMBER2_MEMBERSHIP + ":2");

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                MEMBER2_USER, "acl-fixture-member2@example.invalid", "ACL Fixture Member 2");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                MEMBER2_MEMBERSHIP, FIXTURE_COMPANY, MEMBER2_USER);
    }

    /**
     * C-1: the payload of the node is absent before the race, so the final set can only be one of
     * the three submitted shapes - never a leftover and never a blend of two of them.
     */
    @Test
    @DisplayName("SEC-14: six concurrent PUTs of three different shapes end in exactly one of them, never a mix")
    void whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet() throws Exception {
        assertThat(grantsOfFolder()).as("precondition: the raced node starts empty").isZero();

        String[] shapes = {SHAPE_ADMIN_ONLY, SHAPE_ADMIN_AND_MEMBER, SHAPE_ADMIN_AND_MEMBER2};
        List<String> payloads = new ArrayList<>();
        for (int i = 0; i < WRITERS; i++) {
            int shape = i % shapes.length;
            payloads.add(payload(KEY + UUID.randomUUID(), grantsOfShape(shape)));
        }

        List<Integer> statuses = runConcurrently(payloads);

        assertThat(statuses).hasSize(WRITERS).allMatch(status -> status == 200);
        assertThat(committedShape())
                .as("the committed set must be one of the three submitted shapes, never a blend")
                .isIn(shapes);
        assertThat(committedShape())
                .as("the committed set must not be the union of the racing shapes")
                .isNotEqualTo(unionOf(shapes));
        assertThat(manageRows()).as("MANAGE belongs to every racing shape").isOne();
        assertThat(everyoneRows()).as("no racing shape requested EVERYONE").isZero();
        // TRIPWIRE, not the proof of "no mixed set" (B8.1-fix, G-5). The proof of no-mix is the
        // isNotEqualTo(unionOf(shapes)) above: the union has three rows and is not one of the three
        // submitted shapes, so accepting it would be accepting a blend. This equality only says
        // "one row per distinct subject on this node" - a partial merge that wrote two rows for the
        // same subject would break it, but so would any two-row-for-one-subject state that is
        // otherwise legitimate. It is kept as a cheap tripwire, not read as an anti-mix guarantee.
        assertThat(distinctSubjects())
                .as("TRIPWIRE (not an anti-mix proof): one row per distinct subject on the node")
                .isEqualTo(grantsOfFolder());
        assertThat(auditSuccessOperations()).isEqualTo(WRITERS);
    }

    /**
     * BF-01: this case is now <strong>sequential and deterministic</strong> instead of a four-way
     * race, because the previous version asserted a guarantee the design does not make (see the
     * class javadoc). What is proven here is the property that actually holds:
     *
     * <ol>
     *   <li>request 1 reserves {@code sharedKey} with the canonical fingerprint
     *       {@code {admin MANAGE, member READ}} and commits 200;</li>
     *   <li>request 2 reuses the <em>same</em> key with a <em>different</em> canonical fingerprint
     *       - it asks for {@code EVERYONE} with {@code confirmPublicExposure=true} - and is
     *       answered 409, never a 5xx;</li>
     *   <li>the committed set is still exactly the one reserved by request 1: a reserved key is
     *       never rewritten, so a public exposure cannot escape by key reuse;</li>
     *   <li>zero EVERYONE row, one MANAGE row, and exactly one audited operation for the key.</li>
     * </ol>
     *
     * <p>It is a strictly <em>weaker</em> guarantee than a race would be, and honestly so: this
     * case says nothing about who wins a race for a <em>free</em> key (the honest invariant for
     * that is {@code everyoneRows() == (committedShape().equals(shapeAdminAndEveryone) ? 1 : 0)},
     * which is why no racer here requests EVERYONE). The race for a free key is covered by
     * {@link #whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet()}, which is sound and was
     * left untouched by this batch.</p>
     */
    @Test
    @DisplayName("SEC-14: a reserved idempotency key is never rewritten, so a public exposure cannot escape by key reuse")
    void whenSameKeyWithDifferentFingerprints_thenControlled409AndCompleteSet() throws Exception {
        assertThat(grantsOfFolder()).as("precondition: the node starts empty").isZero();

        String sharedKey = KEY + UUID.randomUUID();
        String reservedShape = shape(
                "u:" + FIXTURE_ADMIN_MEMBERSHIP + ":4", "u:" + FIXTURE_MEMBER_MEMBERSHIP + ":1");
        String bearer = admin();

        int first = putSequentially(bearer, payload(sharedKey, manageGrant(), readGrantForMember()));
        assertThat(first)
                .as("the first writer reserves the key and commits the submitted set")
                .isEqualTo(200);

        // Same key, different canonical fingerprint: {MANAGE, EVERYONE} instead of
        // {MANAGE, member READ}. This is the fingerprint divergence, not a concurrency outcome.
        int second = putSequentially(bearer, payload(sharedKey, manageGrant(), everyoneGrant()));
        assertThat(second)
                .as("a fingerprint divergence under a reserved key is a controlled 409, never a 5xx")
                .isEqualTo(409);

        assertThat(committedShape())
                .as("a reserved key is never rewritten, so the EVERYONE exposure cannot escape")
                .isEqualTo(reservedShape);
        assertThat(everyoneRows()).as("no public exposure was committed").isZero();
        assertThat(manageRows()).isOne();
        assertThat(memberRows()).as("the reserved set kept its second row").isOne();
        // One key is one operation: neither the reuse nor the rejected payload created a row.
        assertThat(auditOperationsForKey(sharedKey)).isOne();
    }

    @Test
    @DisplayName("SEC-14: the same key and the same payload replays to one committed operation")
    void whenSameKeyAndSamePayload_thenExactlyOneCommittedOperation() throws Exception {
        String sharedKey = KEY + UUID.randomUUID();
        String body = payload(sharedKey, manageGrant(), readGrantForMember());

        List<Integer> statuses = runConcurrently(List.of(body, body, body, body));

        assertThat(statuses).hasSize(4).allMatch(status -> status == 200);
        assertThat(auditOperationsForKey(sharedKey)).isOne();
        assertThat(committedShape())
                .as("an exact replay commits the replayed set once")
                .isEqualTo(shape("u:" + FIXTURE_ADMIN_MEMBERSHIP + ":4", "u:" + FIXTURE_MEMBER_MEMBERSHIP + ":1"));
        assertThat(manageRows()).isOne();
        assertThat(memberRows()).isOne();
    }

    /**
     * B8.2 (RNF-03, MT-B8.2-04): the audit/revision pair stays consistent with the committed set.
     *
     * <p>The existing race test proves the <em>set</em> is complete. It does not touch the second half
     * of the BDD edge ("audit/revision remain consistent"), so a lost update on
     * {@code acl_grant_revision} - the counter every ACL snapshot cursor compares itself against -
     * would survive: the grants would be right and the cursors would be reading a revision that never
     * happened. This case pins the two together.
     *
     * <p>Non-vacuity, stated precisely: the counter is read before and after the race and the delta is
     * compared with the number of committed operations. A non-atomic {@code revision = revision + 1}
     * read in Java loses an update under six concurrent writers and the delta comes out <em>below</em>
     * the number of successes, which is the assertion that fails. The counter is a native
     * {@code ON CONFLICT DO UPDATE SET revision = revision + 1} evaluated by PostgreSQL, so a correct
     * implementation always advances exactly once per committed operation.
     */
    @Test
    @DisplayName("RNF-03: six concurrent PUTs advance the grant revision exactly once per committed operation")
    void whenConcurrentPuts_thenRevisionAdvancesOncePerCommittedOperation() throws Exception {
        long revisionBefore = grantRevision();
        List<Integer> statuses = runConcurrently(List.of(
                payload(KEY + UUID.randomUUID(), manageGrant()),
                payload(KEY + UUID.randomUUID(), manageGrant(), readGrantForMember()),
                payload(KEY + UUID.randomUUID(), manageGrant(), writeGrantForMember2()),
                payload(KEY + UUID.randomUUID(), manageGrant()),
                payload(KEY + UUID.randomUUID(), manageGrant(), readGrantForMember()),
                payload(KEY + UUID.randomUUID(), manageGrant(), writeGrantForMember2())));

        assertThat(statuses).hasSize(WRITERS).allMatch(status -> status == 200);
        int committed = auditSuccessOperations();
        assertThat(committed).isEqualTo(WRITERS);
        assertThat(grantRevision() - revisionBefore)
                .as("each committed operation must advance the revision exactly once: a lost update "
                        + "would leave the snapshot cursor comparing against a revision that never happened")
                .isEqualTo(committed);
    }

    /**
     * B8.2 (RNF-03, MT-B8.2-04): the write lock is per node, so a race on one node must not be able
     * to truncate or blend the grant set of another. A company-wide lock would pass the
     * single-node race test and still be a defect here; a missing lock would fail both.
     *
     * <p>Non-vacuity: the second node starts with its own complete set, and the assertion is that it
     * still holds exactly that set after six writers hammer the <em>other</em> node. A replace-all
     * that leaked across nodes would drop or rewrite those rows.
     */
    @Test
    @DisplayName("RNF-03: a race on one node never disturbs the grant set of another node")
    void whenConcurrentPutsTargetOneNode_thenAnotherNodeIsUntouched() throws Exception {
        UUID otherFolder = UUID.fromString("b0000000-0000-4000-8000-0000000000f0");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Another', ?, 1, TRUE)",
                otherFolder, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + otherFolder + "/");
        grantDirect(FIXTURE_COMPANY, ResourceType.FOLDER, otherFolder, FIXTURE_ADMIN_MEMBERSHIP,
                PermissionLevel.MANAGE);
        String otherNodeShapeBefore = shape("u:" + FIXTURE_ADMIN_MEMBERSHIP + ":4");
        assertThat(committedShapeOf(otherFolder)).isEqualTo(otherNodeShapeBefore);

        List<Integer> statuses = runConcurrently(List.of(
                payload(KEY + UUID.randomUUID(), manageGrant()),
                payload(KEY + UUID.randomUUID(), manageGrant(), readGrantForMember()),
                payload(KEY + UUID.randomUUID(), manageGrant()),
                payload(KEY + UUID.randomUUID(), manageGrant(), writeGrantForMember2()),
                payload(KEY + UUID.randomUUID(), manageGrant()),
                payload(KEY + UUID.randomUUID(), manageGrant(), readGrantForMember())));

        assertThat(statuses).hasSize(WRITERS).allMatch(status -> status == 200);
        assertThat(committedShapeOf(otherFolder))
                .as("the raced node's writers must not truncate, blend or rewrite the other node")
                .isEqualTo(otherNodeShapeBefore);
        assertThat(grantsOfFolder())
                .as("and the raced node still holds a complete set")
                .isPositive();
    }

    /**
     * Same rule as {@code AclGrantRevisionRepository#current}: a tenant with no row has never had a
     * grant mutation, so its logical revision is 0. The read must therefore tolerate the empty case
     * instead of throwing, which is also what makes "before" a usable baseline here.
     */
    private long grantRevision() {
        List<Long> revisions = jdbcTemplate.queryForList(
                "SELECT revision FROM acl_grant_revision WHERE company_id = ?", Long.class, FIXTURE_COMPANY);
        return revisions.isEmpty() ? 0L : revisions.get(0);
    }

    private String committedShapeOf(UUID folderId) {
        List<String> rows = jdbcTemplate.queryForList(
                "SELECT CASE WHEN subject_everyone = TRUE THEN 'e:' ELSE 'u:' END "
                        + "|| COALESCE(subject_user_id::text, '-') || ':' || level "
                        + "FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' AND resource_id = ?",
                String.class, FIXTURE_COMPANY, folderId);
        return String.join("|", new TreeSet<>(rows));
    }

    private String[] grantsOfShape(int shape) {
        return switch (shape) {
            case 0 -> new String[]{manageGrant()};
            case 1 -> new String[]{manageGrant(), readGrantForMember()};
            default -> new String[]{manageGrant(), writeGrantForMember2()};
        };
    }

    private String unionOf(String... shapes) {
        Set<String> rows = new TreeSet<>();
        for (String shape : shapes) {
            for (String row : shape.split("\\|")) {
                rows.add(row);
            }
        }
        return String.join("|", rows);
    }

    /**
     * The committed grant set of the raced node, described as {@code type:subject:level} rows in
     * sorted order, so two sets are comparable regardless of commit order.
     */
    private String committedShape() {
        List<String> rows = jdbcTemplate.queryForList(
                "SELECT CASE WHEN subject_everyone = TRUE THEN 'e:' ELSE 'u:' END "
                        + "|| COALESCE(subject_user_id::text, '-') || ':' || level "
                        + "FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' AND resource_id = ?",
                String.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
        return String.join("|", new TreeSet<>(rows));
    }

    private List<Integer> runConcurrently(List<String> payloads) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(payloads.size());
        try {
            List<Callable<Integer>> calls = new ArrayList<>();
            String bearer = admin();
            for (String body : payloads) {
                calls.add(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return mockMvc.perform(put(folderPermissions())
                                    .header("Authorization", bearer)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                            .andReturn().getResponse().getStatus();
                });
            }
            List<Future<Integer>> futures = new ArrayList<>();
            calls.forEach(call -> futures.add(pool.submit(call)));
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(60, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    /** A single sequential request; used where an outcome must not depend on thread scheduling. */
    private int putSequentially(String bearer, String body) throws Exception {
        return mockMvc.perform(put(folderPermissions())
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn().getResponse().getStatus();
    }

    private String folderPermissions() {
        return "/internal/folders/" + FIXTURE_FOLDER + "/permissions";
    }

    private String manageGrant() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_ADMIN_MEMBERSHIP
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String readGrantForMember() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_MEMBER_MEMBERSHIP
                + "\",\"permissions\":[\"READ\"]}";
    }

    private String writeGrantForMember2() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + MEMBER2_MEMBERSHIP
                + "\",\"permissions\":[\"READ\",\"WRITE\"]}";
    }

    private String everyoneGrant() {
        return "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}";
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true"
                + ",\"grants\":[" + String.join(",", grants) + "]}";
    }

    private int grantsOfFolder() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ?", Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
        return count == null ? 0 : count;
    }

    private int manageRows() {
        return rows(FIXTURE_ADMIN_MEMBERSHIP, 4);
    }

    /**
     * Count of distinct grant subjects on the raced node.
     *
     * <p>B8.1-fix (G-7): the EVERYONE branch used to be {@code 'e:' || level}, which made the
     * <em>level</em> part of the subject's identity. Two EVERYONE rows at different levels - a
     * state that only a level-downgrade or a hand-edited row would produce - would then count as
     * two subjects, so this helper would have reported "no duplicate" on a set that in fact holds
     * two rows for the same subject. EVERYONE is one subject whatever its level, so the identity is
     * the constant {@code 'e:-'}. With that fix the equality
     * {@code distinctSubjects() == grantsOfFolder()} also becomes a real tripwire for the EVERYONE
     * case: two EVERYONE rows now collapse to one subject and break the equality.</p>
     */
    private int distinctSubjects() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT COALESCE(subject_user_id::text, 'e:-')) FROM node_grant "
                        + "WHERE company_id = ? AND resource_type = 'FOLDER' AND resource_id = ?",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
        return count == null ? 0 : count;
    }

    private int memberRows() {
        return rows(FIXTURE_MEMBER_MEMBERSHIP, 1);
    }

    private int rows(UUID subjectUserId, int level) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ? AND level = ?",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER, subjectUserId, level);
        return count == null ? 0 : count;
    }

    private int everyoneRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
        return count == null ? 0 : count;
    }

    private int auditSuccessOperations() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND outcome = 'SUCCESS'",
                Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }

    private int auditOperationsForKey(String idempotencyKey) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                Integer.class, FIXTURE_COMPANY, idempotencyKey);
        return count == null ? 0 : count;
    }
}
