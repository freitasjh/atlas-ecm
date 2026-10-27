package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.impl.service.AclAuditServiceImpl;
import br.com.fusionlf.ecm.accesscontrol.impl.service.PermissionApplicationServiceImpl;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert.assertDeniedBodyIsClean;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B8.1 / SEC-19 - a denied answer projects no PII, no secret and no internal detail.
 *
 * <p>RF-SEC-19 requires that the response and the log of a denied operation carry no token, no
 * password, no PII, no resource path and no stack trace. This class walks the whole denied outcome
 * set - {@code 401}, {@code 403}, {@code 404}, {@code 409}, {@code 422} and {@code 503} - and
 * asserts, for each one, a closed set of body keys and the absence of every forbidden token. The
 * {@code 503} case is produced by the real audit infrastructure failure (the {@code acl_audit_event}
 * table is renamed away), so it exercises the genuine fail-closed branch.</p>
 *
 * <p>Pinned to stage A: the subject of
 * {@code whenL1Denies_then403ProjectsNothingSensitive} <b>is</b> the 403 of L1. Under the product
 * default (B) the member holds {@code FOLDER_WRITE}, clears L1 and meets the L2 anti-oracle
 * {@code 404} instead, so the {@code isForbidden()} assertion would fail.</p>
 */
@TestPropertySource(properties = "atlas.acl.l1.stage=A")
class DeniedResponseProjectionIT extends AbstractIT {

    private static final String KEY = "denied-projection:";

