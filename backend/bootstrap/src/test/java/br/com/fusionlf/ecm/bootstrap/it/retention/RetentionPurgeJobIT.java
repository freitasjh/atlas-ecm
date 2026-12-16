package br.com.fusionlf.ecm.bootstrap.it.retention;

import br.com.fusionlf.ecm.audit.api.exception.RetentionPurgeExecutionException;
import br.com.fusionlf.ecm.audit.api.exception.RetentionPurgeRejectedException;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeRequest;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeRunView;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeService;
import br.com.fusionlf.ecm.audit.impl.repository.AuditEventPurgeRepository;
import br.com.fusionlf.ecm.audit.impl.service.RetentionBatchExecutor;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.TestAuthHelper;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgePort;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RT-001 (C-11 / ADR-001): raw-SQL proof of migration {@code V20261218001} —
 * the three retention tables, their CHECKs, the two guarded SECURITY DEFINER
 * functions and the minimal tripé grants. Full window choreography (a) and
 * client-IP erasure window (g) belong to RT-010; here (g) is kept minimal:
 * exact signatures and privilege surface only.
 *
 * <p>Scenarios (a1) Flyway applied, (a2) CHECKs, (a3) grants, (g-raw)
 * function existence/signature mirror the choreography of
 * {@code AuditAppendOnlyIT} (SET LOCAL ROLE, SQLSTATE asserts, sentinel rows).</p>
 *
 * <p>RT-008 part (e) via MockMvc: the manual double-confirmation HTTP surface
 * (SPEC section 8.1 frozen routes) — request 201 with runId + confirmationHash,
 * second-admin confirm 200 COMPLETED, same-admin 403, wrong hash 422, foreign
 * run 404, no-permission 403, and the legal-hold place/release statuses. The
 * fixture pins zero eligible rows, so the dry counts (and therefore the
 * confirmation hash) are stable between request and confirm.</p>
 *
 * <p>RT-010 (SPEC section 9 frozen (a)-(j), tripé section 5.3): both worlds of
 * the role tripé (superuser-owner by environment accident + simulated
 * separated-roles with owner {@code purge_dba}, incl. the owner-without-DELETE
 * 42501 closed failure), mid-window exception surviving as a FAILED run row,
 * failed-partial re-run convergence, dry-run parity, category order with the
 * B4 dangling window closing on re-run, erase window-only via the landed
 * executor, the shared advisory lock (manual 409 / scheduled skip), the
 * scheduler-global run with zero new audit literals, and the purge half of
 * the CLIENT_IP resume rule (FAILED on DOCUMENTS confirms to 409
 * ALREADY_TERMINAL; the CLIENT_IP mechanical resume belongs to ADR-002).
 * The job is enabled only in this context (TASKS RT-010 step 3); the shared
 * {@code it} profile stays inert. Role/owner mutations are restored in
 * {@code @AfterEach}: the container is shared across the whole suite.</p>
 */
@TestPropertySource(properties = {
        "atlas.retention.enabled=true",
        "atlas.retention.dry-run=false",
        "atlas.retention.poll-interval-ms=3600000"})
class RetentionPurgeJobIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("a1800000-0000-4000-8000-000000000001");
    private static final String PURGE_FN = "purge_audit_event_batch(int,uuid)";
    private static final String ERASE_FN = "erase_audit_client_ip_batch(uuid,uuid[],integer)";

    // Tripé role names frozen by SPEC section 5.3 (created here as superuser,
    // dropped on restore — the migration never creates them).
    private static final String PURGE_DBA = "purge_dba";
    private static final String RETENTION_JOB = "retention_job";
    private static final String APP_ROLE = "atlas_ecm_app";
    // The container superuser/owner is NOT literally "postgres" (the
    // Testcontainers default user differs) — resolved at restore time via
    // current_user so the OWNER hand-back always targets a real role.
    private static final String ORIGINAL_OWNER_PLACEHOLDER = "postgres";

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private RetentionPurgeService purgeService;

    @Autowired
    private RetentionBatchExecutor batchExecutor;

    @Autowired
    private AuditEventPurgeRepository auditGateway;

    @Autowired
    private DocumentPurgePort documentPurgePort;

    @Autowired
    private DataSource dataSource;

    @MockitoSpyBean
    private ContentStorage contentStorage;

    @MockitoSpyBean
    private AuditEventPurgeRepository spiedGateway;

    private final AtomicBoolean failStorageAfterDelete = new AtomicBoolean(false);

    @BeforeEach
    void seedCompany() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY_A, "Retention Fixture Company", "Retention Fixture Company", "90000000000181",
                "retention-fixture-company", "retention-fixture-company@example.invalid");
    }

    @AfterEach
    void restoreTripéAndClearContext() {
        // Shared container: hand function ownership back to postgres and drop
        // the tripé roles (in FK-safe order), whatever the scenario did —
        // a leaked owner/role would mask 42501s in later ITs of the suite.
        try {
            String owner = currentUser();
            jdbcTemplate.execute("ALTER FUNCTION purge_audit_event_batch(int, uuid) OWNER TO " + owner);
            jdbcTemplate.execute("ALTER FUNCTION erase_audit_client_ip_batch(uuid, uuid[], integer) OWNER TO "
                    + owner);
            // REVOKE first: a role owning nothing still blocks DROP while
            // privileges on objects depend on it (2BP01). Each statement is
            // independent — the container is shared, restore must never fail
            // the test that merely ran after the tripé scenario.
            for (String stmt : List.of(
                    "REVOKE ALL ON FUNCTION purge_audit_event_batch(int, uuid) FROM " + APP_ROLE + ", "
                            + RETENTION_JOB,
                    "REVOKE ALL ON FUNCTION erase_audit_client_ip_batch(uuid, uuid[], integer) FROM "
                            + APP_ROLE + ", " + RETENTION_JOB,
                    "REVOKE SELECT, DELETE, UPDATE ON audit_event FROM " + PURGE_DBA,
                    "REVOKE SELECT ON retention_policy, legal_hold FROM " + PURGE_DBA,
                    "DROP ROLE IF EXISTS " + APP_ROLE,
                    "DROP ROLE IF EXISTS " + RETENTION_JOB,
                    "DROP ROLE IF EXISTS " + PURGE_DBA)) {
                try {
                    jdbcTemplate.execute(stmt);
                } catch (RuntimeException ignored) {
                    // role absent / already clean — shared-container hygiene is best-effort
                }
            }
        } finally {
            CompanyContext.clear();
        }
    }

    @Test
    @DisplayName("RT-001 a1: Flyway applied V20261218001 — 3 tables exist empty, 2 functions SECURITY DEFINER with fixed search_path")
    void whenBootRan_thenV20261218001AppliedWithTablesAndGuardedFunctions() {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261218001' AND success",
                Integer.class)).isOne();

        for (String table : List.of("retention_policy", "legal_hold", "retention_purge_run")) {
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM " + table, Integer.class))
                    .as("%s must exist and be empty right after the migration", table)
                    .isZero();
        }

        assertGuardedFunction(PURGE_FN);
        assertGuardedFunction(ERASE_FN);
    }

    @Test
    @DisplayName("RT-001 a2: scope shape, blank reason and zero interval violate CHECK (23514), zero rows persist")
    void whenMalformedRows_thenChecksRejectWith23514AndPersistZeroRows() {
        assertSqlState("23514", () -> jdbcTemplate.update(
                        "INSERT INTO retention_policy (scope, company_id, retention_interval) "
                                + "VALUES ('GLOBAL', ?, INTERVAL '1 year')", COMPANY_A),
                "GLOBAL scope with company_id set must violate the scope-shape CHECK");
        assertSqlState("23514", () -> jdbcTemplate.update(
                        "INSERT INTO retention_policy (scope, retention_interval) "
                                + "VALUES ('GLOBAL', INTERVAL '0')"),
                "retention_interval = 0 must violate the positive-interval CHECK");
        assertSqlState("23514", () -> jdbcTemplate.update(
                        "INSERT INTO legal_hold (company_id, reason, placed_by) "
                                + "VALUES (?, '   ', ?)", COMPANY_A, UUID.randomUUID()),
                "blank legal_hold reason must violate the BTRIM non-blank CHECK");

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM retention_policy", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM legal_hold", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM retention_purge_run", Integer.class)).isZero();
    }

    @Test
    @DisplayName("RT-001 a3: grants — PUBLIC has no EXECUTE, current_user keeps EXECUTE, restricted role direct DELETE on audit_event is 42501")
    void whenInspectingGrants_thenPublicDeniedAndRestrictedDeleteRefused() {
        UUID sentinelId = insertAuditEventSentinel();

        assertThat(hasFunctionPrivilege("PUBLIC", PURGE_FN)).isFalse();
        assertThat(hasFunctionPrivilege("PUBLIC", ERASE_FN)).isFalse();
        assertThat(hasFunctionPrivilege(currentUser(), PURGE_FN)).isTrue();
        assertThat(hasFunctionPrivilege(currentUser(), ERASE_FN)).isTrue();

        assertRestrictedSqlState("42501",
                "DELETE FROM audit_event WHERE event_id = '" + sentinelId + "'",
                "direct DELETE on audit_event as the restricted role must be refused by privilege (42501)");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_id = ?", Integer.class, sentinelId))
                .as("the sentinel row must survive the refused direct DELETE untouched")
                .isOne();
    }

    @Test
    @DisplayName("RT-001 g-raw: erase_audit_client_ip_batch exists with exact signature and EXECUTE only for the caller")
    void whenCheckingEraseFunction_thenExactSignatureAndMinimalGrants() {
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace "
                                + "WHERE n.nspname = 'public' AND p.proname = 'erase_audit_client_ip_batch' "
                                + "AND pg_get_function_identity_arguments(p.oid) = "
                                + "'p_actor_user_id uuid, p_actor_company_user_ids uuid[], p_batch_limit integer'",
                        Integer.class))
                .isOne();
        assertGuardedFunction(ERASE_FN);
        assertThat(hasFunctionPrivilege("PUBLIC", ERASE_FN)).isFalse();
        assertThat(hasFunctionPrivilege(currentUser(), ERASE_FN)).isTrue();
    }

    // ------------------------------------------------------------------
    // RT-008 part (e): manual double-confirmation via MockMvc (SPEC §8.1)
    // ------------------------------------------------------------------

    private static final UUID FOREIGN_COMPANY = UUID.fromString("a1800000-0000-4000-8000-000000000099");

    @Test
    @DisplayName("RT-008 e: request 201 (runId + hash) -> second-admin confirm 200 COMPLETED; REQUESTED + CONFIRMED in audit_event")
    void e_whenSecondAdminConfirms_then201Then200CompletedWithTrail() throws Exception {
        UUID adminA = UUID.randomUUID();
        UUID adminB = UUID.randomUUID();
        String hash = requestPurge(adminA);

        mockMvc.perform(post("/internal/audit/retention/purge-runs/{runId}/confirm", runIdOfLastRequest())
                        .header("Authorization", bearer(adminB, COMPANY_A, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmationHash\":\"" + hash + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.dryRun").value(false))
                .andExpect(jsonPath("$.counts.run_kind").value("PURGE"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM retention_purge_run WHERE run_id = ?", String.class, runIdOfLastRequest()))
                .isEqualTo("COMPLETED");
        assertThat(auditActionCount("RETENTION_PURGE_REQUESTED")).isOne();
        assertThat(auditActionCount("RETENTION_PURGE_CONFIRMED")).isOne();
    }

    @Test
    @DisplayName("RT-008 e: same-admin confirm -> 403 SAME_ADMIN, run REJECTED with RETENTION_PURGE_REJECTED trail, zero DELETE")
    void e_whenSameAdminConfirms_then403Rejected() throws Exception {
        UUID adminA = UUID.randomUUID();
        String hash = requestPurge(adminA);

        mockMvc.perform(post("/internal/audit/retention/purge-runs/{runId}/confirm", runIdOfLastRequest())
                        .header("Authorization", bearer(adminA, COMPANY_A, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmationHash\":\"" + hash + "\"}"))
                .andExpect(status().isForbidden());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM retention_purge_run WHERE run_id = ?", String.class, runIdOfLastRequest()))
                .isEqualTo("REJECTED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT counts->>'rejection_reason' FROM retention_purge_run WHERE run_id = ?",
                String.class, runIdOfLastRequest()))
                .contains("SAME_ADMIN");
        assertThat(auditActionCount("RETENTION_PURGE_REJECTED")).isOne();
        assertThat(auditActionCount("RETENTION_PURGE_CONFIRMED")).isZero();
    }

    @Test
    @DisplayName("RT-008 e: wrong confirmation hash -> 422, run REJECTED, rejected trail, zero DELETE")
    void e_whenHashDiverges_then422Rejected() throws Exception {
        UUID adminA = UUID.randomUUID();
        UUID adminB = UUID.randomUUID();
        requestPurge(adminA);

        mockMvc.perform(post("/internal/audit/retention/purge-runs/{runId}/confirm", runIdOfLastRequest())
                        .header("Authorization", bearer(adminB, COMPANY_A, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmationHash\":\"" + "f".repeat(64) + "\"}"))
                .andExpect(status().isUnprocessableEntity());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM retention_purge_run WHERE run_id = ?", String.class, runIdOfLastRequest()))
                .isEqualTo("REJECTED");
        assertThat(auditActionCount("RETENTION_PURGE_REJECTED")).isOne();
        assertThat(auditActionCount("RETENTION_PURGE_CONFIRMED")).isZero();
    }

    @Test
    @DisplayName("RT-008 e: confirm of a foreign tenant's run -> 404 anti-oracle, run untouched")
    void e_whenForeignAdminConfirms_then404RunUntouched() throws Exception {
        UUID adminA = UUID.randomUUID();
        String hash = requestPurge(adminA);
        UUID foreignAdmin = UUID.randomUUID();

        mockMvc.perform(post("/internal/audit/retention/purge-runs/{runId}/confirm", runIdOfLastRequest())
                        .header("Authorization", bearer(foreignAdmin, FOREIGN_COMPANY, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmationHash\":\"" + hash + "\"}"))
                .andExpect(status().isNotFound());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM retention_purge_run WHERE run_id = ?", String.class, runIdOfLastRequest()))
                .isEqualTo("RUNNING");
        assertThat(auditActionCount("RETENTION_PURGE_REJECTED")).isZero();
    }

    @Test
    @DisplayName("RT-008 e (F12): global=true combined with explicit companyId -> 400 bean validation, no run created")
    void e_whenGlobalWithExplicitCompany_then400() throws Exception {
        UUID adminA = UUID.randomUUID();

        mockMvc.perform(post("/internal/audit/retention/purge-runs")
                        .header("Authorization", bearer(adminA, COMPANY_A, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"global\":true,\"companyId\":\"" + COMPANY_A + "\"}"))
                .andExpect(status().isBadRequest());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM retention_purge_run", Integer.class)).isZero();
    }

    @Test
    @DisplayName("RT-008 e: caller without RETENTION_PURGE -> 403 from the permission gate, no run created")
    void e_whenMemberRequests_then403NoRun() throws Exception {
        mockMvc.perform(post("/internal/audit/retention/purge-runs")
                        .header("Authorization", bearer(UUID.randomUUID(), COMPANY_A, "COMPANY_MEMBER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"global\":false}"))
                .andExpect(status().isForbidden());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM retention_purge_run", Integer.class)).isZero();
    }

    @Test
    @DisplayName("RT-008 e: legal hold place 201 -> release 200 (transition, row stays) -> second release 409; blank reason 400")
    void e_whenPlacingAndReleasingHold_then201Then200Then409() throws Exception {
        UUID adminA = UUID.randomUUID();
        String auth = bearer(adminA, COMPANY_A, "COMPANY_ADMIN");

        mockMvc.perform(post("/internal/audit/legal-holds")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resourceType\":\"DOCUMENT\",\"resourceId\":\"" + UUID.randomUUID()
                                + "\",\"reason\":\"court order 123\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reason").value("court order 123"));
        UUID holdId = jdbcTemplate.queryForObject("SELECT hold_id FROM legal_hold LIMIT 1", UUID.class);
        assertThat(holdId).isNotNull();

        mockMvc.perform(post("/internal/audit/legal-holds/{holdId}/release", holdId)
                        .header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.releasedBy").value(adminA.toString()));

        mockMvc.perform(post("/internal/audit/legal-holds/{holdId}/release", holdId)
                        .header("Authorization", auth))
                .andExpect(status().isConflict());

        // Release is a transition: the row stays, with the trail in both places.
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM legal_hold", Integer.class)).isOne();
        assertThat(auditActionCount("LEGAL_HOLD_PLACED")).isOne();
        assertThat(auditActionCount("LEGAL_HOLD_RELEASED")).isOne();

        mockMvc.perform(post("/internal/audit/legal-holds")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------
    // RT-010 (a): the tripé in both worlds (SPEC section 5.3 frozen)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 a: superuser world — owner=postgres; direct DELETE as postgres hits trigger P0001; function call with trigger ENABLED also P0001")
    void a_whenSuperuserWorld_thenDirectDeleteAndEnabledCallHitTriggerP0001() {
        UUID eligible = insertEligibleAuditEvent("a-superuser-eligible", null);
        UUID live = insertLiveAuditEvent("a-superuser-live", null);

        // World (a): the functions are owned by the Flyway/container user.
        String containerOwner = currentUser();
        assertThat(functionOwner(PURGE_FN)).isEqualTo(containerOwner);
        assertThat(functionOwner(ERASE_FN)).isEqualTo(containerOwner);

        // The superuser bypasses privilege checks, so only the append-only
        // trigger stands between it and the rows: P0001, never 42501.
        assertSqlState("P0001",
                () -> jdbcTemplate.update("DELETE FROM audit_event WHERE event_id = ?", eligible),
                "direct DELETE as the superuser must be refused by the trigger (P0001)");
        assertSqlState("P0001",
                () -> jdbcTemplate.queryForObject("SELECT purge_audit_event_batch(500, ?)",
                        Long.class, COMPANY_A),
                "the guarded function with the trigger ENABLED must trip the trigger (P0001)");
        assertThat(auditEventExists(eligible)).as("refused DELETE leaves the row").isTrue();
        assertThat(auditEventExists(live)).isTrue();
        assertTriggerEnabled();
    }

    @Test
    @DisplayName("RT-010 a: separated-roles world — purge_dba owns the functions; atlas_ecm_app/retention_job call via EXECUTE inside the window; direct DELETE=42501; owner-without-DELETE call=42501 closed")
    void a_whenSeparatedRolesWorld_thenTripéChoreographyHoldsAndOwnerWithoutDeleteFailsClosed() {
        UUID eligible = insertEligibleAuditEvent("a-tripe-eligible", null);
        UUID live = insertLiveAuditEvent("a-tripe-live", null);
        provisionTripéAsPurgeDbaOwner();

        assertThat(functionOwner(PURGE_FN)).isEqualTo(PURGE_DBA);
        assertThat(functionOwner(ERASE_FN)).isEqualTo(PURGE_DBA);

        // Nominal caller retention_job and real caller atlas_ecm_app both hold
        // EXECUTE but no DELETE on audit_event: direct DELETE is 42501 (the
        // privilege layer refuses before any row is scanned).
        assertRestrictedSqlState("42501",
                "DELETE FROM audit_event WHERE event_id = '" + eligible + "'",
                "direct DELETE as audit_event_writer must be 42501");
        assertRoleSqlStateInWindow("42501", RETENTION_JOB,
                "DELETE FROM audit_event WHERE event_id = '" + eligible + "'",
                "direct DELETE as retention_job must be 42501 (EXECUTE is not DELETE)");
        assertRoleSqlStateInWindow("42501", APP_ROLE,
                "DELETE FROM audit_event WHERE event_id = '" + eligible + "'",
                "direct DELETE as atlas_ecm_app must be 42501");

        // Inside the window (trigger DISABLED by the table owner's tx) both
        // callers purge through the SECURITY DEFINER function — executing as
        // purge_dba, which carries the DELETE grant. Proof of model (a):
        // the real app caller never holds DELETE on audit_event.
        long byJob = purgeAsRoleInWindow(RETENTION_JOB, eligible);
        assertThat(byJob).as("retention_job call inside the window deletes the eligible row").isOne();
        assertThat(auditEventExists(eligible)).isFalse();
        assertThat(auditEventExists(live)).as("the live row is never eligible").isTrue();

        UUID eligible2 = insertEligibleAuditEvent("a-tripe-eligible-2", null);
        long byApp = purgeAsRoleInWindow(APP_ROLE, eligible2);
        assertThat(byApp).as("atlas_ecm_app call inside the window deletes the eligible row").isOne();
        assertThat(auditEventExists(eligible2)).isFalse();
        assertThat(auditEventExists(live)).isTrue();

        // CREATE on public schema is denied to the job/app roles (SPEC 5.3).
        assertThat(hasSchemaCreate(RETENTION_JOB)).isFalse();
        assertThat(hasSchemaCreate(APP_ROLE)).isFalse();

        // Closed failure mode: function owner WITHOUT the DELETE grant =>
        // the call fails 42501 from inside the body; zero rows deleted.
        UUID eligible3 = insertEligibleAuditEvent("a-tripe-eligible-3", null);
        jdbcTemplate.execute("ALTER FUNCTION purge_audit_event_batch(int, uuid) OWNER TO " + APP_ROLE);
        assertRoleSqlStateInWindow("42501", APP_ROLE,
                "SELECT purge_audit_event_batch(500, '" + COMPANY_A + "')::text",
                "owner without DELETE grant must fail 42501 from inside the function");
        assertThat(auditEventExists(eligible3))
                .as("closed failure deletes nothing").isTrue();
        jdbcTemplate.execute("ALTER FUNCTION purge_audit_event_batch(int, uuid) OWNER TO " + PURGE_DBA);
        assertTriggerEnabled();
    }

    // ------------------------------------------------------------------
    // RT-010 (b): mid-window exception — rollback + FAILED run survives
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 b: gateway throws inside the audit window -> rollback restores rows AND trigger ENABLED; run survives FAILED/AUDIT_EVENT")
    void b_whenGatewayThrowsMidWindow_thenRollbackRestoresRowsAndTriggerAndRunStaysFailed() {
        UUID eligible = insertEligibleAuditEvent("b-eligible", null);
        UUID live = insertLiveAuditEvent("b-live", null);
        UUID requester = UUID.randomUUID();
        UUID confirmer = UUID.randomUUID();
        UUID runId = requestTenantPurge(requester);
        String hash = runHash(runId);

        doAnswer(invocation -> {
                    throw new IllegalStateException("injected mid-window gateway failure");
                })
                .when(spiedGateway).purgeAuditEventBatch(anyInt(), any());

        assertThatThrownBy(() -> confirmAs(confirmer, runId, hash))
                .isInstanceOf(RetentionPurgeExecutionException.class);

        assertThat(auditEventExists(eligible))
                .as("window rollback restores the eligible row").isTrue();
        assertThat(auditEventExists(live)).isTrue();
        assertTriggerEnabled();

        assertThat(runStatus(runId)).isEqualTo("FAILED");
        assertThat(countJsonText(runId, "failed_step")).isEqualTo("AUDIT_EVENT");
        assertThat(countJsonLong(runId, "audit_events_deleted")).isZero();
    }

    // ------------------------------------------------------------------
    // RT-010 (c): failed partial re-run converges (idempotent)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 c: failure at the documents step, then a fresh run converges to the exact eligible state (no double-delete, nothing beyond eligible)")
    void c_whenFailedRunIsRerun_thenConvergesExactly() {
        seedDocumentFixture("c-hash", true);
        UUID eligibleDoc = onlyDocumentId();
        UUID eligibleAudit = insertEligibleAuditEvent("c-audit-eligible", null);
        UUID liveAudit = insertLiveAuditEvent("c-audit-live", null);
        UUID aclEvent = seedAclPairOnly();
        UUID runId = requestTenantPurge(UUID.randomUUID());
        String hash = runHash(runId);

        // 1st attempt: binary deleted on disk, then the storage throws BEFORE
        // the tx commits — the batch rolls back (rows intact, blob dangling).
        armStorageFailureAfterDelete();
        assertThatThrownBy(() -> confirmAs(UUID.randomUUID(), runId, hash))
                .isInstanceOf(RetentionPurgeExecutionException.class);
        assertThat(runStatus(runId)).isEqualTo("FAILED");
        assertThat(countJsonText(runId, "failed_step")).isEqualTo("DOCUMENTS");
        assertThat(documentExists(eligibleDoc))
                .as("documents batch rollback restores the document rows").isTrue();
        assertThat(auditEventExists(eligibleAudit))
                .as("audit step never ran: eligible audit row intact").isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE event_id = ?", Integer.class, aclEvent))
                .as("acl step never ran").isOne();

        // 2nd run (fresh manual run, corrected environment): converges exactly.
        disarmStorageFailure();
        UUID rerunId = requestTenantPurge(UUID.randomUUID());
        RetentionPurgeRunView view = confirmAs(UUID.randomUUID(), rerunId, runHash(rerunId));

        assertThat(view.status().name()).isEqualTo("COMPLETED");
        assertThat(documentExists(eligibleDoc)).isFalse();
        assertThat(auditEventExists(eligibleAudit)).isFalse();
        assertThat(auditEventExists(liveAudit))
                .as("nothing beyond eligible was deleted").isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE event_id = ?", Integer.class, aclEvent))
                .isZero();
        assertThat(countJsonLong(rerunId, "dangling_pending")).isZero();
        assertThat(blobExistsForHash("c-hash")).isFalse();

        // 3rd run: idempotent no-op — same final state, zero counts.
        UUID thirdId = requestTenantPurge(UUID.randomUUID());
        RetentionPurgeRunView third = confirmAs(UUID.randomUUID(), thirdId, runHash(thirdId));
        assertThat(third.status().name()).isEqualTo("COMPLETED");
        assertThat(countJsonLong(thirdId, "documents_deleted")).isZero();
        assertThat(countJsonLong(thirdId, "audit_events_deleted")).isZero();
        assertThat(auditEventExists(liveAudit)).isTrue();
    }

    // ------------------------------------------------------------------
    // RT-010 (d): dry-run parity — zero DELETE, counts == eligible mirrors
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 d: dry-run mirror counts equal the eligible counts of the three ports/gateway and delete nothing (rows + blob intact)")
    void d_whenDryRun_thenCountsMirrorEligibilityAndNothingIsDeleted() {
        seedDocumentFixture("d-hash", true);
        UUID doc = onlyDocumentId();
        UUID eligibleAudit = insertEligibleAuditEvent("d-audit-eligible", null);
        UUID liveAudit = insertLiveAuditEvent("d-audit-live", null);
        UUID aclEvent = seedAclPairOnly();

        OffsetDateTime now = OffsetDateTime.now();
        long documentsMirror = documentPurgePort.countPurgable(now, COMPANY_A);
        long auditMirror = auditGateway.countEligibleAuditEvents(now, COMPANY_A);

        long documentsBefore = countRows("documents");
        long versionsBefore = countRows("document_versions");
        long contentsBefore = countRows("contents");
        long auditBefore = countRows("audit_event");
        long aclBefore = countRows("acl_audit_event");
        assertThat(blobExistsForHash("d-hash")).isTrue();

        UUID runId = requestTenantPurge(UUID.randomUUID());
        // requestManualPurge computes the dry snapshot inside the run row.
        assertThat(countJsonLong(runId, "documents_deleted"))
                .as("dry snapshot carries the documents mirror").isEqualTo(documentsMirror);
        assertThat(countJsonLong(runId, "audit_events_deleted"))
                .as("dry snapshot carries the audit mirror").isEqualTo(auditMirror);
        assertThat(documentsMirror).isOne();
        assertThat(auditMirror).isOne();
        assertThat(countJsonLong(runId, "acl_audit_events_deleted")).isOne();

        assertThat(countRows("documents")).isEqualTo(documentsBefore);
        assertThat(countRows("document_versions")).isEqualTo(versionsBefore);
        assertThat(countRows("contents")).isEqualTo(contentsBefore);
        // audit_event grows by exactly the RETENTION_PURGE_REQUESTED literal
        // the request writes (the run-row trail, outside any window) — the
        // dry-run itself deletes nothing.
        assertThat(countRows("audit_event"))
                .as("only the REQUESTED literal was added; zero DELETE")
                .isEqualTo(auditBefore + 1);
        assertThat(auditActionCount("RETENTION_PURGE_REQUESTED")).isOne();
        assertThat(countRows("acl_audit_event")).isEqualTo(aclBefore);
        assertThat(documentExists(doc)).isTrue();
        assertThat(auditEventExists(eligibleAudit)).isTrue();
        assertThat(auditEventExists(liveAudit)).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE event_id = ?", Integer.class, aclEvent))
                .isOne();
        assertThat(blobExistsForHash("d-hash"))
                .as("dry-run deletes no binary").isTrue();
        assertThat(runStatus(runId)).isEqualTo("RUNNING");
    }

    // ------------------------------------------------------------------
    // RT-010 (f): category order + B4 dangling closes on re-run
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 f: binaries(documents)->acl->audit order asserted by final state; pos-binary failure records dangling_pending>0 FAILED/DOCUMENTS, resume closes it to 0 and the blob is gone")
    void f_whenCategoryOrderAndB4Failure_thenDanglingClosesOnResume() {
        seedDocumentFixture("f-hash", true);
        UUID doc = onlyDocumentId();
        UUID eligibleAudit = insertEligibleAuditEvent("f-audit-eligible", null);
        UUID aclEvent = seedAclPairOnly();
        assertThat(blobExistsForHash("f-hash")).isTrue();

        UUID runId = requestTenantPurge(UUID.randomUUID());
        armStorageFailureAfterDelete();
        assertThatThrownBy(() -> confirmAs(UUID.randomUUID(), runId, runHash(runId)))
                .isInstanceOf(RetentionPurgeExecutionException.class);

        assertThat(runStatus(runId)).isEqualTo("FAILED");
        assertThat(countJsonText(runId, "failed_step")).isEqualTo("DOCUMENTS");
        assertThat(countJsonLong(runId, "dangling_pending"))
                .as("B4: blob deleted, batch tx rolled back -> dangling recorded (SPEC 5.4)")
                .isPositive();
        assertThat(documentExists(doc)).as("rollback restored the document").isTrue();
        assertThat(blobExistsForHash("f-hash"))
                .as("the binary delete is outside the tx and did happen (the B4 window)")
                .isFalse();
        assertThat(auditEventExists(eligibleAudit))
                .as("audit ran after documents in the frozen order: untouched by the failure")
                .isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE event_id = ?", Integer.class, aclEvent))
                .as("acl ran after documents: untouched").isOne();

        disarmStorageFailure();
        UUID rerunId = requestTenantPurge(UUID.randomUUID());
        RetentionPurgeRunView view = confirmAs(UUID.randomUUID(), rerunId, runHash(rerunId));

        assertThat(view.status().name()).isEqualTo("COMPLETED");
        assertThat(countJsonLong(rerunId, "binaries_deleted"))
                .as("blob was already gone: re-converged by deleteIfExists, not double-counted")
                .isZero();
        assertThat(countJsonLong(rerunId, "dangling_pending")).isZero();
        assertThat(documentExists(doc)).isFalse();
        assertThat(blobExistsForHash("f-hash")).isFalse();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE event_id = ?", Integer.class, aclEvent))
                .as("acl purged after documents converged").isZero();
        assertThat(auditEventExists(eligibleAudit))
                .as("audit purged last").isFalse();
    }

    // ------------------------------------------------------------------
    // RT-010 (g): erase window-only via the landed executor
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 g: eraseAuditIpWindow nulls only the subject actor's client_ip inside the window; outside the window the function trips P0001")
    void g_whenErasingViaExecutor_thenOnlySubjectRowsNulledInsideWindow() {
        UUID subjectUser = UUID.randomUUID();
        UUID subjectMembership = UUID.randomUUID();
        UUID bystanderUser = UUID.randomUUID();
        UUID subjectRow = insertAuditEventWithIp("g-subject", subjectUser, subjectMembership, "203.0.113.7");
        UUID bystanderRow = insertAuditEventWithIp("g-bystander", bystanderUser, UUID.randomUUID(), "198.51.100.9");
        UUID noIpRow = insertAuditEventWithIp("g-noip", bystanderUser, UUID.randomUUID(), null);

        // Outside the window the trigger is ENABLED: the function trips P0001
        // before nulling anything.
        assertSqlState("P0001", () -> auditGateway.eraseAuditClientIpBatch(
                        subjectUser, new UUID[]{subjectMembership}, 500),
                "erase outside the window must be refused by the trigger");
        assertThat(clientIpOf(subjectRow)).as("nothing nulled outside the window").isNotNull();

        long erased = batchExecutor.eraseAuditIpWindow(subjectUser, new UUID[]{subjectMembership});

        assertThat(erased).as("only the subject actor's row is nulled").isOne();
        assertThat(clientIpOf(subjectRow)).isNull();
        assertThat(clientIpOf(bystanderRow)).as("the other actor keeps its IP").isNotNull();
        assertThat(clientIpOf(noIpRow)).isNull();
        assertThat(countRows("audit_event")).as("erasure nulls, never deletes").isEqualTo(3);
        assertTriggerEnabled();
    }

    // ------------------------------------------------------------------
    // RT-010 (h): the shared advisory lock
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 h: lock held on a dedicated connection -> manual confirm 409 RUN_IN_PROGRESS (run stays RUNNING), scheduled run skips without creating a run row")
    void h_whenLockHeld_thenManualConflictsAndSchedulerSkips() throws Exception {
        UUID runId = requestTenantPurge(UUID.randomUUID());
        String hash = runHash(runId);
        long runsBefore = countRows("retention_purge_run");

        try (Connection lockConnection = dataSource.getConnection();
             PreparedStatement lockStatement = lockConnection.prepareStatement(
                     "SELECT pg_advisory_lock(hashtext('atlas.retention.purge'))")) {
            lockStatement.execute();
            // Test-hygiene (exposed by LgpdErasureIT): connection.close() only returns the
            // session to the pool; a session-level advisory lock would survive into the next
            // IT and make every erasure confirm answer a false 409. Release it explicitly
            // on THIS connection before the try-with-resources returns it to the pool.
            try {

            assertThatThrownBy(() -> confirmAs(UUID.randomUUID(), runId, hash))
                    .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, refusal ->
                            assertThat(refusal.getReason())
                                    .isEqualTo(RetentionPurgeRejectedException.Reason.RUN_IN_PROGRESS));
            assertThat(runStatus(runId))
                    .as("the manual run stays RUNNING-dry under contention (no REJECTED, no FAILED)")
                    .isEqualTo("RUNNING");

            assertThatNoException().isThrownBy(() -> purgeService.runScheduledOnce());
            assertThat(countRows("retention_purge_run"))
                    .as("the scheduler skipped before creating any run row")
                    .isEqualTo(runsBefore);
            } finally {
                try (PreparedStatement unlock = lockConnection.prepareStatement(
                        "SELECT pg_advisory_unlock(hashtext('atlas.retention.purge'))")) {
                    unlock.executeQuery();
                }
            }
        }

        // Once released, the very same confirm proceeds (lock is not sticky).
        RetentionPurgeRunView view = confirmAs(UUID.randomUUID(), runId, hash);
        assertThat(view.status().name()).isEqualTo("COMPLETED");
    }

    // ------------------------------------------------------------------
    // RT-010 (i): scheduler-global run emits zero new audit_event literals
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 i: scheduled global run completes (company NULL) and writes zero new audit_event literals — the run row is the trail")
    void i_whenScheduledGlobalRuns_thenNoNewAuditLiterals() {
        UUID eligible = insertEligibleAuditEvent("i-eligible", null);
        long auditBefore = countRows("audit_event");
        long requestsBefore = auditActionCount("RETENTION_PURGE_REQUESTED");

        purgeService.runScheduledOnce();

        assertThat(purgeRunCountWhere("company_id IS NULL AND status = 'COMPLETED'"))
                .as("one global COMPLETED run").isOne();
        assertThat(countRows("audit_event"))
                .as("the only delta is the eligible row purged by the run itself")
                .isEqualTo(auditBefore - 1);
        assertThat(auditActionCount("RETENTION_PURGE_REQUESTED")).isEqualTo(requestsBefore);
        assertThat(auditActionCount("RETENTION_PURGE_CONFIRMED")).isZero();
        assertThat(auditActionCount("RETENTION_PURGE_REJECTED")).isZero();
        assertThat(auditEventExists(eligible)).isFalse();
    }

    // ------------------------------------------------------------------
    // RT-010 (j): purge half of the resume rule
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 j: FAILED on DOCUMENTS confirmed -> 409 ALREADY_TERMINAL (only CLIENT_IP resumes; mechanical CLIENT_IP proof belongs to ADR-002)")
    void j_whenFailedDocumentsRunConfirms_then409AlreadyTerminal() {
        seedDocumentFixture("j-hash", true);
        UUID runId = requestTenantPurge(UUID.randomUUID());
        String hash = runHash(runId);

        armStorageFailureAfterDelete();
        assertThatThrownBy(() -> confirmAs(UUID.randomUUID(), runId, hash))
                .isInstanceOf(RetentionPurgeExecutionException.class);
        assertThat(runStatus(runId)).isEqualTo("FAILED");
        assertThat(countJsonText(runId, "failed_step")).isEqualTo("DOCUMENTS");

        disarmStorageFailure();
        assertThatThrownBy(() -> confirmAs(UUID.randomUUID(), runId, hash))
                .isInstanceOfSatisfying(RetentionPurgeRejectedException.class, refusal ->
                        assertThat(refusal.getReason())
                                .isEqualTo(RetentionPurgeRejectedException.Reason.ALREADY_TERMINAL));
        assertThat(runStatus(runId))
                .as("the refused resume does not mutate the FAILED run").isEqualTo("FAILED");
    }

    // ------------------------------------------------------------------
    // RT-010 fixtures/helpers (service-level, no HTTP)
    // ------------------------------------------------------------------

    private void actAs(UUID userId, UUID companyId) {
        CompanyContext.set(companyId, userId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
    }

    private UUID requestTenantPurge(UUID requesterId) {
        actAs(requesterId, COMPANY_A);
        return purgeService.requestManualPurge(RetentionPurgeRequest.tenant());
    }

    private RetentionPurgeRunView confirmAs(UUID confirmerId, UUID runId, String hash) {
        actAs(confirmerId, COMPANY_A);
        return purgeService.confirmManualPurge(runId, hash);
    }

    private String runHash(UUID runId) {
        return jdbcTemplate.queryForObject(
                "SELECT confirmation_hash FROM retention_purge_run WHERE run_id = ?",
                String.class, runId);
    }

    private String runStatus(UUID runId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM retention_purge_run WHERE run_id = ?", String.class, runId);
    }

    private long countJsonLong(UUID runId, String key) {
        Long value = jdbcTemplate.queryForObject(
                "SELECT (counts->>?)::bigint FROM retention_purge_run WHERE run_id = ?",
                Long.class, key, runId);
        return value == null ? 0L : value;
    }

    private String countJsonText(UUID runId, String key) {
        return jdbcTemplate.queryForObject(
                "SELECT counts->>? FROM retention_purge_run WHERE run_id = ?", String.class, key, runId);
    }

    private long countRows(String table) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0L : count.longValue();
    }

    private long purgeRunCountWhere(String where) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM retention_purge_run WHERE " + where, Integer.class);
        return count == null ? 0L : count.longValue();
    }

    private boolean auditEventExists(UUID eventId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_id = ?", Integer.class, eventId) > 0;
    }

    private boolean documentExists(UUID documentId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE id = ?", Integer.class, documentId) > 0;
    }

    private UUID onlyDocumentId() {
        return jdbcTemplate.queryForObject("SELECT id FROM documents", UUID.class);
    }

    private void assertTriggerEnabled() {
        Boolean enabled = jdbcTemplate.queryForObject(
                "SELECT t.tgenabled = 'O' FROM pg_trigger t "
                        + "JOIN pg_class c ON c.oid = t.tgrelid "
                        + "WHERE c.relname = 'audit_event' AND t.tgname = 'trg_audit_event_append_only'",
                Boolean.class);
        assertThat(enabled).as("append-only trigger must be ENABLED").isTrue();
    }

    private String functionOwner(String signature) {
        Integer owner = jdbcTemplate.queryForObject(
                "SELECT p.proowner FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace "
                        + "WHERE n.nspname = 'public' AND p.oid = ?::regprocedure",
                Integer.class, signature);
        return jdbcTemplate.queryForObject("SELECT rolname FROM pg_roles WHERE oid = ?", String.class, owner);
    }

    private boolean hasSchemaCreate(String role) {
        Boolean granted = jdbcTemplate.queryForObject(
                "SELECT has_schema_privilege(?, 'public', 'CREATE')", Boolean.class, role);
        return Boolean.TRUE.equals(granted);
    }

    /**
     * Tripé provisioning (SPEC section 5.3 IT choreography): all three roles
     * exist as NOLOGIN; only {@code purge_dba} carries DELETE/UPDATE on the
     * trail and owns both guarded functions; the callers hold nothing but
     * EXECUTE (granted here because ALTER FUNCTION OWNER resets the ACL to
     * the owner, dropping the migration-time grants).
     */
    private void provisionTripéAsPurgeDbaOwner() {
        jdbcTemplate.execute("CREATE ROLE " + PURGE_DBA + " NOLOGIN");
        jdbcTemplate.execute("CREATE ROLE " + RETENTION_JOB + " NOLOGIN");
        jdbcTemplate.execute("CREATE ROLE " + APP_ROLE + " NOLOGIN");
        // SELECT is required too: the function's first statement reads the
        // trail (statement 1 materializes ids). DELETE/UPDATE alone would
        // fail 42501 on the read — the owner must carry all three.
        jdbcTemplate.execute("GRANT SELECT, DELETE, UPDATE ON audit_event TO " + PURGE_DBA);
        jdbcTemplate.execute("GRANT SELECT ON retention_policy, legal_hold TO " + PURGE_DBA);
        jdbcTemplate.execute("GRANT USAGE ON SCHEMA public TO " + PURGE_DBA + ", "
                + RETENTION_JOB + ", " + APP_ROLE);
        jdbcTemplate.execute("ALTER FUNCTION purge_audit_event_batch(int, uuid) OWNER TO " + PURGE_DBA);
        jdbcTemplate.execute("ALTER FUNCTION erase_audit_client_ip_batch(uuid, uuid[], integer) OWNER TO "
                + PURGE_DBA);
        jdbcTemplate.execute("GRANT EXECUTE ON FUNCTION purge_audit_event_batch(int, uuid) TO "
                + RETENTION_JOB + ", " + APP_ROLE);
        jdbcTemplate.execute("GRANT EXECUTE ON FUNCTION erase_audit_client_ip_batch(uuid, uuid[], integer) TO "
                + RETENTION_JOB + ", " + APP_ROLE);
    }

    /**
     * Runs {@code sql} inside a tx where the append-only trigger is DISABLED
     * (the window) and the session acts as {@code role} (SET LOCAL ROLE,
     * never SET ROLE). Trigger DISABLE needs table ownership: done as the
     * superuser before the role switch, in the same tx.
     */
    private void assertRoleSqlStateInWindow(String expectedState, String role, String sql, String because) {
        assertSqlState(expectedState, () -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbcTemplate.execute("ALTER TABLE audit_event DISABLE TRIGGER trg_audit_event_append_only");
            jdbcTemplate.execute("SET LOCAL ROLE " + role);
            jdbcTemplate.execute(sql);
        }), because);
    }

    /**
     * Purges through the guarded function as {@code role} inside the window
     * and returns the function result. The trigger is re-enabled in the same
     * tx before commit.
     */
    private long purgeAsRoleInWindow(String role, UUID expectDeletedId) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            jdbcTemplate.execute("ALTER TABLE audit_event DISABLE TRIGGER trg_audit_event_append_only");
            jdbcTemplate.execute("SET LOCAL ROLE " + role);
            Long deleted = jdbcTemplate.queryForObject(
                    "SELECT purge_audit_event_batch(500, ?)", Long.class, COMPANY_A);
            jdbcTemplate.execute("RESET ROLE");
            jdbcTemplate.execute("ALTER TABLE audit_event ENABLE TRIGGER trg_audit_event_append_only");
            return deleted == null ? 0L : deleted;
        });
    }

    /**
     * Eligible-at-floor audit row: occurred 8y ago, retention_until =
     * occurred + 7y (1y in the past) — the retention CHECK holds by SQL
     * construction. With {@code clientIp} non-null the row also serves (g).
     */
    private UUID insertEligibleAuditEvent(String idempotencyKey, String clientIp) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO audit_event (event_id, company_id, action, resource_type, outcome, "
                        + "occurred_at, retention_until, correlation_id, idempotency_key, "
                        + "request_fingerprint, payload_hash, details, client_ip) "
                        + "VALUES (?, ?, 'DOCUMENT_UPLOADED', 'DOCUMENT', 'SUCCESS', "
                        + "now() - INTERVAL '8 years', (now() - INTERVAL '8 years') + INTERVAL '7 years', "
                        + "?, ?, ?, ?, '{}'::jsonb, ?::inet) RETURNING event_id",
                UUID.class, UUID.randomUUID(), COMPANY_A, UUID.randomUUID(),
                idempotencyKey, "a".repeat(64), "b".repeat(64), clientIp);
    }

    /** Live audit row (occurred now, retention_until +7y): never eligible. */
    private UUID insertLiveAuditEvent(String idempotencyKey, String clientIp) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO audit_event (event_id, company_id, action, resource_type, outcome, "
                        + "occurred_at, retention_until, correlation_id, idempotency_key, "
                        + "request_fingerprint, payload_hash, details, client_ip) "
                        + "VALUES (?, ?, 'DOCUMENT_UPLOADED', 'DOCUMENT', 'SUCCESS', "
                        + "now(), now() + INTERVAL '7 years', ?, ?, ?, ?, '{}'::jsonb, ?::inet) "
                        + "RETURNING event_id",
                UUID.class, UUID.randomUUID(), COMPANY_A, UUID.randomUUID(),
                idempotencyKey, "a".repeat(64), "b".repeat(64), clientIp);
    }

    private UUID insertAuditEventWithIp(String idempotencyKey, UUID actorUserId,
                                        UUID actorCompanyUserId, String clientIp) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO audit_event (event_id, company_id, actor_user_id, actor_company_user_id, "
                        + "action, resource_type, outcome, occurred_at, retention_until, correlation_id, "
                        + "idempotency_key, request_fingerprint, payload_hash, details, client_ip) "
                        + "VALUES (?, ?, ?, ?, 'DOCUMENT_UPLOADED', 'DOCUMENT', 'SUCCESS', "
                        + "now(), now() + INTERVAL '7 years', ?, ?, ?, ?, '{}'::jsonb, ?::inet) "
                        + "RETURNING event_id",
                UUID.class, UUID.randomUUID(), COMPANY_A, actorUserId, actorCompanyUserId,
                UUID.randomUUID(), idempotencyKey, "a".repeat(64), "b".repeat(64), clientIp);
    }

    private String clientIpOf(UUID eventId) {
        return jdbcTemplate.queryForObject(
                "SELECT client_ip::text FROM audit_event WHERE event_id = ?", String.class, eventId);
    }

    /**
     * Seeds one soft-deleted (40 days ago, past the 30d trash default) document
     * on {@code syntheticHash} over the real folders tree, with a real blob
     * file at the contents key layout — mirrors {@code RetentionPolicyIT}.
     */
    private void seedDocumentFixture(String syntheticHash, boolean deleted) {
        // 64-char lowercase hex (contents CHECK): pad the synthetic label's
        // hex tail — e.g. "c-hash" -> c + "0hash0hash..." must stay hex.
        String hash = hexSeed(syntheticHash);
        String contentsKey = COMPANY_A + "/" + hash.substring(0, 2) + "/" + hash;
        try {
            java.nio.file.Path blob = java.nio.file.Paths.get(
                    System.getProperty("java.io.tmpdir"), "atlas-storage",
                    COMPANY_A.toString(), hash.substring(0, 2), hash);
            java.nio.file.Files.createDirectories(blob.getParent());
            java.nio.file.Files.write(blob, ("bytes-" + hash).getBytes());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("cannot seed blob fixture", e);
        }
        jdbcTemplate.update("INSERT INTO contents (company_id, content_hash, size_bytes, mime_type, "
                        + "storage_key, ref_count) VALUES (?, ?, 6, 'text/plain', ?, 0) "
                        + "ON CONFLICT (company_id, content_hash) DO NOTHING",
                COMPANY_A, hash, contentsKey);
        UUID rootId = UUID.randomUUID();
        UUID folderId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, "
                        + "depth, inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Root', ?, 0, FALSE)",
                rootId, COMPANY_A, "/" + rootId + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, "
                        + "depth, inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'RT010 folder', ?, 1, FALSE)",
                folderId, COMPANY_A, rootId, "/" + rootId + "/" + folderId + "/");
        UUID docId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO documents (id, company_id, document_type_id, title, status, "
                        + "parent_folder_id, deleted_at, inherit_permissions) VALUES (?, ?, NULL, ?, 'DRAFT', ?, "
                        + (deleted ? "NOW() - INTERVAL '40 days'" : "NULL") + ", FALSE)",
                docId, COMPANY_A, "RT010 doc " + syntheticHash, folderId);
        UUID versionId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO document_versions (id, document_id, version_number, content_hash, "
                        + "size_bytes, mime_type, storage_key, metadata_json, version_kind) "
                        + "VALUES (?, ?, 1, ?, 6, 'text/plain', ?, '{}'::jsonb, 'MINOR')",
                versionId, docId, hash, contentsKey);
        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?", versionId, docId);
        documentFixtureHash = hash;
    }

    private String documentFixtureHash;

    private boolean blobExistsForHash(String syntheticHash) {
        String hash = hexSeed(syntheticHash);
        return contentStorage.exists(COMPANY_A, COMPANY_A + "/" + hash.substring(0, 2) + "/" + hash);
    }

    /** First hex char of the label + zero-padded hex repetition to 64 chars. */
    private static String hexSeed(String syntheticHash) {
        char head = Character.isDigit(syntheticHash.charAt(0)) || (syntheticHash.charAt(0) >= 'a'
                && syntheticHash.charAt(0) <= 'f') ? syntheticHash.charAt(0) : 'a';
        StringBuilder out = new StringBuilder(64).append(head);
        while (out.length() < 64) {
            out.append('0');
        }
        return out.toString();
    }

    /** One expired ACL operation+event pair (8y ago, retention_until +7y). */
    private UUID seedAclPairOnly() {
        UUID operationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO acl_audit_operation "
                        + "(operation_id, company_id, actor_company_user_id, resource_type, resource_id, "
                        + "action, outcome, occurred_at, correlation_id, payload_hash, idempotency_key, "
                        + "request_fingerprint, retention_until) "
                        + "VALUES (?, ?, ?, 'FOLDER', ?, 'GRANT_REPLACE', 'SUCCESS', "
                        + "now() - INTERVAL '8 years', ?, ?, ?, ?, "
                        + "(now() - INTERVAL '8 years') + INTERVAL '7 years')",
                operationId, COMPANY_A, UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), "a".repeat(64), "rt010-acl-" + operationId, "b".repeat(64));
        jdbcTemplate.update("INSERT INTO acl_audit_event "
                        + "(event_id, operation_id, company_id, event_action, subject_type, subject_id, "
                        + "previous_level, new_level, outcome, occurred_at, subject_metadata, retention_until) "
                        + "VALUES (?, ?, ?, 'GRANT_ADDED', 'COMPANY_USER', ?, NULL, 1, 'SUCCESS', "
                        + "now() - INTERVAL '8 years', '{}'::jsonb, "
                        + "(now() - INTERVAL '8 years') + INTERVAL '7 years')",
                eventId, operationId, COMPANY_A, UUID.randomUUID());
        return eventId;
    }

    /**
     * B4 injection: the spy deletes the real blob first (the delete is outside
     * any tx by nature) and then throws, so the documents batch tx rolls back
     * with the blob already gone — exactly the SPEC section 5.4 window.
     */
    private void armStorageFailureAfterDelete() {
        failStorageAfterDelete.set(true);
        // Delete for real first (the B4 window: blob gone, tx still open),
        // then throw so the surrounding batch tx rolls back.
        doAnswer(invocation -> {
                    UUID companyId = invocation.getArgument(0);
                    String key = invocation.getArgument(1);
                    deleteBlobForReal(companyId, key);
                    if (failStorageAfterDelete.get()) {
                        throw new IllegalStateException("injected failure after binary delete (B4 window)");
                    }
                    return null;
                })
                .when(contentStorage).delete(any(), any());
    }

    private void deleteBlobForReal(UUID companyId, String storageKey) {
        try {
            java.nio.file.Path resolved = java.nio.file.Paths.get(
                    System.getProperty("java.io.tmpdir"), "atlas-storage");
            String normalized = storageKey.startsWith(companyId.toString() + "/")
                    ? storageKey.substring(companyId.toString().length() + 1) : storageKey;
            java.nio.file.Files.deleteIfExists(resolved.resolve(companyId.toString()).resolve(normalized));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("cannot delete blob fixture", e);
        }
    }

    private void disarmStorageFailure() {
        failStorageAfterDelete.set(false);
        doCallRealMethod().when(contentStorage).delete(any(), any());
    }

    private String bearer(UUID userId, UUID companyId, String role) {
        return new TestAuthHelper(tokenIssuer).bearer(userId, companyId, UUID.randomUUID(), role);
    }

    private String requestPurge(UUID requesterUserId) throws Exception {
        MvcResult result = mockMvc.perform(post("/internal/audit/retention/purge-runs")
                        .header("Authorization", bearer(requesterUserId, COMPANY_A, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"global\":false}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.runId").exists())
                .andExpect(jsonPath("$.confirmationHash").exists())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.dryRun").value(true))
                .andReturn();
        String body = result.getResponse().getContentAsString();
        lastRequestBody = body;
        return extract(body, "confirmationHash");
    }

    private static String lastRequestBody;

    private UUID runIdOfLastRequest() {
        return UUID.fromString(extract(lastRequestBody, "runId"));
    }

    private static String extract(String json, String field) {
        String token = "\"" + field + "\":\"";
        int start = json.indexOf(token);
        assertThat(start).as("field %s present in %s", field, json).isGreaterThanOrEqualTo(0);
        int valueStart = start + token.length();
        return json.substring(valueStart, json.indexOf('"', valueStart));
    }

    private int auditActionCount(String action) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE action = ?", Integer.class, action);
    }

    private void assertGuardedFunction(String signature) {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT p.prosecdef FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace "
                        + "WHERE n.nspname = 'public' AND p.oid = ?::regprocedure",
                Boolean.class, signature))
                .as("%s must be SECURITY DEFINER", signature)
                .isTrue();
        String proconfig = jdbcTemplate.queryForObject(
                "SELECT COALESCE(array_to_string(p.proconfig, ','), '') FROM pg_proc p "
                        + "JOIN pg_namespace n ON n.oid = p.pronamespace "
                        + "WHERE n.nspname = 'public' AND p.oid = ?::regprocedure",
                String.class, signature);
        assertThat(proconfig)
                .as("%s must pin search_path=public, pg_temp, got: %s", signature, proconfig)
                .contains("search_path=public, pg_temp");
    }

    private boolean hasFunctionPrivilege(String role, String signature) {
        if ("PUBLIC".equals(role)) {
            // has_function_privilege does not accept PUBLIC in any form (a quoted
            // 'PUBLIC' resolves as a named role and throws; the bare keyword is
            // parsed as a column). The proacl ACL is the ground truth instead:
            // PUBLIC is grantee oid 0, EXECUTE is privilege 'X' — no such entry
            // must exist after the migration's REVOKE FROM PUBLIC.
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM pg_proc p, "
                            + "aclexplode(COALESCE(p.proacl, acldefault('f', p.proowner))) AS acl, "
                            + "pg_namespace n "
                            + "WHERE n.oid = p.pronamespace AND n.nspname = 'public' "
                            + "AND p.oid = ?::regprocedure "
                            + "AND acl.grantee = 0 AND acl.privilege_type = 'EXECUTE'",
                    Integer.class, signature);
            return count != null && count > 0;
        }
        Boolean granted = jdbcTemplate.queryForObject(
                "SELECT has_function_privilege(to_regrole(?), ?::regprocedure, 'EXECUTE')",
                Boolean.class, role, signature);
        return Boolean.TRUE.equals(granted);
    }

    private String currentUser() {
        return jdbcTemplate.queryForObject("SELECT current_user", String.class);
    }

    private UUID insertAuditEventSentinel() {
        UUID eventId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO audit_event "
                        + "(event_id, company_id, action, resource_type, outcome, correlation_id, "
                        + "idempotency_key, request_fingerprint, payload_hash, details) "
                        + "VALUES (?, ?, 'DOCUMENT_UPLOADED', 'DOCUMENT', 'SUCCESS', ?, ?, ?, ?, '{}'::jsonb)",
                eventId, COMPANY_A, UUID.randomUUID(), "key-retention-sentinel",
                "a".repeat(64), "b".repeat(64));
        return eventId;
    }

    private void assertRestrictedSqlState(String expectedState, String sql, String because) {
        assertSqlState(expectedState, () -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbcTemplate.execute("SET LOCAL ROLE audit_event_writer");
            jdbcTemplate.execute(sql);
        }), because);
    }

    private static void assertSqlState(String expectedState, org.assertj.core.api.ThrowableAssert.ThrowingCallable action,
                                       String because) {
        assertThatThrownBy(action)
                .as(because)
                .isInstanceOf(DataAccessException.class)
                .satisfies(error -> {
                    SQLException sqlException = findSqlException(error);
                    assertThat((Object) sqlException)
                            .as("the failure must carry the PostgreSQL SQLSTATE, got: %s", error)
                            .isNotNull();
                    assertThat(sqlException.getSQLState())
                            .as("SQLSTATE must be %s", expectedState)
                            .isEqualTo(expectedState);
                });
    }

    private static SQLException findSqlException(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof SQLException sqlException) {
                return sqlException;
            }
            if (current == current.getCause()) {
                break;
            }
        }
        return null;
    }
}
