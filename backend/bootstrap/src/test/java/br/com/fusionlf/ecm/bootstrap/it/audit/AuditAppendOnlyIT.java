package br.com.fusionlf.ecm.bootstrap.it.audit;

import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.impl.entity.AuditEventEntity;
import br.com.fusionlf.ecm.audit.impl.repository.AuditEventRepository;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.InetAddress;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * C-10 / ADR-001 (AU-002 skeleton, AU-004 completion): proves the frozen
 * {@code audit_event} DDL, the two append-only layers and the cleaner contract.
 *
 * <p>Layer assertions pin the PostgreSQL SQLSTATE, never a bare
 * {@code UPDATE 0}: a restricted role ({@code audit_event_writer}, created by
 * {@code V20261217001} with only INSERT/SELECT) is refused with {@code 42501}
 * before any row is scanned (including {@code WHERE false} and TRUNCATE), while
 * the owner/superuser is refused with {@code P0001} by the row trigger. Every
 * mutation attempt runs against a sentinel row inserted beforehand, so a green
 * test over an empty table cannot hide behind a rollback. The real JPA save
 * path ({@link AuditEventRepository}) exercises the INET and JSONB mappings
 * that {@code JdbcTemplate} alone would never touch.</p>
 */
class AuditAppendOnlyIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("a1300000-0000-4000-8000-000000000001");
    private static final UUID ACTOR_USER_A = UUID.fromString("a1300000-0000-4000-8000-000000000010");
    private static final UUID ACTOR_COMPANY_USER_A = UUID.fromString("a1300000-0000-4000-8000-000000000011");
    private static final UUID RESOURCE_A = UUID.fromString("a1300000-0000-4000-8000-000000000020");
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);
    private static final OffsetDateTime FIXED_OCCURRED_AT = OffsetDateTime.parse("2026-09-24T10:00:00Z");

    @Autowired
    private AuditEventRepository auditEventRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void seedCompany() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY_A, "Audit Fixture Company", "Audit Fixture Company", "90000000000031",
                "audit-fixture-company", "audit-fixture-company@example.invalid");
    }

    @Test
    @DisplayName("AU-002 S1: valid INSERT persists 1 row, retention = occurred_at + 7 years, 4 frozen indexes exist")
    void whenValidInsert_thenRowPersistsWithRetentionDefaultAndFrozenIndexes() {
        UUID eventId = UUID.randomUUID();

        insertEvent(eventId, "key-valid-1", "DOCUMENT_UPLOADED", "DOCUMENT", RESOURCE_A,
                "SUCCESS", "{}", FIXED_OCCURRED_AT, FIXED_OCCURRED_AT.plusYears(7));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_id = ?", Integer.class, eventId))
                .isOne();
        OffsetDateTime occurredAt = jdbcTemplate.queryForObject(
                "SELECT occurred_at FROM audit_event WHERE event_id = ?", OffsetDateTime.class, eventId);
        OffsetDateTime retentionUntil = jdbcTemplate.queryForObject(
                "SELECT retention_until FROM audit_event WHERE event_id = ?", OffsetDateTime.class, eventId);
        assertThat(retentionUntil).isEqualTo(occurredAt.plusYears(7));
        assertThat(indexNames())
                .contains(
                        "idx_audit_event_company_resource_occurred",
                        "idx_audit_event_company_actor_occurred",
                        "idx_audit_event_company_occurred",
                        "idx_audit_event_retention_until");
    }

    @Test
    @DisplayName("AU-002 S2 + CA-03: malformed action, outcome, hex, blank key, each forbidden details key and divergent retention violate CHECK (23514)")
    void whenMalformedRows_thenChecksRejectWith23514AndPersistZeroRows() {
        assertSqlState("23514", () -> insertEvent(UUID.randomUUID(), "key-bad-action", "document_uploaded",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{}", null, null),
                "action outside UPPER_SNAKE form must violate the shape CHECK");
        assertSqlState("23514", () -> insertEvent(UUID.randomUUID(), "key-bad-outcome", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "ALLOWED", "{}", null, null),
                "outcome outside SUCCESS/REJECTED/FAILED must violate the outcome CHECK");
        assertSqlState("23514", () -> insertEvent(UUID.randomUUID(), "key-bad-hash", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{}", null, null, "not-hex"),
                "request_fingerprint outside 64 lowercase hex must violate the hex CHECK");
        assertSqlState("23514", () -> insertEvent(UUID.randomUUID(), "   ", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{}", null, null),
                "blank idempotency_key must violate the non-blank CHECK");
        for (String forbiddenKey : List.of("email", "name", "path", "password", "secret", "token", "payload")) {
            assertSqlState("23514", () -> insertEvent(UUID.randomUUID(), "key-bad-details-" + forbiddenKey,
                    "DOCUMENT_UPLOADED", "DOCUMENT", RESOURCE_A, "SUCCESS",
                    "{\"" + forbiddenKey + "\":\"x\"}", null, null),
                    "details carrying the forbidden " + forbiddenKey + " key must violate the anti-PII CHECK");
        }
        assertSqlState("23514", () -> insertEvent(UUID.randomUUID(), "key-bad-details-array", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "[1,2]", null, null),
                "details as a non-object jsonb array must violate the jsonb_typeof object CHECK");
        assertSqlState("23514", () -> insertEventWithDivergentRetention(
                UUID.randomUUID(), "key-bad-retention", "{\"ok\":true}"),
                "retention_until divergent by 1s must violate the retention CHECK");

        assertThat(count()).isZero();
    }

    @Test
    @DisplayName("AU-002 S3 + CA-03: idempotent replay with same (company_id, idempotency_key) violates UNIQUE (23505), count stays 1")
    void whenReplayedIdempotencyKey_thenUniqueRejects23505AndCountStaysOne() {
        insertEvent(UUID.randomUUID(), "key-replay-1", "DOCUMENT_UPLOADED", "DOCUMENT", RESOURCE_A,
                "SUCCESS", "{}", null, null);

        assertSqlState("23505", () -> insertEvent(UUID.randomUUID(), "key-replay-1", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{}", null, null),
                "second insert with the same (company_id, idempotency_key) must violate UNIQUE (23505)");

        assertThat(count()).isOne();
    }

    @Test
    @DisplayName("AU-004 S1/CA-02c: real JPA save via AuditEventRepository persists INET + JSONB and can be read back")
    void whenSavedViaRepository_thenInetAndJsonbRoundTrip() throws Exception {
        AuditEventEntity entity = newEntity(UUID.randomUUID(), "key-jpa-1", "{\"format\":\"pdf\"}",
                InetAddress.getByName("203.0.113.10"));

        auditEventRepository.save(entity);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_id = ?", Integer.class, entity.getEventId()))
                .isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT client_ip::text FROM audit_event WHERE event_id = ?", String.class, entity.getEventId()))
                .isEqualTo("203.0.113.10/32");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT details::text FROM audit_event WHERE event_id = ?", String.class, entity.getEventId()))
                .contains("pdf");
        AuditEventEntity loaded = auditEventRepository.findById(entity.getEventId())
                .orElseThrow(() -> new AssertionError("saved audit_event must be findable by id"));
        assertThat(loaded.getClientIp().getHostAddress()).isEqualTo("203.0.113.10");
        assertThat(loaded.getDetails()).contains("pdf");
        assertThat(loaded.getRetentionUntil()).isEqualTo(loaded.getOccurredAt().plusYears(7));
    }

    @Test
    @DisplayName("AU-004 S2/CA-02a: restricted role (INSERT/SELECT only) gets 42501 on UPDATE, DELETE, TRUNCATE incl. WHERE false")
    void whenRestrictedRoleMutates_thenPermissionDenied42501AndSentinelSurvives() {
        UUID sentinelId = insertEvent(UUID.randomUUID(), "key-sentinel-layer1", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{}", null, null);
        assertThat(count()).isOne();

        assertRestrictedSqlState("42501",
                "UPDATE audit_event SET action = 'DOCUMENT_DELETED' WHERE event_id = '" + sentinelId + "'",
                "UPDATE as the restricted role must be refused by privilege (42501), never UPDATE 0");
        assertRestrictedSqlState("42501",
                "UPDATE audit_event SET action = 'DOCUMENT_DELETED' WHERE false",
                "UPDATE ... WHERE false as the restricted role must still be refused (42501) before any scan");
        assertRestrictedSqlState("42501",
                "DELETE FROM audit_event WHERE event_id = '" + sentinelId + "'",
                "DELETE as the restricted role must be refused by privilege (42501)");
        assertRestrictedSqlState("42501",
                "TRUNCATE TABLE audit_event",
                "TRUNCATE as the restricted role must be refused by privilege (42501)");

        assertThat(assertSentinel(sentinelId)).isOne();
    }

    @Test
    @DisplayName("AU-004 S2/CA-02c: restricted role keeps INSERT and SELECT (the application surface)")
    void whenRestrictedRoleReadsAndWrites_thenInsertAndSelectWork() {
        UUID sentinelId = insertEvent(UUID.randomUUID(), "key-sentinel-layer1-ok", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{}", null, null);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbcTemplate.execute("SET LOCAL ROLE audit_event_writer");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM audit_event WHERE event_id = ?", Integer.class, sentinelId))
                    .isOne();
            jdbcTemplate.update("INSERT INTO audit_event "
                            + "(event_id, company_id, action, resource_type, outcome, correlation_id, "
                            + "idempotency_key, request_fingerprint, payload_hash, details) "
                            + "VALUES (?, ?, 'DOCUMENT_DOWNLOADED', 'DOCUMENT', 'SUCCESS', ?, ?, ?, ?, '{}'::jsonb)",
                    UUID.randomUUID(), COMPANY_A, UUID.randomUUID(), "key-restricted-insert", HASH_A, HASH_B);
        });

        assertThat(count()).isEqualTo(2);
    }

    @Test
    @DisplayName("AU-004 S3/CA-02b: owner/superuser UPDATE and DELETE hit the trigger (P0001) and the sentinel survives")
    void whenOwnerMutates_thenTriggerRaisesP0001AndSentinelSurvives() {
        UUID sentinelId = insertEvent(UUID.randomUUID(), "key-sentinel-layer2", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{}", null, null);
        assertThat(count()).isOne();

        assertSqlState("P0001", () -> jdbcTemplate.update(
                "UPDATE audit_event SET action = 'DOCUMENT_DELETED' WHERE event_id = ?", sentinelId),
                "UPDATE as owner/superuser must raise P0001 in the append-only trigger");
        assertSqlState("P0001", () -> jdbcTemplate.update(
                "DELETE FROM audit_event WHERE event_id = ?", sentinelId),
                "DELETE as owner/superuser must raise P0001 in the append-only trigger");

        assertThat(assertSentinel(sentinelId)).isOne();
    }

    @Test
    @DisplayName("AU-004 S3/CA-02d: DatabaseCleaner TRUNCATE clears audit_event and flyway_schema_history stays intact")
    void whenCleanerResets_thenAuditEventEmptyAndFlywayHistoryIntact() {
        insertEvent(UUID.randomUUID(), "key-cleaner-1", "DOCUMENT_UPLOADED", "DOCUMENT", RESOURCE_A,
                "SUCCESS", "{}", null, null);
        assertThat(count()).isOne();
        long historyBefore = flywayHistoryCount();
        assertThat(historyBefore).isPositive();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261217001'", Integer.class))
                .isOne();

        resetDatabase();

        assertThat(count()).isZero();
        assertThat(flywayHistoryCount()).isEqualTo(historyBefore);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261217001'", Integer.class))
                .isOne();
    }

    @Test
    @DisplayName("AU-006 S1: boot applied V20261217001 through the 8th Flyway location (table exists, history has the version)")
    void whenBootRan_thenV20261217001AppliedViaFlywayLocation() {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261217001' AND success", Integer.class))
                .isOne();
        assertThat(indexNames()).contains("idx_audit_event_company_occurred");
    }

    private AuditEventEntity newEntity(UUID eventId, String idempotencyKey, String details, InetAddress clientIp) {
        AuditEventEntity entity = new AuditEventEntity();
        entity.setEventId(eventId);
        entity.setCompanyId(COMPANY_A);
        entity.setActorUserId(ACTOR_USER_A);
        entity.setActorCompanyUserId(ACTOR_COMPANY_USER_A);
        entity.setAction("DOCUMENT_UPLOADED");
        entity.setResourceType("DOCUMENT");
        entity.setResourceId(RESOURCE_A);
        entity.setOutcome(AuditOutcome.SUCCESS);
        entity.setOccurredAt(FIXED_OCCURRED_AT);
        entity.setCorrelationId(UUID.randomUUID());
        entity.setIdempotencyKey(idempotencyKey);
        entity.setRequestFingerprint(HASH_A);
        entity.setPayloadHash(HASH_B);
        entity.setClientIp(clientIp);
        entity.setDetails(details);
        entity.setRetentionUntil(FIXED_OCCURRED_AT.plusYears(7));
        return entity;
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

    private int assertSentinel(UUID sentinelId) {
        Integer found = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_id = ? AND idempotency_key = ?",
                Integer.class, sentinelId, sentinelKeyOf(sentinelId));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT action FROM audit_event WHERE event_id = ?", String.class, sentinelId))
                .as("the sentinel row must survive every refused mutation untouched")
                .isEqualTo("DOCUMENT_UPLOADED");
        return found == null ? 0 : found;
    }

    private String sentinelKeyOf(UUID sentinelId) {
        return jdbcTemplate.queryForObject(
                "SELECT idempotency_key FROM audit_event WHERE event_id = ?", String.class, sentinelId);
    }

    private long flywayHistoryCount() {
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history", Long.class);
        return total == null ? 0L : total;
    }

    private UUID insertEvent(UUID eventId, String idempotencyKey, String action, String resourceType,
                             UUID resourceId, String outcome, String details,
                             OffsetDateTime occurredAt, OffsetDateTime retentionUntil) {
        return insertEvent(eventId, idempotencyKey, action, resourceType, resourceId, outcome, details,
                occurredAt, retentionUntil, HASH_A);
    }

    private UUID insertEvent(UUID eventId, String idempotencyKey, String action, String resourceType,
                             UUID resourceId, String outcome, String details,
                             OffsetDateTime occurredAt, OffsetDateTime retentionUntil, String requestFingerprint) {
        // An explicit null suppresses the column DEFAULT in PostgreSQL, so a caller
        // that supplies no timestamps is modelled with the fixed instant instead.
        OffsetDateTime effectiveOccurredAt = occurredAt == null ? FIXED_OCCURRED_AT : occurredAt;
        OffsetDateTime effectiveRetentionUntil = retentionUntil == null
                ? effectiveOccurredAt.plusYears(7) : retentionUntil;
        jdbcTemplate.update("INSERT INTO audit_event "
                        + "(event_id, company_id, actor_user_id, actor_company_user_id, action, "
                        + "resource_type, resource_id, outcome, occurred_at, correlation_id, "
                        + "idempotency_key, request_fingerprint, payload_hash, client_ip, details, "
                        + "retention_until) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS inet), CAST(? AS jsonb), ?)",
                eventId, COMPANY_A, ACTOR_USER_A, ACTOR_COMPANY_USER_A, action, resourceType,
                resourceId, outcome, effectiveOccurredAt, UUID.randomUUID(), idempotencyKey, requestFingerprint, HASH_B,
                "203.0.113.10", details, effectiveRetentionUntil);
        return eventId;
    }

    private void insertEventWithDivergentRetention(UUID eventId, String idempotencyKey, String details) {
        OffsetDateTime occurredAt = OffsetDateTime.parse("2026-09-24T10:00:00Z");
        jdbcTemplate.update("INSERT INTO audit_event "
                        + "(event_id, company_id, actor_user_id, actor_company_user_id, action, "
                        + "resource_type, resource_id, outcome, occurred_at, correlation_id, "
                        + "idempotency_key, request_fingerprint, payload_hash, client_ip, details, "
                        + "retention_until) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS inet), CAST(? AS jsonb), ?)",
                eventId, COMPANY_A, ACTOR_USER_A, ACTOR_COMPANY_USER_A, "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", occurredAt, UUID.randomUUID(), idempotencyKey,
                HASH_A, HASH_B, "203.0.113.10", details, occurredAt.plusYears(7).plusSeconds(1));
    }

    private int count() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_event", Integer.class);
    }

    private List<String> indexNames() {
        return jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename = 'audit_event'", String.class);
    }
}