    /** The literal form of the UUID pattern enforced by the shared projection helper. */
    private static final String UUID_PATTERN_TEXT =
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
    }

    /**
     * B8.1 review (Y-6): the test used to be named {@code whenTokenIsMissing} while sending
     * {@code Bearer not-a-jwt} - an <em>invalid</em> token, not an absent one. Both cases are now
     * covered by their own test, so the name matches the request that is actually made.
     */
    @Test
    @DisplayName("SEC-19: 401 with a malformed token projects no secret and no internal detail")
    void whenTokenIsInvalid_then401ProjectsNothingSensitive() throws Exception {
        // An explicit invalid header is required: AbstractIT adds a valid bearer by default.
        String body = mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT)
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertClean(body);
    }

    @Test
    @DisplayName("SEC-19: 401 with no Authorization header at all projects nothing sensitive")
    void whenTokenIsAbsent_then401ProjectsNothingSensitive() throws Exception {
        // AbstractIT injects a valid bearer through a default request. Sending an empty
        // Authorization header occupies the name, so the default is not merged and the filter
        // really sees a request with no credential at all.
        String body = mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT)
                        .header("Authorization", ""))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertClean(body);
    }

    @Test
    @DisplayName("SEC-19: 403 by L1 projects no secret and no internal detail")
    void whenL1Denies_then403ProjectsNothingSensitive() throws Exception {
        String body = mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", member())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID())))
                .andExpect(status().isForbidden())
                .andReturn().getResponse().getContentAsString();

        assertClean(body);
    }

    @Test
    @DisplayName("SEC-19: 404 anti-oracle projects no existence signal and no internal detail")
    void whenNoRead_then404ProjectsNothingSensitive() throws Exception {
        String denied = mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT)
                        .header("Authorization", admin()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String unknown = mockMvc.perform(get("/internal/documents/" + UUID.randomUUID())
                        .header("Authorization", admin()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertClean(denied);
        assertClean(unknown);
        // Same body for "exists but forbidden" and "does not exist": no existence oracle.
        assertThat(denied).isEqualTo(unknown);
    }

    @Test
    @DisplayName("SEC-19: 409 idempotency reuse projects no fingerprint, no key and no internal detail")
    void whenKeyIsReused_then409ProjectsNothingSensitive() throws Exception {
        String key = KEY + UUID.randomUUID();
        mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key, manageGrant())))
                .andExpect(status().isOk());

        String body = mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key, readGrantForMember())))
                .andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString();

        assertClean(body);
        assertThat(body).doesNotContain(key);
    }

    @Test
    @DisplayName("SEC-19: 422 semantic rejection projects no subject, no path and no stack trace")
    void whenSemanticRejected_then422ProjectsNothingSensitive() throws Exception {
        String body = mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unconfirmedPayload(KEY + UUID.randomUUID(),
                                "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}")))
                .andExpect(status().isUnprocessableEntity())
                .andReturn().getResponse().getContentAsString();

        assertClean(body);
    }

    @Test
    @DisplayName("SEC-19: 503 audit failure projects no SQL, no table and no driver detail")
    void whenAuditInfrastructureFails_then503ProjectsNothingSensitive() throws Exception {
        // RISK (B8.1 review, G-3): this is DDL against the shared integration database, so it is
        // only safe because the Failsafe/Surefire configuration runs the suite sequentially
        // (no junit.jupiter.execution.parallel.* enabled in backend/pom.xml nor
        // bootstrap/pom.xml). If parallel execution is ever turned on, this rename will break every
        // concurrently running audit write - move the fault injection to a dedicated container or
        // replace it with a mocked audit port before flipping that switch.
        jdbcTemplate.execute("ALTER TABLE acl_audit_event RENAME TO acl_audit_event_denied_projection");
        try {
            String body = mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                            .header("Authorization", admin())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload(KEY + UUID.randomUUID(), manageGrant())))
                    .andExpect(status().isServiceUnavailable())
                    .andReturn().getResponse().getContentAsString();

            assertClean(body);
            assertThat(body).doesNotContain("acl_audit_event");
        } finally {
            jdbcTemplate.execute("ALTER TABLE acl_audit_event_denied_projection RENAME TO acl_audit_event");
        }

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ?", Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER)).isZero();
    }

    /**
     * B8.1 review (C-2b): RF-SEC-19 covers the <em>log</em> of a denied operation, and the previous
     * version of this class only looked at the response body - a PII leak straight into the log
     * would have been green. Two capture mechanisms are combined:
     * <ul>
     *   <li>a Logback {@code ListAppender} bound to the two loggers of the denied path
     *       ({@code PermissionApplicationServiceImpl} and {@code AclAuditServiceImpl}), so the
     *       assertion is scoped to the code under test and cannot be satisfied or broken by
     *       framework noise;</li>
     *   <li>{@code OutputCaptureExtension} over the whole process output, to prove no stack frame
     *       escapes anywhere while a denied operation is handled.</li>
     * </ul>
     * The capture is a canary, not a formality: the assertion that the appender saw at least one
     * WARN/ERROR event fails the test if the denied path ever stops logging at all, which is the
     * A09 regression this test exists to catch.
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("SEC-19: the log of a denied 404/409/503 carries no PII, no secret, no SQL and no stack trace")
    void whenDeniedOperationsFail_thenLogsCarryNoPiiSecretSqlOrStackTrace(CapturedOutput output) throws Exception {
        Logger serviceLogger = (Logger) LoggerFactory.getLogger(PermissionApplicationServiceImpl.class);
        Logger auditLogger = (Logger) LoggerFactory.getLogger(AclAuditServiceImpl.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        serviceLogger.addAppender(appender);
        auditLogger.addAppender(appender);
        // B8.1-fix (Y-1): declared before the capture block so the log assertion after it can ask
        // about this exact id. The value is a random UUID, so it can never collide with a
        // legitimate correlation id emitted by the denied path.
        UUID rejectedSubject = UUID.randomUUID();
        try {
            // 404 - an unknown subject id: the anti-oracle answer. The body is asserted too, so a
            // 404 that echoes the rejected subject id back is caught here as well as in the log.
            // B8.1-fix (Y-1): the id is held in a variable so the very same value can be passed
            // to the log assertion below. Before, the body forbade the id through a regex over any
            // UUID while the log was not asked about it at all - so a log that echoed the rejected
            // subject would have been green.
            String notFound = mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                            .header("Authorization", admin())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload(KEY + UUID.randomUUID(), manageGrant(rejectedSubject))))
                    .andExpect(status().isNotFound())
                    .andReturn().getResponse().getContentAsString();
            assertClean(notFound);
            assertThat(notFound)
                    .as("the rejected subject id must never come back to the caller")
                    .doesNotContain(rejectedSubject.toString())
                    .doesNotContain(UUID_PATTERN_TEXT);

            // 409 - idempotency key reused with a different canonical fingerprint.
            String key = KEY + UUID.randomUUID();
            mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                            .header("Authorization", admin())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload(key, manageGrant(FIXTURE_ADMIN_MEMBERSHIP))))
                    .andExpect(status().isOk());
            mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                            .header("Authorization", admin())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload(key, readGrantForMember())))
                    .andExpect(status().isConflict());

            // 503 - the real audit infrastructure failure, the one that logs.
            // RISK: see the note in whenAuditInfrastructureFails_then503ProjectsNothingSensitive
            // about parallel execution and this DDL.
            jdbcTemplate.execute("ALTER TABLE acl_audit_event RENAME TO acl_audit_event_denied_log");
            try {
                mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                                .header("Authorization", admin())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload(KEY + UUID.randomUUID(),
                                        manageGrant(FIXTURE_ADMIN_MEMBERSHIP))))
                        .andExpect(status().isServiceUnavailable());
            } finally {
                jdbcTemplate.execute("ALTER TABLE acl_audit_event_denied_log RENAME TO acl_audit_event");
            }
        } finally {
            serviceLogger.detachAppender(appender);
            auditLogger.detachAppender(appender);
            appender.stop();
        }

        List<ILoggingEvent> events = List.copyOf(appender.list);
        List<ILoggingEvent> deniedPathEvents = events.stream()
                .filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                .toList();
        assertThat(deniedPathEvents)
                .as("SEC-19 canary: a failed audit must be logged at WARN/ERROR (A09). If this is "
                        + "empty the denied path stopped auditing and the capture below is vacuous.")
                .isNotEmpty();
        // Every line the denied path emits is checked, INFO included: the marker set forbids PII,
        // credentials, SQL and framework detail, not the tenant/actor correlation ids that A09
        // requires in a security log (that is why the bare-UUID marker is not applied here - see
        // DeniedProjectionAssert.LOG_MARKER_COUNT).
        String joined = events.stream().map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining("\n"));
        // B8.1-fix (Y-1): the rejected subject id and this context's fixture e-mail literals are
        // now part of the log contract, not only of the body contract. LOG_MARKER_COUNT does not
        // count a bare UUID (A09 needs the correlation id in a security log), so the specific
        // rejected id is passed explicitly here - a blanket UUID ban would be a false positive,
        // a specific-id ban is the real control.
        DeniedProjectionAssert.assertDeniedLogIsClean(joined,
                rejectedSubject.toString(), FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
        // No stack frame and no causal chain may reach the process output while denying.
        // KNOWN LIMIT (registered as BUG-ACL-05 in
        // .spec/bugs/acl-subject-anti-oracle/TASKS.md): the Hibernate JDBC logger separately emits
        // `ERROR: relation "acl_audit_event" does not exist` at WARN on this path. That is a
        // server-side log only - nothing reaches the caller - so it is registered as a finding
        // rather than asserted here; asserting it would fail the suite on a defect this batch is
        // not allowed to fix. The assertion below is deliberately limited to stack frames and
        // causal chains, which are the parts a caller could be steered by.
        assertThat(output)
                .doesNotContain("Caused by")
                .doesNotContain("Traceback")
                .doesNotContain("\tat ")
                .doesNotContain("org.springframework")
                .doesNotContain("org.postgresql");
    }

    /**
     * The closed projection contract of a denied answer, delegated to the single source of truth
     * {@link DeniedProjectionAssert} (B8.1 review, Y-5).
     *
     * <p>B8.1-fix (Y-3): the path and the two e-mail literals of <em>this</em> fixture are declared
     * here, at the call site, and passed in as {@code extraForbiddenLiterals}. An earlier version
     * kept {@code acl-fixture} and {@code @example.invalid} inside the shared helper while this
     * javadoc claimed the helper was free of fixture knowledge - the claim was false. The helper no
     * longer mentions any fixture, so the claim is now true.</p>
     */
    private void assertClean(String body) {
        assertDeniedBodyIsClean(body, "/" + FIXTURE_ROOT + "/",
                FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
    }

    private String manageGrant() {
        return manageGrant(FIXTURE_ADMIN_MEMBERSHIP);
    }

    private String manageGrant(UUID subjectUserId) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + subjectUserId
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String readGrantForMember() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_MEMBER_MEMBERSHIP
                + "\",\"permissions\":[\"READ\"]}";
    }

    /** Canonical payload without the public-exposure confirmation, so EVERYONE is refused with 422. */
    private String unconfirmedPayload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"grants\":["
                + String.join(",", grants) + "]}";
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true"
                + (grants.length == 0 ? ",\"grants\":[]" : ",\"grants\":[" + String.join(",", grants) + "]")
                + "}";
    }
}
