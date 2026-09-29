package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AclAuditSchemaIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("a1200000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_B = UUID.fromString("a1200000-0000-4000-8000-000000000002");
    private static final UUID ACTOR_A = UUID.fromString("a1200000-0000-4000-8000-000000000003");
    private static final UUID RESOURCE_A = UUID.fromString("a1200000-0000-4000-8000-000000000004");
    private static final UUID SUBJECT_A = UUID.fromString("a1200000-0000-4000-8000-000000000005");
    private static final Instant OCCURRED_AT = Instant.parse("2026-09-24T10:00:00Z");
    private static final String HASH = "a".repeat(64);

    @BeforeEach
    void seedCompanies() {
        resetDatabase();
        insertCompany(COMPANY_A, "ACL Audit A", "acl-audit-a", "90000000000021");
        insertCompany(COMPANY_B, "ACL Audit B", "acl-audit-b", "90000000000022");
    }

    @Test
    @DisplayName("whenSchemaInspected_thenPrimaryUniqueForeignKeyCheckAndIndexContractsExist")
    void whenSchemaInspected_thenPrimaryUniqueForeignKeyCheckAndIndexContractsExist() {
        assertThat(constraintNames("acl_audit_operation", "PRIMARY KEY"))
                .containsExactly("pk_acl_audit_operation");
        assertThat(constraintNames("acl_audit_operation", "UNIQUE"))
                .containsExactlyInAnyOrder(
                        "uq_acl_audit_operation_operation_company",
                        "uq_acl_audit_operation_company_idempotency");
        assertThat(constraintNames("acl_audit_operation", "FOREIGN KEY"))
                .containsExactly("fk_acl_audit_operation_company");
        assertThat(foreignKeyColumns("fk_acl_audit_operation_company"))
                .isEqualTo("company_id");
        assertThat(constraintNames("acl_audit_event", "PRIMARY KEY"))
                .containsExactly("pk_acl_audit_event");
        assertThat(constraintNames("acl_audit_event", "FOREIGN KEY"))
                .containsExactly("fk_acl_audit_event_operation_company");
        assertThat(foreignKeyColumns("fk_acl_audit_event_operation_company"))
                .isEqualTo("operation_id,company_id");

        assertThat(checkNames("acl_audit_operation")).contains(
                "chk_acl_audit_operation_action",
                "chk_acl_audit_operation_outcome",
                "chk_acl_audit_operation_resource_type",
                "chk_acl_audit_operation_idempotency_key",
                "chk_acl_audit_operation_request_fingerprint",
                "chk_acl_audit_operation_payload_hash",
                "chk_acl_audit_operation_confirm_public_exposure",
                "chk_acl_audit_operation_error_code",
                "chk_acl_audit_operation_retention_until");
        assertThat(checkNames("acl_audit_event")).contains(
                "chk_acl_audit_event_event_action",
                "chk_acl_audit_event_outcome",
                "chk_acl_audit_event_subject_type",
                "chk_acl_audit_event_subject_id",
                "chk_acl_audit_event_levels",
                "chk_acl_audit_event_subject_action",
                "chk_acl_audit_event_unknown",
                "chk_acl_audit_event_subject_metadata",
                "chk_acl_audit_event_retention_until");

        assertThat(indexNames()).contains(
                "idx_acl_audit_operation_company_occurred",
                "idx_acl_audit_operation_company_resource_occurred",
                "idx_acl_audit_operation_company_outcome_occurred",
                "idx_acl_audit_operation_retention_until",
                "idx_acl_audit_event_company_subject_occurred",
                "idx_acl_audit_event_operation_occurred",
                "idx_acl_audit_event_company_outcome_occurred",
                "idx_acl_audit_event_retention_until");
    }

    @Test
    @DisplayName("whenCanonicalOperationAndChildInserted_thenCompositeScopeAndLevelsPersist")
    void whenCanonicalOperationAndChildInserted_thenCompositeScopeAndLevelsPersist() {
        UUID operationId = insertOperation(COMPANY_A, "key-canonical", "GRANT_REPLACE", "SUCCESS", false, null);

        insertEvent(operationId, COMPANY_A, UUID.randomUUID(), "GRANT_UPDATED",
                "COMPANY_USER", SUBJECT_A, 1, 2, "SUCCESS", "{\"grant_id\":\"" + SUBJECT_A + "\"}");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE operation_id = ? AND company_id = ?",
                Integer.class, operationId, COMPANY_A)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE operation_id = ? AND company_id = ? "
                        + "AND previous_level = 1 AND new_level = 2",
                Integer.class, operationId, COMPANY_A)).isOne();
    }

    @Test
    @DisplayName("whenChildUsesOperationFromAnotherCompany_thenForeignKeyRejectsAndPersistsZeroRow")
    void whenChildUsesOperationFromAnotherCompany_thenForeignKeyRejectsAndPersistsZeroRow() {
        UUID operationId = insertOperation(COMPANY_A, "key-company-a", "GRANT_DELETE", "SUCCESS", false, null);
        UUID childId = UUID.randomUUID();

        assertThatThrownBy(() -> insertEvent(
                operationId, COMPANY_B, childId, "GRANT_REMOVED",
                "COMPANY_USER", SUBJECT_A, 2, null, "SUCCESS", "{}"))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE event_id = ? AND company_id = ?",
                Integer.class, childId, COMPANY_B)).isZero();
    }

    @Test
    @DisplayName("whenCompanyHasAuditOperation_thenHardDeleteIsRestricted")
    void whenCompanyHasAuditOperation_thenHardDeleteIsRestricted() {
        insertOperation(COMPANY_A, "key-delete-restrict", "GRANT_DELETE", "SUCCESS", false, null);

        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM company WHERE id = ?", COMPANY_A))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company WHERE id = ?", Integer.class, COMPANY_A)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ?", Integer.class, COMPANY_A)).isOne();
    }

    @Test
    @DisplayName("whenRetentionDefaultsUsed_thenOperationAndEventExpireExactlySevenYearsAfterOccurrence")
    void whenRetentionDefaultsUsed_thenOperationAndEventExpireExactlySevenYearsAfterOccurrence() {
        UUID operationId = UUID.randomUUID();
        insertOperationWithDefaultTimestamps(operationId, COMPANY_A, "key-retention");

        OffsetDateTime operationOccurred = jdbcTemplate.queryForObject(
                "SELECT occurred_at FROM acl_audit_operation WHERE operation_id = ? AND company_id = ?",
                OffsetDateTime.class, operationId, COMPANY_A);
        OffsetDateTime operationRetention = jdbcTemplate.queryForObject(
                "SELECT retention_until FROM acl_audit_operation WHERE operation_id = ? AND company_id = ?",
                OffsetDateTime.class, operationId, COMPANY_A);
        assertThat(operationRetention).isEqualTo(operationOccurred.plusYears(7));

        UUID eventId = UUID.randomUUID();
        insertEventWithDefaultTimestamps(eventId, operationId, COMPANY_A);
        OffsetDateTime eventOccurred = jdbcTemplate.queryForObject(
                "SELECT occurred_at FROM acl_audit_event WHERE event_id = ? AND company_id = ?",
                OffsetDateTime.class, eventId, COMPANY_A);
        OffsetDateTime eventRetention = jdbcTemplate.queryForObject(
                "SELECT retention_until FROM acl_audit_event WHERE event_id = ? AND company_id = ?",
                OffsetDateTime.class, eventId, COMPANY_A);
        assertThat(eventRetention).isEqualTo(eventOccurred.plusYears(7));
    }

    @Test
    @DisplayName("whenSameIdempotencyKeyUsed_thenUniquenessAppliesPerCompanyOnly")
    void whenSameIdempotencyKeyUsed_thenUniquenessAppliesPerCompanyOnly() {
        insertOperation(COMPANY_A, "shared-key", "GRANT_DELETE", "SUCCESS", false, null);
        insertOperation(COMPANY_B, "shared-key", "GRANT_DELETE", "SUCCESS", false, null);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE idempotency_key = ?", Integer.class, "shared-key"))
                .isEqualTo(2);
        assertThatThrownBy(() -> insertOperation(
                COMPANY_A, "shared-key", "GRANT_DELETE", "SUCCESS", false, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("whenUnknownAggregateCatalogValueUsed_thenChecksRejectOperation")
    void whenUnknownAggregateCatalogValueUsed_thenChecksRejectOperation() {
        assertThatThrownBy(() -> insertOperation(
                COMPANY_A, "key-unknown-action", "UNKNOWN", "SUCCESS", false, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertOperation(
                COMPANY_A, "key-unknown-outcome", "GRANT_DELETE", "UNKNOWN", false, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(operationCount()).isZero();
    }

    @Test
    @DisplayName("whenInvalidConfirmHashOrRetentionUsed_thenOperationChecksRejectRow")
    void whenInvalidConfirmHashOrRetentionUsed_thenOperationChecksRejectRow() {
        assertThatThrownBy(() -> insertOperation(
                COMPANY_A, "key-confirm", "GRANT_DELETE", "SUCCESS", true, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertOperationWithRawValues(
                COMPANY_A, "key-hash", "GRANT_DELETE", "SUCCESS", false, null,
                OCCURRED_AT.atOffset(ZoneOffset.UTC),
                OCCURRED_AT.atZone(ZoneOffset.UTC).plusYears(7).toOffsetDateTime(),
                "not-a-hash", HASH))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertOperationWithRawValues(
                COMPANY_A, "key-retention-short", "GRANT_DELETE", "SUCCESS", false, null,
                OCCURRED_AT.atOffset(ZoneOffset.UTC),
                OCCURRED_AT.atZone(ZoneOffset.UTC).plusYears(6).toOffsetDateTime(), HASH, HASH))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(operationCount()).isZero();
    }

    @Test
    @DisplayName("whenUnknownChildUsesSuccessOutcome_thenSchemaRejectsRow")
    void whenUnknownChildUsesSuccessOutcome_thenSchemaRejectsRow() {
        UUID operationId = insertOperation(COMPANY_A, "key-unknown-success", "GRANT_REPLACE", "REJECTED", false,
                "ACL_REJECTED");
        UUID eventId = UUID.randomUUID();

        assertThatThrownBy(() -> insertEvent(
                operationId, COMPANY_A, eventId, "UNKNOWN",
                "UNKNOWN", null, null, null, "SUCCESS", "{}"))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE event_id = ? AND company_id = ?",
                Integer.class, eventId, COMPANY_A)).isZero();
    }

    @Test
    @DisplayName("whenKnownSubjectOrMetadataUsesInvalidValues_thenEventChecksRejectRow")
    void whenKnownSubjectOrMetadataUsesInvalidValues_thenEventChecksRejectRow() {
        UUID operationId = insertOperation(COMPANY_A, "key-event-checks", "GRANT_REPLACE", "REJECTED", false,
                "ACL_REJECTED");

        assertThatThrownBy(() -> insertEvent(
                operationId, COMPANY_A, UUID.randomUUID(), "GRANT_UPDATED",
                "COMPANY_USER", null, 1, 2, "REJECTED", "{}"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertEvent(
                operationId, COMPANY_A, UUID.randomUUID(), "GRANT_UPDATED",
                "COMPANY_USER", SUBJECT_A, 0, 2, "REJECTED", "{}"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertEvent(
                operationId, COMPANY_A, UUID.randomUUID(), "GRANT_UPDATED",
                "COMPANY_USER", SUBJECT_A, 1, 2, "REJECTED", "{\"email\":\"pii@example.invalid\"}"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(eventCount()).isZero();
    }

    @Test
    @DisplayName("whenUnknownSubjectBelongsToRejectedChild_thenCanonicalRowIsAccepted")
    void whenUnknownSubjectBelongsToRejectedChild_thenCanonicalRowIsAccepted() {
        UUID operationId = insertOperation(COMPANY_A, "key-unknown-rejected", "GRANT_REPLACE", "REJECTED", false,
                "ACL_REJECTED");
        UUID eventId = UUID.randomUUID();

        insertEvent(operationId, COMPANY_A, eventId, "UNKNOWN", "UNKNOWN",
                null, null, null, "REJECTED", "{}");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE event_id = ? AND company_id = ? "
                        + "AND event_action = 'UNKNOWN' AND subject_type = 'UNKNOWN' AND outcome = 'REJECTED' "
                        + "AND previous_level IS NULL AND new_level IS NULL",
                Integer.class, eventId, COMPANY_A)).isOne();
    }

    private UUID insertOperation(UUID companyId,
                                 String idempotencyKey,
                                 String action,
                                 String outcome,
                                 boolean confirmPublicExposure,
                                 String errorCode) {
        return insertOperationWithRawValues(
                companyId, idempotencyKey, action, outcome, confirmPublicExposure, errorCode,
                OCCURRED_AT.atOffset(ZoneOffset.UTC),
                OCCURRED_AT.atOffset(ZoneOffset.UTC).plusYears(7), HASH, HASH);
    }

    private UUID insertOperationWithRawValues(UUID companyId,
                                               String idempotencyKey,
                                               String action,
                                               String outcome,
                                               boolean confirmPublicExposure,
                                               String errorCode,
                                               OffsetDateTime occurredAt,
                                               OffsetDateTime retentionUntil,
                                               String requestFingerprint,
                                               String payloadHash) {
        UUID operationId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO acl_audit_operation "
                        + "(operation_id, company_id, actor_company_user_id, resource_type, resource_id, action, "
                        + "outcome, occurred_at, correlation_id, confirm_public_exposure, payload_hash, "
                        + "error_code, idempotency_key, request_fingerprint, retention_until) "
                        + "VALUES (?, ?, ?, 'DOCUMENT', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                operationId, companyId, ACTOR_A, RESOURCE_A, action, outcome,
                occurredAt, UUID.randomUUID(), confirmPublicExposure, payloadHash, errorCode,
                idempotencyKey, requestFingerprint, retentionUntil);
        return operationId;
    }

    private void insertOperationWithDefaultTimestamps(UUID operationId, UUID companyId, String idempotencyKey) {
        jdbcTemplate.update(
                "INSERT INTO acl_audit_operation "
                        + "(operation_id, company_id, actor_company_user_id, resource_type, resource_id, action, "
                        + "outcome, correlation_id, confirm_public_exposure, payload_hash, error_code, "
                        + "idempotency_key, request_fingerprint) "
                        + "VALUES (?, ?, ?, 'DOCUMENT', ?, 'GRANT_DELETE', 'SUCCESS', ?, FALSE, ?, NULL, ?, ?)",
                operationId, companyId, ACTOR_A, RESOURCE_A, UUID.randomUUID(), HASH, idempotencyKey, HASH);
    }

    private void insertEvent(UUID operationId,
                             UUID companyId,
                             UUID eventId,
                             String eventAction,
                             String subjectType,
                             UUID subjectId,
                             Integer previousLevel,
                             Integer newLevel,
                             String outcome,
                             String subjectMetadata) {
        OffsetDateTime occurredAt = OCCURRED_AT.atOffset(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO acl_audit_event "
                        + "(event_id, operation_id, company_id, event_action, subject_type, subject_id, "
                        + "previous_level, new_level, outcome, occurred_at, subject_metadata, retention_until) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)",
                eventId, operationId, companyId, eventAction, subjectType, subjectId,
                previousLevel, newLevel, outcome, occurredAt, subjectMetadata, occurredAt.plusYears(7));
    }

    private void insertEventWithDefaultTimestamps(UUID eventId, UUID operationId, UUID companyId) {
        jdbcTemplate.update(
                "INSERT INTO acl_audit_event "
                        + "(event_id, operation_id, company_id, event_action, subject_type, subject_id, "
                        + "previous_level, new_level, outcome, subject_metadata) "
                        + "VALUES (?, ?, ?, 'GRANT_REMOVED', 'COMPANY_USER', ?, 2, NULL, 'SUCCESS', '{}'::jsonb)",
                eventId, operationId, companyId, SUBJECT_A);
    }

    private List<String> constraintNames(String table, String type) {
        return jdbcTemplate.queryForList(
                "SELECT constraint_name FROM information_schema.table_constraints "
                        + "WHERE table_schema = 'public' AND table_name = ? AND constraint_type = ?",
                String.class, table, type);
    }

    private List<String> checkNames(String table) {
        return jdbcTemplate.queryForList(
                "SELECT constraint_name FROM information_schema.table_constraints "
                        + "WHERE table_schema = 'public' AND table_name = ? AND constraint_type = 'CHECK'",
                String.class, table);
    }

    private String foreignKeyColumns(String constraintName) {
        return jdbcTemplate.queryForObject(
                "SELECT STRING_AGG(column_name, ',' ORDER BY ordinal_position) "
                        + "FROM information_schema.key_column_usage "
                        + "WHERE table_schema = 'public' AND constraint_name = ?",
                String.class, constraintName);
    }

    private List<String> indexNames() {
        return jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'public' AND tablename IN "
                        + "('acl_audit_operation', 'acl_audit_event')",
                String.class);
    }

    private int operationCount() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM acl_audit_operation", Integer.class);
        return count == null ? 0 : count;
    }

    private int eventCount() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM acl_audit_event", Integer.class);
        return count == null ? 0 : count;
    }

    private void insertCompany(UUID id, String legalName, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                id,
                legalName,
                legalName,
                document,
                slug,
                legalName.toLowerCase().replace(' ', '.') + "@example.invalid");
    }
}
