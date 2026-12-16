package br.com.fusionlf.ecm.bootstrap.it.retention;

import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditPurgePort;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditPurgeResult;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.service.LegalHoldPlaceCommand;
import br.com.fusionlf.ecm.audit.api.service.LegalHoldService;
import br.com.fusionlf.ecm.audit.api.service.LegalHoldView;
import br.com.fusionlf.ecm.audit.impl.repository.AuditEventPurgeRepository;
import br.com.fusionlf.ecm.audit.impl.service.RetentionBatchExecutor;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Legal hold lifecycle x ACL purge interaction (SPEC section 9, CA-03;
 * RT-006 half): (a) an expired ACL event under an active resource hold is
 * preserved with its reason on the hold row; (b) release returns it to the
 * purge; (c) an expired (time-expired, never released) hold does not block;
 * (d) placement/release are auditable in BOTH trails — the {@code legal_hold}
 * row (placed_by/at, released_by/at, reason) and the {@code audit_event}
 * {@code LEGAL_HOLD_PLACED}/{@code LEGAL_HOLD_RELEASED} lines written by
 * {@code LegalHoldService} in the same transaction.
 *
 * <p>The documents half of (a) belongs to RT-005 (RetentionPolicyIT); the
 * audit_event half lands in RT-010 below: an expired trail row under an
 * AUDIT_EVENT hold (or a tenant-wide hold) survives the REAL guarded
 * function through the executor window and the dry mirror agrees, and the
 * release trail in {@code audit_event} is asserted on the same run. Here the
 * surface under test is the frozen {@link AclAuditPurgePort} child-first
 * batch plus the {@code LegalHoldService} write path. Fixture:
 * {@code seedSecureAclFixture()} (company + admin/member memberships) and
 * SQL-seeded expired {@code acl_audit_*} rows ({@code retention_until =
 * occurred_at + 7 years} computed in SQL so the CHECK holds; "expired" =
 * occurred 8 years ago).</p>
 */
class LegalHoldIT extends AbstractIT {

    private static final String HASH = "a".repeat(64);
    private static final String FINGERPRINT = "b".repeat(64);

    @Autowired
    private LegalHoldService legalHolds;

    @Autowired
    private AclAuditPurgePort aclPurge;

    @Autowired
    private AuditEventPurgeRepository auditGateway;

    @Autowired
    private RetentionBatchExecutor batchExecutor;

    @BeforeEach
    void seedFixture() {
        seedSecureAclFixture();
    }

    @AfterEach
    void clearTenantContext() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("(a) expired ACL event under active resource hold is preserved; purge reaches nothing; reason rides the hold row")
    void whenExpiredUnderActiveHold_thenPreservedWithReason() {
        UUID operationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        seedAclPair(operationId, eventId);

        actAsCompanyAdmin();
        LegalHoldView hold = legalHolds.place(new LegalHoldPlaceCommand(
                FIXTURE_COMPANY, "ACL_AUDIT_EVENT", eventId, null,
                "Litigio 123 - preservacao probatoria", null));
        assertThat(hold.reason()).isEqualTo("Litigio 123 - preservacao probatoria");
        assertThat(hold.placedBy()).isEqualTo(FIXTURE_ADMIN_USER);
        assertThat(hold.releasedAt()).isNull();

        AclAuditPurgeResult result = aclPurge.purgeExpiredBatch(now(), FIXTURE_COMPANY, 500);

        assertThat(result.eventsDeleted()).isZero();
        assertThat(result.operationsDeleted()).isZero();
        assertThat(count("acl_audit_event", eventId)).isOne();
        assertThat(count("acl_audit_operation", operationId)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT reason FROM legal_hold WHERE hold_id = ?", String.class, hold.holdId()))
                .isEqualTo("Litigio 123 - preservacao probatoria");
    }

    @Test
    @DisplayName("(b) releasing the hold returns the expired item to the purge (child-first: event, then operation)")
    void whenReleased_thenPurgeReachesIt() {
        UUID operationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        seedAclPair(operationId, eventId);

        actAsCompanyAdmin();
        LegalHoldView hold = legalHolds.place(new LegalHoldPlaceCommand(
                FIXTURE_COMPANY, "ACL_AUDIT_EVENT", eventId, null, "hold temporario", null));

        legalHolds.release(hold.holdId());

        // Release must not delete the hold row: it flips released_* (trail).
        assertThat(jdbcTemplate.queryForObject(
                "SELECT released_by FROM legal_hold WHERE hold_id = ?", UUID.class, hold.holdId()))
                .isEqualTo(FIXTURE_ADMIN_USER);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT released_at IS NOT NULL FROM legal_hold WHERE hold_id = ?",
                Boolean.class, hold.holdId())).isTrue();

