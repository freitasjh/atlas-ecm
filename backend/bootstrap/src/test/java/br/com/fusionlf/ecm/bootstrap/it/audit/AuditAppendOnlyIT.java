package br.com.fusionlf.ecm.bootstrap.it.audit;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * C-10 / ADR-001 (AU-002 skeleton, AU-004 completion): proves the frozen
 * {@code audit_event} DDL and the two append-only layers.
 *
 * <p>AU-002 scope here is scenarios 1-3 only: a valid INSERT persists with
 * the 7-year retention default and the four frozen indexes; malformed
 * {@code action}/{@code details}/retention rows are rejected by CHECK; and
 * an idempotent replay is rejected by the unique constraint. The
 * privilege layer ({@code 42501}), the trigger layer ({@code P0001}) and
 * the {@code DatabaseCleaner} proof are completed in AU-004.</p>
 */
class AuditAppendOnlyIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("a1300000-0000-4000-8000-000000000001");
    private static final UUID ACTOR_USER_A = UUID.fromString("a1300000-0000-4000-8000-000000000010");
    private static final UUID ACTOR_COMPANY_USER_A = UUID.fromString("a1300000-0000-4000-8000-000000000011");
    private static final UUID RESOURCE_A = UUID.fromString("a1300000-0000-4000-8000-000000000020");
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);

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
                "SUCCESS", "{}", null, null);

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
    @DisplayName("AU-002 S2: malformed action, forbidden details key and divergent retention are rejected by CHECK")
    void whenMalformedRows_thenChecksRejectAndPersistZeroRows() {
        assertThatThrownBy(() -> insertEvent(UUID.randomUUID(), "key-bad-action", "document_uploaded",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{}", null, null))
                .as("action outside UPPER_SNAKE form must violate the shape CHECK")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertEvent(UUID.randomUUID(), "key-bad-details", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{\"token\":\"x\"}", null, null))
                .as("details carrying the forbidden token key must violate the anti-PII CHECK")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertEventWithDivergentRetention(
                UUID.randomUUID(), "key-bad-retention", "{\"ok\":true}"))
                .as("retention_until divergent by 1s must violate the retention CHECK")
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(count()).isZero();
    }

    @Test
    @DisplayName("AU-002 S3: idempotent replay with same (company_id, idempotency_key) is rejected, count stays 1")
    void whenReplayedIdempotencyKey_thenUniqueRejectsAndCountStaysOne() {
        insertEvent(UUID.randomUUID(), "key-replay-1", "DOCUMENT_UPLOADED", "DOCUMENT", RESOURCE_A,
                "SUCCESS", "{}", null, null);

        assertThatThrownBy(() -> insertEvent(UUID.randomUUID(), "key-replay-1", "DOCUMENT_UPLOADED",
                "DOCUMENT", RESOURCE_A, "SUCCESS", "{}", null, null))
                .as("second insert with the same (company_id, idempotency_key) must violate UNIQUE (23505)")
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(count()).isOne();
    }

    private UUID insertEvent(UUID eventId, String idempotencyKey, String action, String resourceType,
                             UUID resourceId, String outcome, String details,
                             OffsetDateTime occurredAt, OffsetDateTime retentionUntil) {
        jdbcTemplate.update("INSERT INTO audit_event "
                        + "(event_id, company_id, actor_user_id, actor_company_user_id, action, "
                        + "resource_type, resource_id, outcome, occurred_at, correlation_id, "
                        + "idempotency_key, request_fingerprint, payload_hash, client_ip, details, "
                        + "retention_until) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)",
                eventId, COMPANY_A, ACTOR_USER_A, ACTOR_COMPANY_USER_A, action, resourceType,
                resourceId, outcome, occurredAt, UUID.randomUUID(), idempotencyKey, HASH_A, HASH_B,
                "203.0.113.10", details, retentionUntil);
        return eventId;
    }

    private void insertEventWithDivergentRetention(UUID eventId, String idempotencyKey, String details) {
        OffsetDateTime occurredAt = OffsetDateTime.parse("2026-09-24T10:00:00Z");
        jdbcTemplate.update("INSERT INTO audit_event "
                        + "(event_id, company_id, actor_user_id, actor_company_user_id, action, "
                        + "resource_type, resource_id, outcome, occurred_at, correlation_id, "
                        + "idempotency_key, request_fingerprint, payload_hash, client_ip, details, "
                        + "retention_until) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)",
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
