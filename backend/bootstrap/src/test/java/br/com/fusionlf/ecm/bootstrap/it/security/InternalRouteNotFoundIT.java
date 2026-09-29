package br.com.fusionlf.ecm.bootstrap.it.security;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert;
import br.com.fusionlf.ecm.security.impl.web.advice.GlobalExceptionHandler;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SEC-22, BUG-ACL-02 (fixed in B8.1-fix): a mapping that does not exist under {@code /internal} is
 * a client-side mistake and must be answered as {@code 404}, never as {@code 500}.
 *
 * <p>{@code NoResourceFoundException} (Spring 6) used to fall through to the catch-all handler, so
 * route probing polluted the server-side log and metrics with {@code 500} and broke the
 * {@code 404} (does not exist) vs {@code 500} (server failure) distinction that ADR-018 and the
 * rest of the API depend on. The body must also stay inside the closed anti-PII projection: no
 * class name, no framework name, no table and no id.</p>
 */
class InternalRouteNotFoundIT extends AbstractIT {

    /** Suffix the handler appends to a path it had to shorten (see {@code GlobalExceptionHandler}). */
    private static final String TRUNCATION_MARKER = "...";

    @Test
    @DisplayName("SEC-22: an unknown internal route is 404 with a clean body, not 500")
    void whenInternalRouteDoesNotExist_then404WithCleanBody() throws Exception {
        String body = mockMvc.perform(get("/internal/route-that-does-not-exist"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).isEqualTo("{\"message\":\"Resource not found\",\"status\":404}");
        DeniedProjectionAssert.assertDeniedBodyIsClean(body,
                FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
    }

    @Test
    @DisplayName("SEC-22: a folder route with the wrong shape is 404, not 500")
    void whenInternalRouteHasWrongShape_then404WithCleanBody() throws Exception {
        // The tree of a folder is served by /internal/folders/tree; /internal/folders/{id}/tree does
        // not exist. The status of a non-existent mapping must not depend on the path shape.
        String body = mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER + "/tree"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        DeniedProjectionAssert.assertDeniedBodyIsClean(body,
                FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
    }

    /**
     * B8.1-fix etapa 3 (Y-5): {@code unmapped_route} logged {@code getResourcePath()} raw. The path
     * is fully attacker-controlled, so an unauthenticated client could write arbitrarily long lines
     * into the security log (log flooding, OWASP A04) and, before the truncation, forge log lines
     * with an embedded newline. The handler now bounds and sanitizes the value; this test binds the
     * {@code unmapped_route} log of a route that does not exist and asserts both the bound and the
     * anti-PII contract of the log - the previous version of this class asserted only the body, so
     * the log was never checked at all.
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("SEC-22/A04: the unmapped-route log is bounded and clean, never the raw path")
    void whenUnmappedRoutePathIsAttackerControlled_thenTheLogIsBoundedAndClean(CapturedOutput output) throws Exception {
        Logger handlerLogger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        handlerLogger.addAppender(appender);
        // A path far longer than the bound, with a query string and an embedded CR/LF: all three are
        // attacker-controlled and all three must be neutralized.
        String flood = "a".repeat(400);
        String forged = "%0d%0aERROR+forged_line=yes";
        try {
            mockMvc.perform(get("/internal/" + flood + "?q=" + forged))
                    .andExpect(status().isNotFound());
        } finally {
            handlerLogger.detachAppender(appender);
            appender.stop();
        }

        List<ILoggingEvent> events = List.copyOf(appender.list);
        String unmapped = events.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(message -> message.startsWith("unmapped_route"))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "the 404 of an unmapped route must leave an unmapped_route log line; captured: " + events));

        assertThat(unmapped)
                .as("the logged path must be bounded, or an unauthenticated probe can flood the security log")
                .doesNotContain(flood)
                .doesNotContain("forged_line")
                .doesNotContain("\n")
                .doesNotContain("\r")
                .endsWith(TRUNCATION_MARKER);
        assertThat(pathOf(unmapped).length())
                .as("the logged path must be exactly the bound plus the truncation marker")
                .isEqualTo(GlobalExceptionHandler.MAX_LOGGED_PATH_LENGTH + TRUNCATION_MARKER.length());
        // No assertion pins the *exact* prefix of the disclosed path: Spring normalizes
        // getResourcePath() (it drops the leading slash), and pinning that form would test Spring
        // instead of the bound. What matters is the length, the marker and the absence of the flood.
        // The same anti-PII contract of the denied path, now applied to this log too.
        DeniedProjectionAssert.assertDeniedLogIsClean(unmapped,
                FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
        // The raw path must not reach the process output through any other route either.
        assertThat(output).doesNotContain(flood);
    }

    /** The value logged as {@code path=...}, i.e. everything the handler chose to disclose. */
    private String pathOf(String logLine) {
        int start = logLine.indexOf("path=") + "path=".length();
        return logLine.substring(start).trim();
    }
}