        AclAuditPurgeResult result = aclPurge.purgeExpiredBatch(now(), FIXTURE_COMPANY, 500);

        assertThat(result.eventsDeleted()).isOne();
        assertThat(result.operationsDeleted()).isOne();
        assertThat(count("acl_audit_event", eventId)).isZero();
        assertThat(count("acl_audit_operation", operationId)).isZero();
    }

    @Test
    @DisplayName("(c) a time-expired (never released) hold does not block the purge")
    void whenHoldExpiredByTime_thenDoesNotBlock() {
        UUID operationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        seedAclPair(operationId, eventId);

        // Hold placed in the past with an expiry already in the past:
        // expires_at in the past + released_at NULL = inactive by definition.
        jdbcTemplate.update("INSERT INTO legal_hold "
                        + "(hold_id, company_id, resource_type, resource_id, reason, placed_by, placed_at, expires_at) "
                        + "VALUES (?, ?, 'ACL_AUDIT_EVENT', ?, 'expirado', ?, now() - INTERVAL '2 days', "
                        + "now() - INTERVAL '1 day')",
                UUID.randomUUID(), FIXTURE_COMPANY, eventId, FIXTURE_ADMIN_USER);

        AclAuditPurgeResult result = aclPurge.purgeExpiredBatch(now(), FIXTURE_COMPANY, 500);

        assertThat(result.eventsDeleted()).isOne();
        assertThat(result.operationsDeleted()).isOne();
        assertThat(count("acl_audit_event", eventId)).isZero();
        assertThat(count("acl_audit_operation", operationId)).isZero();
    }

    @Test
    @DisplayName("(d) placement/release auditable in both trails: legal_hold row fields + LEGAL_HOLD_* audit_event literals")
    void placementAndReleaseAuditableInBothTrails() {
        UUID eventId = UUID.randomUUID();
        seedAclPair(UUID.randomUUID(), eventId);

        actAsCompanyAdmin();
        LegalHoldView hold = legalHolds.place(new LegalHoldPlaceCommand(
                FIXTURE_COMPANY, "ACL_AUDIT_EVENT", eventId, null,
                "ordem judicial 456", OffsetDateTime.now().plusDays(30)));
        legalHolds.release(hold.holdId());

        // Trail 1: the hold row itself carries who/when/why.
        assertThat(jdbcTemplate.queryForObject(
                "SELECT placed_by FROM legal_hold WHERE hold_id = ?", UUID.class, hold.holdId()))
                .isEqualTo(FIXTURE_ADMIN_USER);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT placed_at IS NOT NULL AND reason = 'ordem judicial 456' "
                        + "FROM legal_hold WHERE hold_id = ?", Boolean.class, hold.holdId()))
                .isTrue();

        // Trail 2: one LEGAL_HOLD_PLACED and one LEGAL_HOLD_RELEASED audit line.
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE action = 'LEGAL_HOLD_PLACED' "
                        + "AND company_id = ?", Integer.class, FIXTURE_COMPANY)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE action = 'LEGAL_HOLD_RELEASED' "
                        + "AND company_id = ?", Integer.class, FIXTURE_COMPANY)).isOne();
    }

    @Test
    @DisplayName("floor: expired-by-policy-short never purges a row inside its 7y retention_until; TENANT policy extension holds")
    void floorAndPolicyExtension() {
        UUID operationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        // occurred 8y ago, retention_until = occurred + 7y (1y past) => expired at floor.
        seedAclPair(operationId, eventId);

        // TENANT policy of 9 years extends eligibility beyond the column floor:
        // occurred(8y ago) + 9y is still in the future => preserved.
        jdbcTemplate.update("INSERT INTO retention_policy "
                        + "(policy_id, company_id, scope, retention_interval, enabled, created_by) "
                        + "VALUES (?, ?, 'TENANT', INTERVAL '9 years', true, ?)",
                UUID.randomUUID(), FIXTURE_COMPANY, FIXTURE_ADMIN_USER);

        AclAuditPurgeResult result = aclPurge.purgeExpiredBatch(now(), FIXTURE_COMPANY, 500);

        assertThat(result.eventsDeleted()).isZero();
        assertThat(aclPurge.countExpirable(now(), FIXTURE_COMPANY)).isZero();
        assertThat(count("acl_audit_event", eventId)).isOne();

        // Drop the extension: the same row becomes eligible (count parity with purge).
        jdbcTemplate.update("DELETE FROM retention_policy WHERE company_id = ?", FIXTURE_COMPANY);
        assertThat(aclPurge.countExpirable(now(), FIXTURE_COMPANY)).isOne();
        AclAuditPurgeResult after = aclPurge.purgeExpiredBatch(now(), FIXTURE_COMPANY, 500);
        assertThat(after.eventsDeleted()).isOne();
        assertThat(after.operationsDeleted()).isOne();
    }

    @Test
    @DisplayName("child-first guard: operation with a live (unexpired) child is preserved while its expired sibling is purged")
    void liveChildPreservesOperation() {
        UUID operationId = UUID.randomUUID();
        UUID expiredEvent = UUID.randomUUID();
        UUID liveEvent = UUID.randomUUID();
        seedAclOperation(operationId);
        seedAclEvent(operationId, expiredEvent, "now() - INTERVAL '8 years'");
        seedAclEvent(operationId, liveEvent, "now() - INTERVAL '1 year'");

        AclAuditPurgeResult result = aclPurge.purgeExpiredBatch(now(), FIXTURE_COMPANY, 500);

        assertThat(result.eventsDeleted()).isOne();
        assertThat(result.operationsDeleted()).isZero();
        assertThat(count("acl_audit_event", expiredEvent)).isZero();
        assertThat(count("acl_audit_event", liveEvent)).isOne();
        assertThat(count("acl_audit_operation", operationId)).isOne();
    }

    // ------------------------------------------------------------------
    // RT-010: the audit_event half of (a)/(d) — held trail rows survive the
    // REAL guarded function in the executor window; mirror excludes them;
    // place/release literals land in the trail itself.
    // ------------------------------------------------------------------

    @Test
    @DisplayName("RT-010 (a)+(d) audit half: expired audit_event under AUDIT_EVENT hold survives the guarded function; tenant-wide hold blocks the sibling; release returns both; LEGAL_HOLD_* literals in audit_event")
    void auditTrailHalfHoldSurvivesAndReleaseReturns() {
        UUID held = insertExpiredAuditEvent("lh-held");
        UUID sibling = insertExpiredAuditEvent("lh-sibling");

        actAsCompanyAdmin();
        LegalHoldView hold = legalHolds.place(new LegalHoldPlaceCommand(
                FIXTURE_COMPANY, "AUDIT_EVENT", held, null,
                "preservar trilha sob litigio", null));
        assertThat(hold.reason()).isEqualTo("preservar trilha sob litigio");

        assertThat(auditGateway.countEligibleAuditEvents(now(), FIXTURE_COMPANY))
                .as("mirror: only the unheld sibling is eligible")
                .isOne();
        long purged = batchExecutor.purgeAuditBatchWindow(500, FIXTURE_COMPANY);
        assertThat(purged).isOne();
        assertThat(count("audit_event", held))
                .as("the held trail row survives the real guarded function")
                .isOne();
        assertThat(count("audit_event", sibling)).isZero();

        // Tenant-wide hold (three NULLs) blocks every trail row of the tenant.
        // Tenant-wide placement is PLATFORM_ADMIN-only (SPEC §3) — act as one.
        UUID wideSibling = insertExpiredAuditEvent("lh-wide-sibling");
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP,
                List.of("PLATFORM_ADMIN"));
        LegalHoldView wide = legalHolds.place(new LegalHoldPlaceCommand(
                FIXTURE_COMPANY, null, null, null, "hold tenant-wide", null));
        assertThat(auditGateway.countEligibleAuditEvents(now(), FIXTURE_COMPANY)).isZero();
        assertThat(batchExecutor.purgeAuditBatchWindow(500, FIXTURE_COMPANY)).isZero();
        assertThat(count("audit_event", held)).isOne();
        assertThat(count("audit_event", wideSibling)).isOne();

        // Release of a tenant-wide hold is platform-admin too (same gate).
        legalHolds.release(wide.holdId());
        actAsCompanyAdmin();
        legalHolds.release(hold.holdId());
        assertThat(auditGateway.countEligibleAuditEvents(now(), FIXTURE_COMPANY))
                .as("both releases return the rows to eligibility")
                .isEqualTo(2);
        assertThat(batchExecutor.purgeAuditBatchWindow(500, FIXTURE_COMPANY)).isEqualTo(2);
        assertThat(count("audit_event", held)).isZero();
        assertThat(count("audit_event", wideSibling)).isZero();

        // (d) trail half: the place/release literals themselves ride audit_event.
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE action = 'LEGAL_HOLD_PLACED' "
                        + "AND company_id = ?", Integer.class, FIXTURE_COMPANY)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE action = 'LEGAL_HOLD_RELEASED' "
                        + "AND company_id = ?", Integer.class, FIXTURE_COMPANY)).isEqualTo(2);
    }

    // --- fixtures ---------------------------------------------------------

    /** Expired audit row: occurred 8y ago, retention_until = occurred + 7y (SQL-computed CHECK). */
    private UUID insertExpiredAuditEvent(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO audit_event (event_id, company_id, actor_user_id, actor_company_user_id, "
                        + "action, resource_type, outcome, occurred_at, retention_until, correlation_id, "
                        + "idempotency_key, request_fingerprint, payload_hash, details) "
                        + "VALUES (?, ?, ?, ?, 'DOCUMENT_UPLOADED', 'DOCUMENT', 'SUCCESS', "
                        + "now() - INTERVAL '8 years', (now() - INTERVAL '8 years') + INTERVAL '7 years', "
                        + "?, ?, ?, ?, '{}'::jsonb) RETURNING event_id",
                UUID.class, UUID.randomUUID(), FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP,
                UUID.randomUUID(), idempotencyKey, HASH, FINGERPRINT);
    }

    private void actAsCompanyAdmin() {
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP,
                List.of("COMPANY_ADMIN"));
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now();
    }

    private void seedAclPair(UUID operationId, UUID eventId) {
        seedAclOperation(operationId);
        seedAclEvent(operationId, eventId, "now() - INTERVAL '8 years'");
    }

    private void seedAclOperation(UUID operationId) {
        jdbcTemplate.update("INSERT INTO acl_audit_operation "
                        + "(operation_id, company_id, actor_company_user_id, resource_type, resource_id, "
                        + "action, outcome, occurred_at, correlation_id, payload_hash, idempotency_key, "
                        + "request_fingerprint, retention_until) "
                        + "VALUES (?, ?, ?, 'FOLDER', ?, 'GRANT_REPLACE', 'SUCCESS', "
                        + "now() - INTERVAL '8 years', ?, ?, ?, ?, "
                        + "(now() - INTERVAL '8 years') + INTERVAL '7 years')",
                operationId, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, FIXTURE_FOLDER,
                UUID.randomUUID(), HASH, "legal-hold-" + operationId, FINGERPRINT);
    }

    private void seedAclEvent(UUID operationId, UUID eventId, String occurredExpr) {
        jdbcTemplate.update("INSERT INTO acl_audit_event "
                        + "(event_id, operation_id, company_id, event_action, subject_type, subject_id, "
                        + "previous_level, new_level, outcome, occurred_at, subject_metadata, retention_until) "
                        + "VALUES (?, ?, ?, 'GRANT_ADDED', 'COMPANY_USER', ?, NULL, 1, 'SUCCESS', "
                        + occurredExpr + ", '{}'::jsonb, (" + occurredExpr + ") + INTERVAL '7 years')",
                eventId, operationId, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP);
    }

    private int count(String table, UUID id) {
        String pk = table.endsWith("event") ? "event_id" : "operation_id";
        Integer found = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE " + pk + " = ?", Integer.class, id);
        return found == null ? 0 : found;
    }
}
