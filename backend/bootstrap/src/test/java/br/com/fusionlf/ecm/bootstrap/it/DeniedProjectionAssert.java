package br.com.fusionlf.ecm.bootstrap.it;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Single source of truth of the SEC-19 anti-PII contract (RF-SEC-19 / ADR-018).
 *
 * <p>Extracted from {@code DeniedResponseProjectionIT#assertClean} after the B8.1 review: the
 * marker set was duplicated with a weaker six-marker copy in {@code LastManageGuardIT}, which meant
 * two ITs could disagree about what "clean" means. Every IT that asserts a denied answer is now a
 * consumer of this class, so a new marker is added once and applies everywhere.</p>
 *
 * <p>Scope: the closed contract applies to the <strong>denied</strong> outcome set
 * ({@code 401}, {@code 403}, {@code 404}, {@code 409}, {@code 422}, {@code 503}). A {@code 400}
 * produced by bean validation is a different contract - {@code GlobalExceptionHandler#handleValidation}
 * legitimately names the offending <em>field</em> - so no denied-answer IT applies these markers to
 * a {@code 400} body, and doing so would be a false positive rather than a stronger control.</p>
 *
 * <p>The marker set is data-driven on purpose: {@link #BODY_MARKER_COUNT} and
 * {@link #LOG_MARKER_COUNT} are computed from the collections below, so the counts reported in the
 * B8.1 evidence cannot drift from the code.</p>
 */
public final class DeniedProjectionAssert {

    /**
     * Literal tokens that must never appear in a denied answer nor in a denied-path log line:
     * credentials, PII, internal schema names, driver and framework detail.
     *
     * <p>{@code Exception}, {@code SELECT} and {@code org.springframework} are deliberately absent
     * here: they are covered case-insensitively by {@link #FORBIDDEN_CASE_INSENSITIVE}, so a
     * reworded leak ({@code exception}, {@code Select}) is still caught.</p>
     *
     * <p>B8.1-fix (Y-3): the two fixture literals {@code acl-fixture} and
     * {@code @example.invalid} used to live here, which contradicted the javadoc claim that this
     * helper "stays free of fixture knowledge" - a class shared across bounded contexts cannot know
     * the e-mail local part of one context's fixture. They are declared by the fixture owner
     * ({@code AbstractIT#FIXTURE_MAIL_LOCAL_PART} / {@code AbstractIT#FIXTURE_MAIL_DOMAIN}) and
     * passed in as {@code extraForbiddenLiterals} by each call site, so this class stays agnostic
     * and a context with a different fixture simply passes its own literals.</p>
     */
    private static final List<String> FORBIDDEN_LITERALS = List.of(
            "Bearer",
            "eyJ",
            "password",
            "secret",
            "credential",
            "Traceback",
            "Caused by",
            "org.postgresql",
            "jdbc",
            "postgres",
            "node_grant",
            "subject_user_id",
            "subject_everyone",
            "granted_by",
            "resource_path",
            "subjectType",
            // G-6: the JSON *key* form, not the bare word. The bare word "permissions" would
            // collide with a future generic message ("Insufficient permissions to read this
            // resource") and make this a false positive instead of a control. What must never
            // leave the process is the caller-supplied permission *array*, which is a JSON key
            // followed by a colon, in a body or in a log line.
            "\"permissions\":");

    /**
     * Body-only literal. The security log names its own structured events
     * {@code acl_audit_secondary} / {@code acl_audit_rejection_race}, so the table name cannot be
     * forbidden there; in a <em>response</em> it must never appear.
     */
    private static final List<String> FORBIDDEN_BODY_ONLY_LITERALS = List.of("acl_audit");

    /**
     * camelCase DTO markers. The snake_case column names are already forbidden above, but a
     * serialized DTO would expose the camelCase spelling instead, so both projections are banned.
     */
    private static final List<String> FORBIDDEN_CAMEL_CASE = List.of(
            "subjectUserId",
            "subjectGroupId",
            "idempotencyKey",
            "fingerprint",
            "payloadHash");

    private static final List<Pattern> FORBIDDEN_CASE_INSENSITIVE = List.of(
            Pattern.compile("exception", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bselect\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("org\\.springframework", Pattern.CASE_INSENSITIVE));

    /** Any UUID is a persisted identifier: no id of company, node, grant or subject may leak. */
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** The only keys a denied answer may carry (RF-SEC-19 closed projection). */
    private static final Set<String> ALLOWED_BODY_KEYS = Set.of(
            "message", "status", "code", "retryAfterSeconds");

    /**
     * Number of independent markers applied by {@link #assertDeniedBodyIsClean}. Recounted by the
     * B8.1 review (the previous evidence claimed 22; the real literal count was 20 plus 2 fixture
     * literals passed per call site).
     */
    public static final int BODY_MARKER_COUNT = FORBIDDEN_LITERALS.size()
            + FORBIDDEN_BODY_ONLY_LITERALS.size()
            + FORBIDDEN_CAMEL_CASE.size()
            + FORBIDDEN_CASE_INSENSITIVE.size()
            + 1;

    /**
     * Same set minus the bare-UUID marker and minus {@code acl_audit} (a body-only literal, see
     * {@link #FORBIDDEN_BODY_ONLY_LITERALS}). A security log is a server-side artifact and OWASP A09
     * requires a tenant/resource correlation identifier there, so forbidding every UUID in the log
     * would be a false positive rather than a stronger control. Nothing of the log leaves the
     * process, and the response body keeps the stricter contract.
     */
    public static final int LOG_MARKER_COUNT = BODY_MARKER_COUNT - 1 - FORBIDDEN_BODY_ONLY_LITERALS.size();

    private DeniedProjectionAssert() {
    }

    /**
     * Full denied-answer contract: closed key set, no forbidden literal, no camelCase DTO marker, no
     * case-insensitive framework/SQL/stack marker and no UUID of any kind.
     *
     * @param body the raw response body
     * @param extraForbiddenLiterals fixture-specific literals (e.g. the root path of the fixture)
     */
    public static void assertDeniedBodyIsClean(String body, String... extraForbiddenLiterals) {
        assertThat(body).as("denied body must not be empty of contract: %s", body).isNotBlank();

        assertThat(bodyKeys(body))
                .as("denied body must expose only the contract keys: %s", body)
                .isSubsetOf(ALLOWED_BODY_KEYS);

        for (String literal : FORBIDDEN_LITERALS) {
            assertThat(body).as("denied body must not carry the literal '%s': %s", literal, body)
                    .doesNotContain(literal);
        }
        for (String literal : FORBIDDEN_BODY_ONLY_LITERALS) {
            assertThat(body).as("denied body must not carry the literal '%s': %s", literal, body)
                    .doesNotContain(literal);
        }
        for (String literal : extraForbiddenLiterals) {
            assertThat(body).as("denied body must not carry the fixture literal '%s': %s", literal, body)
                    .doesNotContain(literal);
        }
        for (String marker : FORBIDDEN_CAMEL_CASE) {
            assertThat(body).as("denied body must not carry the DTO marker '%s': %s", marker, body)
                    .doesNotContain(marker);
        }
        for (Pattern pattern : FORBIDDEN_CASE_INSENSITIVE) {
            assertThat(body).as("denied body must not match the forbidden pattern '%s': %s",
                            pattern.pattern(), body)
                    .doesNotContainPattern(pattern);
        }
        assertThat(body).as("denied body must not carry any UUID: %s", body)
                .doesNotContainPattern(UUID_PATTERN);
    }

    /**
     * Denied-path log contract: same markers minus the bare-UUID check (see {@link #LOG_MARKER_COUNT}).
     * The caller is responsible for having proven the capture was not empty.
     */
    public static void assertDeniedLogIsClean(String logOutput, String... extraForbiddenLiterals) {
        assertThat(logOutput).as("denied log must not be blank: no log line was captured").isNotBlank();

        for (String literal : FORBIDDEN_LITERALS) {
            assertThat(logOutput).as("denied log must not carry the literal '%s': %s", literal, logOutput)
                    .doesNotContain(literal);
        }
        for (String literal : extraForbiddenLiterals) {
            assertThat(logOutput).as("denied log must not carry the fixture literal '%s': %s", literal, logOutput)
                    .doesNotContain(literal);
        }
        for (String marker : FORBIDDEN_CAMEL_CASE) {
            assertThat(logOutput).as("denied log must not carry the DTO marker '%s': %s", marker, logOutput)
                    .doesNotContain(marker);
        }
        for (Pattern pattern : FORBIDDEN_CASE_INSENSITIVE) {
            assertThat(logOutput).as("denied log must not match the forbidden pattern '%s': %s",
                            pattern.pattern(), logOutput)
                    .doesNotContainPattern(pattern);
        }
    }

    /** Top-level JSON keys of a raw body, so the closed projection can be asserted. */
    public static Set<String> bodyKeys(String body) {
        Set<String> keys = new LinkedHashSet<>();
        Matcher matcher = Pattern.compile("\"([A-Za-z][A-Za-z0-9]*)\"\\s*:").matcher(body);
        while (matcher.find()) {
            keys.add(matcher.group(1));
        }
        return keys;
    }
}
