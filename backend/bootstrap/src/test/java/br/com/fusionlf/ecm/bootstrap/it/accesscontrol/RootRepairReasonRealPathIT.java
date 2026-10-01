package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.service.RootAccessStateReader;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.RootRepairRequiredException;
import br.com.fusionlf.ecm.document.api.service.FolderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * The two reasons of the root family that no IT could reach by arranging data, because both need
 * something to GO WRONG inside the readiness read or the provisioning
 * ({@code acl-root-everyone-permissao-perdida}, review loop 2).
 *
 * <p>Separate class on purpose: it replaces two beans ({@link RootAccessStateReader} and
 * {@link RootGrantSeeder}), so it needs its own application context. A spy cannot be used here —
 * stubbing a spy invokes the real method, and a real readiness query or a real seeding would run
 * against the container before the stub took effect.</p>
 *
 * <p><b>Why {@code ROOT_STATE_UNAVAILABLE} is a real path and not a defensive branch.</b>
 * {@code RootAccessStateReaderImpl} really answers {@code 503} when the query cannot be run — that
 * is what its {@code catch (Exception)} does, and it is the only honest answer to "I could not
 * decide". Before this batch that {@code 503} reached the client as an anonymous
 * {@code BaseException}: no {@code code}, no {@code reason}, so the client could not tell "this
 * tenant's root needs a human" from "the database is down". The family would then be inferred from
 * the sentence — and the frontend's fallback for a family it cannot name is
 * {@code drive.loadError}, which offers a RETRY on a deterministic GET.</p>
 *
 * <p><b>What the assertions pin.</b> {@code message} and {@code status} are byte-identical to the
 * path that already produced this reason (a missing port), because a broken tenant in production and
 * the support grep depend on that sentence; {@code code} names the family and {@code reason} names
 * the cause, and they travel together. The three default answers of the frontend for the five
 * reasons are in {@code driveErrors.spec.ts}; this class is what makes those five reachable.</p>
 */
class RootRepairReasonRealPathIT extends AbstractIT {

    private static final Pattern REASON_FIELD = Pattern.compile("\"reason\"\\s*:\\s*\"([A-Z_]+)\"");

    @Autowired
    private FolderService folderService;

    @MockitoBean
    private RootAccessStateReader rootAccessStateReader;

