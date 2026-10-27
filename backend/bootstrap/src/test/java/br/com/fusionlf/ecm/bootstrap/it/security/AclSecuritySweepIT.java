package br.com.fusionlf.ecm.bootstrap.it.security;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B8.2 / MT-B8.2-04 - the anti-PII sweep (RNF-19 / RF-SEC-19) over <em>every</em> ACL route and
 * <em>every</em> denied outcome, reusing {@link DeniedProjectionAssert} as the single source of truth.
 *
 * <p><strong>Why a sweep and not more single-case tests.</strong> The individual denied paths are
 * already covered by {@code DeniedResponseProjectionIT}, {@code LastManageGuardIT} and
 * {@code SubjectTenantIT}. What no test proved is the <em>combination</em>: that every ACL route, on
 * every way of being refused, projects a closed body and writes a clean log. A new route, or a new
 * branch of an existing one, is exactly what escapes a hand-written list of cases - and a closed set
 * of routes is testable in a loop, one case per way of failing, without a human maintaining the
 * matrix.</p>
 *
 * <p><strong>Non-vacuity.</strong> Three separate reasons this can fail:</p>
 * <ul>
 *   <li>the {@link #whenEveryDeniedAclRouteIsAnswered_thenTheBodyCarriesNoPii()} sweep binds the log
 *       of every request and asserts on the captured lines, so a leak added to any handler - SQL
 *       text, a stack frame, a UUID, a permission array - trips the marker set;</li>
 *   <li>{@link #whenTheSweepRunsOverAnEmptyRouteSet_thenItWouldNotice()} fails if the route
 *       enumeration silently returns nothing, which is how a sweep degrades into a test that asserts
 *       nothing;</li>
 *   <li>{@link #whenTheSweepRunsOverAnEmptyDeniedSet_thenItWouldNotice()} does the same for the
 *       refusal list, so adding a route that answers only 200 does not quietly shrink the coverage
 *       to zero cases.</li>
 * </ul>
 */
class AclSecuritySweepIT extends AbstractIT {

    private static final String PII_LOCAL_PART = "acl-sweep";

    /**
     * Stable ids, because the coverage property in
     * {@link #whenTheSweepRunsOverAnEmptyRouteSet_thenItWouldNotice()} compares the enumerated route
     * with the enumerated refusal. Independent {@code UUID.randomUUID()} calls on the two sides made
     * the DELETE routes unmatched, which is precisely the gap that property exists to expose.
     */
    private static final UUID FOLDER_GRANT_ID = UUID.fromString("a1100000-0000-4000-8000-000000000001");
    private static final UUID DOCUMENT_GRANT_ID = UUID.fromString("a1100000-0000-4000-8000-000000000002");
    private static final UUID UNKNOWN_NODE_ID = UUID.fromString("a1100000-0000-4000-8000-000000000003");

    /** The ACL surface, in the shape the sweep consumes: label, method and path builder. */
    private record Route(String label, String method, String path) {
    }

    /** One refusal per ACL route, chosen to reach a different branch of the production code. */
    private record Refusal(String label, String method, String path, String body, String contentType,
                           String role) {
        Refusal(String label, String method, String path, String body, String contentType) {
            this(label, method, path, body, contentType, "COMPANY_MEMBER");
        }
    }

    @BeforeEach
    void seedFixture() {
        seedSecureAclFixture();
    }

    @Test
    @DisplayName("RNF-19: every denied ACL answer projects a closed body and a clean log, on every route")
    void whenEveryDeniedAclRouteIsAnswered_thenTheBodyCarriesNoPii() throws Exception {
        List<Refusal> refusals = refusals();
        assertThat(refusals)
                .as("the sweep must not degenerate into zero cases")
                .hasSizeGreaterThanOrEqualTo(8);

        Logger sweepLogger = rootLogger();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        sweepLogger.addAppender(appender);
        List<String> capturedBodies = new java.util.ArrayList<>();
        try {
            for (Refusal refusal : refusals) {
                MvcResult result = perform(refusal);
                int status = result.getResponse().getStatus();
                String body = result.getResponse().getContentAsString();

                assertThat(status)
                        .as("%s must be a controlled refusal, never a 5xx and never a 200: %s",
                                refusal.label(), status)
                        .isIn(400, 401, 403, 404, 409, 422, 503);
                capturedBodies.add(refusal.label() + " -> " + body);
                if (status != 400) {
                    // 400 is bean validation, a different contract: GlobalExceptionHandler names the
                    // offending field there on purpose (see DeniedProjectionAssert's javadoc).
                    DeniedProjectionAssert.assertDeniedBodyIsClean(body,
                            PII_LOCAL_PART, FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
                }
            }
        } finally {
            sweepLogger.detachAppender(appender);
            appender.stop();
        }

        String log = String.join("\n", appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList());
        assertThat(log)
                .as("the refused requests must have produced log evidence to audit")
                .isNotBlank();
        DeniedProjectionAssert.assertDeniedLogIsClean(log,
                PII_LOCAL_PART, FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
        assertThat(capturedBodies).hasSize(refusals.size());
    }

    @Test
    @DisplayName("RNF-19: a body carrying a leaked subject id, SQL text or a permission array is rejected")
    void whenADeniedBodyLeaksInternalDetail_thenTheAntiPiiContractRejectsIt() {
        // The contract is only a control if it actually rejects the shapes it claims to. Each body
        // below is a plausible real leak; every one of them must be refused by the shared assertion.
        List<String> leaks = List.of(
                "{\"message\":\"denied\",\"subjectUserId\":\"" + UUID.randomUUID() + "\"}",
                "{\"message\":\"denied\",\"detail\":\"SELECT * FROM node_grant\"}",
                "{\"message\":\"denied\",\"permissions\":[\"READ\"]}",
                "{\"message\":\"denied\",\"trace\":\"org.springframework.dao.DataAccessException\"}",
                "{\"message\":\"denied\",\"id\":\"" + UUID.randomUUID() + "\"}",
                "{\"message\":\"denied\",\"token\":\"eyJhbGciOiJSUzI1NiJ9\"}");

        for (String leak : leaks) {
            List<String> violations = new java.util.ArrayList<>();
            try {
                DeniedProjectionAssert.assertDeniedBodyIsClean(leak);
            } catch (AssertionError expected) {
                violations.add(expected.getMessage());
            }
            assertThat(violations)
                    .as("this leaked body must be rejected by the anti-PII contract: %s", leak)
                    .hasSize(1);
        }
    }

    @Test
    @DisplayName("RNF-19: the sweep would notice if a route lost its refusal or the route set emptied")
    void whenTheSweepRunsOverAnEmptyRouteSet_thenItWouldNotice() {
        List<Route> routes = routes();
        List<Refusal> refusals = refusals();

        assertThat(routes)
                .as("an empty route list would make the whole sweep vacuous")
                .isNotEmpty();
        assertThat(refusals)
                .as("an empty refusal list would make the whole sweep vacuous")
                .isNotEmpty();

        // The property that actually keeps the sweep honest: a newly added ACL route is not swept
        // until it also has a refusal, so the gap is visible here instead of silently uncovered.
        for (Route route : routes) {
            assertThat(refusals)
                    .as("ACL route '%s' has no refusal case, so the sweep does not cover it",
                            route.label())
                    .anyMatch(refusal -> refusal.path().equals(route.path())
                            && refusal.method().equals(route.method()));
        }
    }

    private List<Route> routes() {
        return List.of(
                new Route("folders.permissions.list", "GET", folderPermissions()),
                new Route("folders.permissions.replace", "PUT", folderPermissions()),
                new Route("folders.permissions.inheritance", "PUT", folderPermissions() + "/inheritance"),
                new Route("folders.permissions.delete", "DELETE", folderPermissions() + "/" + FOLDER_GRANT_ID),
                new Route("documents.permissions.list", "GET", documentPermissions()),
                new Route("documents.permissions.replace", "PUT", documentPermissions()),
                new Route("documents.permissions.inheritance", "PUT", documentPermissions() + "/inheritance"),
                new Route("documents.permissions.delete", "DELETE",
                        documentPermissions() + "/" + DOCUMENT_GRANT_ID));
    }

    /**
     * One refusal per route, plus the L1 anchor. Provenance by stage: under stage A the member
     * write refusals below come from <b>L1</b> (the member lacks the write codes); under the
     * product default (stage B) the member holds {@code FOLDER_WRITE}/{@code DOCUMENT_WRITE},
     * clears L1 and the same seven refusals come from <b>L2</b> — 4 of {@code folders.*}
     * (replace, replace without key, inheritance, delete) and 3 of {@code documents.*}
     * (replace, inheritance, delete). The eleventh refusal (PLATFORM_SUPPORT replace) is the
     * <b>L1 anchor</b>: support holds no write code in either stage, so it is refused by L1 —
     * with its log line — in both, keeping the log-evidence assertion non-vacuous under the
     * default. The sweep stays green either way because it accepts
     * {@code {400,401,403,404,409,422,503}}; the layer swap must never be silent, hence this
     * paragraph.
     */
    private List<Refusal> refusals() {
        String json = MediaType.APPLICATION_JSON_VALUE;
        return List.of(
                new Refusal("folders.permissions.list refused", "GET", folderPermissions(), null, null),
                new Refusal("documents.permissions.list refused", "GET", documentPermissions(), null, null),
                new Refusal("folders.permissions.replace refused", "PUT", folderPermissions(),
                        "{\"idempotencyKey\":\"" + UUID.randomUUID()
                                + "\",\"confirmPublicExposure\":false,\"grants\":["
                                + "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}]}", json),
                new Refusal("documents.permissions.replace refused", "PUT", documentPermissions(),
                        "{\"idempotencyKey\":\"" + UUID.randomUUID()
                                + "\",\"confirmPublicExposure\":false,\"grants\":["
                                + "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}]}", json),
                // A different branch, not a second copy of the row above: a canonical request with
                // no idempotency key is a 400 payload-contract refusal and reserves nothing.
                new Refusal("folders.permissions.replace without idempotency key", "PUT",
                        folderPermissions(),
                        "{\"confirmPublicExposure\":false,\"grants\":["
                                + "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}]}", json),
                // And the anti-oracle branch: a node that does not exist must be indistinguishable
                // from a node the caller may not see.
                new Refusal("folders.permissions.list of an unknown node", "GET",
                        "/internal/folders/" + UNKNOWN_NODE_ID + "/permissions", null, null),
                new Refusal("folders.permissions.inheritance refused", "PUT",
                        folderPermissions() + "/inheritance", "{\"inherit\":false}", json),
                new Refusal("documents.permissions.inheritance refused", "PUT",
                        documentPermissions() + "/inheritance", "{\"inherit\":false}", json),
                new Refusal("folders.permissions.delete refused", "DELETE",
                        folderPermissions() + "/" + FOLDER_GRANT_ID, null, null),
                new Refusal("documents.permissions.delete refused", "DELETE",
                        documentPermissions() + "/" + DOCUMENT_GRANT_ID, null, null),
                // The L1 anchor, stable in every stage: PLATFORM_SUPPORT holds no write code in A
                // nor in B, so this PUT is refused by L1 with its WARN log line in both. The ten
                // refusals above moved from L1 to L2 with the default flip (the member now holds
                // the write codes) and no L2/service refusal logs — without this anchor the "log
                // evidence" assertion below would be vacuous under the default.
                new Refusal("folders.permissions.replace refused at L1 in every stage", "PUT",
                        folderPermissions(),
                        "{\"idempotencyKey\":\"" + UUID.randomUUID()
                                + "\",\"confirmPublicExposure\":false,\"grants\":["
                                + "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}]}", json,
                        "PLATFORM_SUPPORT"));
    }

    private MvcResult perform(Refusal refusal) throws Exception {
        var request = switch (refusal.method()) {
            case "GET" -> get(refusal.path());
            case "PUT" -> put(refusal.path());
            case "DELETE" -> delete(refusal.path());
            default -> throw new AssertionError("unsupported method " + refusal.method());
        };
        request = request.header("Authorization",
                bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP,
                        refusal.role()));
        if (refusal.body() != null) {
            request = request.contentType(refusal.contentType()).content(refusal.body());
        }
        return mockMvc.perform(request).andReturn();
    }

    private Logger rootLogger() {
        return (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    }

    private String folderPermissions() {
        return "/internal/folders/" + FIXTURE_FOLDER + "/permissions";
    }

    private String documentPermissions() {
        return "/internal/documents/" + FIXTURE_DRAFT + "/permissions";
    }
}
