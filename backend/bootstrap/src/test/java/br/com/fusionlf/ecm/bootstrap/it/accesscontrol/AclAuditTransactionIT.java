package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditEvent;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOperation;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOutcome;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclEventAction;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclOperationAction;
import br.com.fusionlf.ecm.accesscontrol.impl.service.AclAuditServiceImpl;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AclAuditTransactionIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("e1000000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_B = UUID.fromString("e1000000-0000-4000-8000-000000000002");
    private static final UUID ACTOR = UUID.fromString("e1000000-0000-4000-8000-000000000003");
    private static final UUID RESOURCE = UUID.fromString("e1000000-0000-4000-8000-000000000004");
    private static final UUID SUBJECT = UUID.fromString("e1000000-0000-4000-8000-000000000005");
    private static final UUID USER = UUID.fromString("e1000000-0000-4000-8000-000000000006");
    private static final Instant OCCURRED_AT = Instant.parse("2026-09-24T10:00:00Z");
    private static final String HASH = "a".repeat(64);

    @Autowired
    private AclAuditServiceImpl auditService;

    @BeforeEach
    void seedAuditCompanies() {
        resetDatabase();
        insertCompany(COMPANY_A, "ACL transaction A", "acl-transaction-a", "91000000000001");
        insertCompany(COMPANY_B, "ACL transaction B", "acl-transaction-b", "91000000000002");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                USER, "acl-transaction-subject@example.invalid", "ACL Transaction Subject");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                SUBJECT, COMPANY_A, USER);
    }

    @Test
    @DisplayName("whenSuccessCommits_thenAuditEventsAndGrantShareOneTransactionAndReplayIsNoop")
    void whenSuccessCommits_thenAuditEventsAndGrantShareOneTransactionAndReplayIsNoop() {
        AclAuditOperation operation = operation(COMPANY_A, "transaction-success");
        AclAuditEvent event = event(operation, AclAuditOutcome.SUCCESS, UUID.randomUUID());
        AtomicInteger mutationCount = new AtomicInteger();

        auditService.recordWithMutation(operation, List.of(event), () -> {
            insertGrant(COMPANY_A, RESOURCE, SUBJECT);
            mutationCount.incrementAndGet();
        });
        auditService.recordWithMutation(operation, List.of(event), () -> {
            throw new AssertionError("replay must not mutate grant");
        });

        assertThat(mutationCount).hasValue(1);
        assertThat(operationCount("transaction-success")).isOne();
        assertThat(eventCount(operation.operationId())).isOne();
        assertThat(grantCount(COMPANY_A, RESOURCE)).isOne();
    }

    @Test
    @DisplayName("whenGrantMutationFails_thenAuditRowsAndGrantRollbackAndResponseIs503")
    void whenGrantMutationFails_thenAuditRowsAndGrantRollbackAndResponseIs503() {
        AclAuditOperation operation = operation(COMPANY_A, "transaction-grant-failure");
        AclAuditEvent event = event(operation, AclAuditOutcome.SUCCESS, UUID.randomUUID());

        assertThatThrownBy(() -> auditService.recordWithMutation(operation, List.of(event), () -> {
            insertGrant(COMPANY_A, RESOURCE, SUBJECT);
            throw new IllegalStateException("grant mutation failed");
        }))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(503));

        assertThat(operationCount("transaction-grant-failure")).isZero();
        assertThat(eventCount(operation.operationId())).isZero();
        assertThat(grantCount(COMPANY_A, RESOURCE)).isZero();
    }

    @Test
    @DisplayName("whenOperationPersistenceFails_thenNoLocalAuditRowRemainsAndResponseIs503")
    void whenOperationPersistenceFails_thenNoLocalAuditRowRemainsAndResponseIs503() {
        UUID missingCompany = UUID.fromString("e1000000-0000-4000-8000-000000000099");
        AclAuditOperation operation = operation(missingCompany, "transaction-operation-failure");
        AclAuditEvent event = event(operation, AclAuditOutcome.SUCCESS, UUID.randomUUID());

        assertThatThrownBy(() -> auditService.recordWithMutation(operation, List.of(event), () -> { }))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(503));

        assertThat(operationCount("transaction-operation-failure")).isZero();
        assertThat(eventCount(operation.operationId())).isZero();
    }

    @Test
    @DisplayName("whenChildPersistenceFails_thenGrantMutationRollsBackWithNoNewOperationOrEvent")
    void whenChildPersistenceFails_thenGrantMutationRollsBackWithNoNewOperationOrEvent() {
        UUID duplicateEventId = UUID.randomUUID();
        AclAuditOperation first = operation(COMPANY_A, "transaction-child-seed");
        AclAuditEvent firstEvent = event(first, AclAuditOutcome.SUCCESS, duplicateEventId);
        auditService.record(first, List.of(firstEvent));

        AclAuditOperation second = operation(COMPANY_A, "transaction-child-failure");
        AclAuditEvent duplicateEvent = event(second, AclAuditOutcome.SUCCESS, duplicateEventId);
        AtomicInteger mutationCount = new AtomicInteger();

        assertThatThrownBy(() -> auditService.recordWithMutation(second, List.of(duplicateEvent), () -> {
            insertGrant(COMPANY_A, RESOURCE, SUBJECT);
            mutationCount.incrementAndGet();
        }))
                .isInstanceOf(BaseException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(503));

        assertThat(mutationCount).hasValue(1);
        assertThat(operationCount("transaction-child-failure")).isZero();
        assertThat(eventCount(second.operationId())).isZero();
        assertThat(grantCount(COMPANY_A, RESOURCE)).isZero();
    }

    @Test
    @DisplayName("whenChildUsesAnotherCompany_thenCompositeForeignKeyRejectsAndPersistsZeroRow")
    void whenChildUsesAnotherCompany_thenCompositeForeignKeyRejectsAndPersistsZeroRow() {
        AclAuditOperation operation = operation(COMPANY_A, "transaction-cross-tenant");
        AclAuditEvent event = event(operation, AclAuditOutcome.SUCCESS, UUID.randomUUID());
        auditService.record(operation, List.of(event));

        UUID crossTenantEvent = UUID.randomUUID();
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO acl_audit_event (event_id, operation_id, company_id, event_action, "
                        + "subject_type, subject_id, previous_level, new_level, outcome, occurred_at, "
                        + "subject_metadata, retention_until) VALUES (?, ?, ?, 'GRANT_UPDATED', "
                        + "'COMPANY_USER', ?, 1, 2, 'SUCCESS', ?, '{}'::jsonb, ?)",
                crossTenantEvent, operation.operationId(), COMPANY_B, SUBJECT,
                OCCURRED_AT.atOffset(java.time.ZoneOffset.UTC),
                OCCURRED_AT.atZone(java.time.ZoneOffset.UTC).plusYears(7).toOffsetDateTime()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE event_id = ? AND company_id = ?",
                Integer.class, crossTenantEvent, COMPANY_B)).isZero();
    }

    @Test
    @DisplayName("whenRejectedRecorded_thenAuditOnlyRowsCommitWithoutGrant")
    void whenRejectedRecorded_thenAuditOnlyRowsCommitWithoutGrant() {
        AclAuditOperation operation = new AclAuditOperation(
                UUID.randomUUID(), COMPANY_A, ACTOR, ResourceType.DOCUMENT, RESOURCE,
                AclOperationAction.GRANT_REPLACE, AclAuditOutcome.REJECTED, OCCURRED_AT, UUID.randomUUID(),
                false, "transaction-rejected", HASH, HASH, "EVERYONE_CONFIRMATION_REQUIRED");
        AclAuditEvent event = AclAuditEvent.of(
                UUID.randomUUID(), operation.operationId(), COMPANY_A, AclEventAction.EVERYONE_EXPOSE,
                AclAuditEvent.Subject.everyone(), null, null, AclAuditOutcome.REJECTED, OCCURRED_AT,
                AclAuditEvent.SubjectMetadata.none());
        AtomicInteger mutationCount = new AtomicInteger();

        auditService.recordWithMutation(operation, List.of(event), () -> mutationCount.incrementAndGet());

        assertThat(mutationCount).hasValue(0);
        assertThat(operationCount("transaction-rejected")).isOne();
        assertThat(eventCount(operation.operationId())).isOne();
        assertThat(grantCount(COMPANY_A, RESOURCE)).isZero();
    }

    /**
     * SEC-24, last clause: the audit failure leaves a <em>secondary</em> log line
     * {@code acl_audit_secondary outcome=FAILED}, and that line is best-effort - it is emitted after
     * the transaction has already failed and must not change the answer, and it must not be the place
     * where a secret is written down.
     *
     * <p>Non-vacuity: the log is captured from the real {@code AclAuditServiceImpl} logger with a
     * Logback {@code ListAppender}, and the test requires the line to be <em>present</em> first. An
     * implementation that swallowed the audit failure silently, or that logged the cause, the
     * payload or the request body, fails here: the line is missing, or the anti-PII contract of
     * {@link DeniedProjectionAssert#assertDeniedLogIsClean} trips on the leaked marker.</p>
     */
    @Test
    @DisplayName("whenAuditFails_thenSecondaryLogIsEmittedBestEffortAndCarriesNoPii")
    void whenAuditFails_thenSecondaryLogIsEmittedBestEffortAndCarriesNoPii() {
        UUID missingCompany = UUID.fromString("e1000000-0000-4000-8000-000000000098");
        AclAuditOperation operation = operation(missingCompany, "transaction-secondary-log");
        AclAuditEvent event = event(operation, AclAuditOutcome.SUCCESS, UUID.randomUUID());

        Logger auditLogger = (Logger) LoggerFactory.getLogger(AclAuditServiceImpl.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        auditLogger.addAppender(appender);
        try {
            assertThatThrownBy(() -> auditService.recordWithMutation(operation, List.of(event), () -> {
                insertGrant(COMPANY_A, RESOURCE, SUBJECT);
            }))
                    .isInstanceOf(BaseException.class)
                    .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(503));
        } finally {
            auditLogger.detachAppender(appender);
            appender.stop();
        }

        String secondary = List.copyOf(appender.list).stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(message -> message.startsWith("acl_audit_secondary"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("the audit failure must leave a secondary log line; captured: "
                        + List.copyOf(appender.list)));

        assertThat(secondary).contains("outcome=FAILED").contains("operationId=" + operation.operationId());
        // Best-effort means the answer is unchanged: the primary error is still the 503 above and no
        // local row survived, so the log line is an observability artefact, never a second decision.
        assertThat(operationCount("transaction-secondary-log")).isZero();
        assertThat(eventCount(operation.operationId())).isZero();
        assertThat(grantCount(COMPANY_A, RESOURCE)).isZero();
        DeniedProjectionAssert.assertDeniedLogIsClean(secondary, FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
    }

    private AclAuditOperation operation(UUID companyId, String key) {
        return new AclAuditOperation(
                UUID.randomUUID(), companyId, ACTOR, ResourceType.DOCUMENT, RESOURCE,
                AclOperationAction.GRANT_REPLACE, AclAuditOutcome.SUCCESS, OCCURRED_AT, UUID.randomUUID(),
                false, key, HASH, HASH, null);
    }

    private AclAuditEvent event(AclAuditOperation operation, AclAuditOutcome outcome, UUID eventId) {
        return AclAuditEvent.of(
                eventId, operation.operationId(), operation.companyId(), AclEventAction.GRANT_UPDATED,
                AclAuditEvent.Subject.companyUser(SUBJECT), PermissionLevel.READ, PermissionLevel.WRITE,
                outcome, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none());
    }

    private void insertGrant(UUID companyId, UUID resourceId, UUID subjectId) {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_user_id, level) "
                        + "VALUES (?, 'DOCUMENT', ?, ?, 1)",
                companyId, resourceId, subjectId);
    }

    private Integer operationCount(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                Integer.class, COMPANY_A, key);
    }

    private Integer eventCount(UUID operationId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE operation_id = ?", Integer.class, operationId);
    }

    private Integer grantCount(UUID companyId, UUID resourceId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_id = ?",
                Integer.class, companyId, resourceId);
    }

    private void insertCompany(UUID id, String legalName, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                id, legalName, legalName, document, slug, legalName.toLowerCase().replace(' ', '.')
                        + "@example.invalid");
    }
}