    @MockitoBean
    private RootGrantSeeder rootGrantSeeder;

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        when(rootAccessStateReader.read(any(), any())).thenReturn(
                br.com.fusionlf.ecm.accesscontrol.api.domain.RootAccessState.ready());
    }

    @Test
    @DisplayName("ROOT_STATE_UNAVAILABLE: a reader that really throws answers the family, not an anonymous 503")
    void whenTheReadinessReaderReallyThrows_then503CarriesCodeAndReason() throws Exception {
        // The reader's own contract on an infrastructure failure: `BaseException` with 503 and no
        // root vocabulary at all — it is not an ACL component and cannot know it is answering for a
        // root. The mapping into the family belongs to the caller that knows the root is missing.
        when(rootAccessStateReader.read(any(), any())).thenThrow(
                new br.com.fusionlf.ecm.commons.api.exceptions.BaseException(
                        "Root access state is unavailable",
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));

        for (String endpoint : gateEndpoints()) {
            MvcResult result = mockMvc.perform(get(endpoint)
                    .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY,
                            FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))).andReturn();

            assertThat(result.getResponse().getStatus()).as("%s", endpoint).isEqualTo(503);
            String payload = result.getResponse().getContentAsString();
            assertThat(payload).as("%s carries the family", endpoint)
                    .contains("\"code\":\"ROOT_REPAIR_REQUIRED\"");
            assertThat(payload).as("%s carries the CAUSE", endpoint)
                    .contains("\"reason\":\"ROOT_STATE_UNAVAILABLE\"");
            // Byte-identical to the reason's other producer: a client that keys on the sentence
            // keeps working, and support grep keeps matching one phrase for this cause.
            assertThat(payload).as("%s message is byte-identical", endpoint)
                    .contains("\"message\":\"ROOT_REPAIR_REQUIRED: root access state is unavailable; "
                            + "authorized human repair and audit are required\"");
            assertThat(payload).contains("\"status\":503");
        }
    }

    @Test
    @DisplayName("ROOT_STATE_UNAVAILABLE: an infrastructure fault is not a retryable client error")
    void whenTheReadinessReaderReallyThrows_thenTheClientIsNotToldToRepeatTheGet() throws Exception {
        // The same request, read the way the frontend reads it. `code` is what the client branches
        // on; without it the family falls back to a sentence match and, when that misses too, to
        // `drive.loadError` - a retry on a GET whose answer cannot change until a human repairs the
        // root. Asserted on the wire, because the retry decision is made there and nowhere else.
        when(rootAccessStateReader.read(any(), any())).thenThrow(
                new br.com.fusionlf.ecm.commons.api.exceptions.BaseException(
                        "Root access state is unavailable",
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));

        MvcResult result = mockMvc.perform(get("/internal/folders/tree?depth=1")
                .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY,
                        FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(503);
        String payload = result.getResponse().getContentAsString();
        assertThat(payload).contains("\"code\":\"ROOT_REPAIR_REQUIRED\"");
        assertThat(payload).contains("\"reason\":\"ROOT_STATE_UNAVAILABLE\"");

        // The property this test is named for, asserted where it can actually fail.
        //
        // The previous form was `doesNotContain("ROOT_SOMETHING_NEW")` — a string the backend has
        // never produced and never will. It could not fail, so it asserted nothing; the comment above
        // it claimed a guarantee it never tested.
        //
        // The real question is not "does the payload avoid some invented string" but "is the reason
        // the client reads a name it can ACT on". The frontend branches on `reason`, and a reason
        // outside the closed enum is exactly what makes it fall back to the honest "unknown" key —
        // the one that offers a retry on a deterministic GET. So the assertion is membership in the
        // enum: a reason that escapes `RootRepairRequiredException.Reason` fails here, on the wire,
        // which is the only place the client can observe it.
        //
        // Deliberately NOT re-tested here: which key each of the five reasons maps to, and that the
        // unknown key offers a retry. That is the frontend's table and it lives in
        // `driveErrors.spec.ts`; asserting it twice would buy no coverage and would make the
        // frontend's contract look backend-verified.
        String reason = extractReason(payload);
        assertThat(reason)
                .as("the reason on the wire must be a declared cause, or the client degrades to the "
                        + "unknown key that offers a retry on a GET whose answer cannot change")
                .isNotNull()
                .isIn(declaredReasons());
    }

    private String extractReason(String payload) {
        Matcher matcher = REASON_FIELD.matcher(payload);
        return matcher.find() ? matcher.group(1) : null;
    }

    private List<String> declaredReasons() {
        return Arrays.stream(RootRepairRequiredException.Reason.values())
                .map(Enum::name)
                .toList();
    }

    @Test
    @DisplayName("ROOT_SEED_FAILED: a provisioning that ran and produced no root is named, not guessed")
    void whenTheRootSeederProducesNoRoot_thenRootSeedFailedIsTheNamedCause() {
        // The real path: `FolderServiceImpl.ensureRoot` finds no root, calls the seeder, and looks
        // again. When the second lookup is still empty the cause is ROOT_SEED_FAILED - a fact only
        // that method knows, and the reason this one was never observable from a test that arranged
        // data instead of breaking a component.
        jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ?", FIXTURE_COMPANY);
        jdbcTemplate.update("DELETE FROM documents WHERE company_id = ?", FIXTURE_COMPANY);
        jdbcTemplate.update("DELETE FROM folders WHERE company_id = ? AND id <> ?", FIXTURE_COMPANY, FIXTURE_ROOT);
        jdbcTemplate.update("DELETE FROM folders WHERE id = ?", FIXTURE_ROOT);
        // A seeder that runs and writes nothing: the failure mode a permissions problem produces.
        org.mockito.Mockito.doNothing().when(rootGrantSeeder).seedRoot(any(), any(UUID.class));

        // `ensureRoot` reads the tenant from the request-scoped context, which a direct service call
        // does not have: the filter sets it per HTTP request. Set it here, and clear it after, or the
        // assertion would be about a missing context instead of about the seeding.
        br.com.fusionlf.atlas.ecm.impl.context.CompanyContext.set(
                FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP, List.of("COMPANY_ADMIN"));
        try {
            assertThatThrownBy(() -> folderService.ensureRoot())
                    .isInstanceOfSatisfying(RootRepairRequiredException.class, error -> {
                        assertThat(error.getCode()).isEqualTo("ROOT_REPAIR_REQUIRED");
                        assertThat(error.getReason())
                                .isEqualTo(RootRepairRequiredException.Reason.ROOT_SEED_FAILED);
                        assertThat(error.getHttpStatus().value()).isEqualTo(503);
                        assertThat(error.getMessage()).isEqualTo("ROOT_REPAIR_REQUIRED: root seeder did not "
                                + "create a root; authorized human repair and audit are required");
                    });
        } finally {
            br.com.fusionlf.atlas.ecm.impl.context.CompanyContext.clear();
        }
    }

    /**
     * The projections that consult the root gate BEFORE resolving a node. `children` and
     * `breadcrumb` load the folder by id first, so with a healthy fixture they reach the gate too —
     * they are simply not needed here, and the reason {@code ROOT_MISSING} leaves them out is
     * documented in {@code RootEveryoneLockoutIT}.
     */
    private List<String> gateEndpoints() {
        return List.of(
                "/internal/folders/tree?depth=1",
                "/internal/folders",
                "/internal/folders/" + FIXTURE_ROOT + "/children",
                "/internal/folders/" + FIXTURE_ROOT + "/breadcrumb",
                "/internal/documents/filter");
    }
}
