package br.com.fusionlf.ecm.bootstrap.it.audit;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * C-10 / ADR-001 (AU-005): proves there is no orphan audit event after a
 * rollback. The audit INSERT and the domain write run in the same
 * transaction, exactly as the ADR-002 recorder will run them, so a failure
 * after the INSERT erases both. The recorder-unavailable half of ADR-001
 * §8 (HTTP 503) belongs to ADR-002 and is not exercised here.
 */
class AuditRollbackIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("a1300000-0000-4000-8000-000000000101");
    private static final UUID DOMAIN_ROW_A = UUID.fromString("a1300000-0000-4000-8000-000000000102");
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);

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
                COMPANY_A, "Rollback Fixture Company", "Rollback Fixture Company", "90000000000041",
                "rollback-fixture-company", "rollback-fixture-company@example.invalid");
    }

    @Test
    @DisplayName("AU-005 S1: committed transaction keeps the audit event (count = 1)")
    void whenTransactionCommits_thenAuditEventSurvives() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                insertEvent("key-rollback-commit"));

        assertThat(count()).isOne();
    }

    @Test
    @DisplayName("AU-005 S2: forced failure after the INSERT rolls back the event (count = 0, no orphan)")
    void whenTransactionFailsAfterInsert_thenAuditEventIsZero() {
        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            insertEvent("key-rollback-failure");
            throw new IllegalStateException("forced failure after the audit insert");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(count()).isZero();
    }

    @Test
    @DisplayName("AU-005 S3: constraint violation mid-transaction rolls back the domain write and the event (0 rows in both)")
    void whenConstraintViolatesMidTransaction_thenBothTablesAreZero() {
        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            insertDomainRow();
            insertEvent("key-rollback-violation");
            insertEvent("key-rollback-violation");
        })).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(count()).isZero();
        assertThat(domainRowCount()).isZero();
    }

    private void insertDomainRow() {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROLLBACK_PROBE', 'Rollback probe', ?, 0, TRUE)",
                DOMAIN_ROW_A, COMPANY_A, "/" + DOMAIN_ROW_A + "/");
    }

    private void insertEvent(String idempotencyKey) {
        jdbcTemplate.update("INSERT INTO audit_event "
                        + "(event_id, company_id, action, resource_type, outcome, correlation_id, "
                        + "idempotency_key, request_fingerprint, payload_hash, details) "
                        + "VALUES (?, ?, 'DOCUMENT_UPLOADED', 'DOCUMENT', 'SUCCESS', ?, ?, ?, ?, '{}'::jsonb)",
                UUID.randomUUID(), COMPANY_A, UUID.randomUUID(), idempotencyKey, HASH_A, HASH_B);
    }

    private int count() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_event", Integer.class);
    }

    private int domainRowCount() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE id = ?", Integer.class, DOMAIN_ROW_A);
    }
}
