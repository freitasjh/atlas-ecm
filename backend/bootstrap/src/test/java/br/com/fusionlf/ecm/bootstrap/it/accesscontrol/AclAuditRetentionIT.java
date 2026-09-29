package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.AclCapabilities;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclPayloadContract;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand.GrantCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectRef;
import br.com.fusionlf.ecm.accesscontrol.api.service.PermissionApplicationService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RF-SEC-27 / RNF-18 - durable audit with a 7-year retention and no automatic purge.
 *
 * <p>SEC-27 is the durability half of the audit contract: {@code acl_audit_operation} and
 * {@code acl_audit_event} live in the access-control schema, every row is retained for 7 years from
 * its own {@code occurred_at}, and nothing purges them. The retention rule is not a convention
 * honoured by the service: the migration installs the CHECK
 * {@code retention_until = occurred_at + INTERVAL '7 years'} on <em>both</em> tables, so a wrong
 * retention is rejected by PostgreSQL even if a caller computed it wrongly.</p>
 *
 * <p><strong>How each test can fail.</strong> They are not tautologies over rows the test itself
 * inserted:</p>
 * <ul>
 *   <li>{@link #whenOperationCommits_thenRetentionUntilIsExactlyOccurredAtPlusSevenYearsOnBothTables()}
 *       reads the retention written by the <em>production</em> service from a request the test only
 *       issued. Delete the 7-year computation from
 *       {@code AclAuditOperation#retentionUntil} and this fails, because the CHECK would refuse the
 *       insert instead of silently storing a wrong window.</li>
 *   <li>{@link #whenRetentionUntilIsNotSevenYears_thenTheCheckRejectsTheRow()} is the mutation proof
 *       of that CHECK: it is the same row, with the window moved by one year, and the assertion is
 *       that PostgreSQL refuses it. Weaken the CHECK to {@code retention_until &gt;= occurred_at} and
 *       this test fails on the missing {@code DataIntegrityViolationException}.</li>
 *   <li>{@link #whenGrantsAreReplacedAndDeleted_thenNoAuditRowIsPurgedAndNoneIsAlreadyExpired()}
 *       runs a real replace and a real delete and then proves the audit count only grew. Introduce a
 *       retention job, a TTL or an {@code ON DELETE CASCADE} from {@code node_grant} and the growth
 *       assertion or the "nothing already expired" assertion breaks.</li>
 *   <li>{@link #whenSubjectMetadataCarriesAPiiKey_thenTheCheckRejectsTheRow()} is the storage-level
 *       half of SEC-19: the durable copy of the audit may not become a PII store, so the metadata
 *       CHECK is exercised with a real e-mail key.</li>
 * </ul>
 */
class AclAuditRetentionIT extends AbstractIT {

    private static final int RETENTION_YEARS = 7;
    private static final String SUBJECT = "COMPANY_USER";

    @Autowired
    private PermissionApplicationService permissions;

    @BeforeEach
    void seedFixture() {
        seedSecureAclFixture();
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP,
                List.of("COMPANY_ADMIN"));
    }

    @AfterEach
    void clearTenantContext() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("RF-SEC-27: the service writes retention_until = occurred_at + 7 years on the operation and on every event")
    void whenOperationCommits_thenRetentionUntilIsExactlyOccurredAtPlusSevenYearsOnBothTables() {
        String key = "retention-window";
        permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY, ResourceType.FOLDER,
                FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP, key, AclPayloadContract.CANONICAL, false,
                List.of(GrantCommand.of(SubjectRef.ofUser(FIXTURE_MEMBER_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.READ)))));

        Integer operations = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                Integer.class, FIXTURE_COMPANY, key);
        Integer events = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event e JOIN acl_audit_operation o "
                        + "ON o.operation_id = e.operation_id WHERE o.company_id = ? AND o.idempotency_key = ?",
                Integer.class, FIXTURE_COMPANY, key);
        assertThat(operations).isOne();
        assertThat(events).isOne();

        // The window is measured against each row's own occurred_at, not against "now": a service
        // that computed retention from the wall clock would drift by the request latency and this
        // equality would break, which is the point.
        assertThat(rowsOffMandate("acl_audit_operation", key))
                .as("the operation row must satisfy the exact 7-year mandate")
                .isZero();
        assertThat(rowsOffMandate("acl_audit_event", key))
                .as("the event row must satisfy the exact 7-year mandate")
                .isZero();
    }

    @Test
    @DisplayName("RF-SEC-27: a retention window that is not exactly 7 years is rejected by PostgreSQL on both tables")
    void whenRetentionUntilIsNotSevenYears_thenTheCheckRejectsTheRow() {
        String key = "retention-check";
        permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY, ResourceType.FOLDER,
                FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP, key, AclPayloadContract.CANONICAL, false,
                List.of(GrantCommand.of(SubjectRef.ofUser(FIXTURE_MEMBER_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.READ)))));
        OffsetDateTime occurredAt = operationOccurredAt(key);
        UUID operationId = operationId(key);

        // One year short of the mandate: positive, non-null, in the future - and still refused,
        // because the contract is an exact window, not a minimum one.
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO acl_audit_event (event_id, operation_id, company_id, event_action, "
                        + "subject_type, subject_id, previous_level, new_level, outcome, occurred_at, "
                        + "subject_metadata, retention_until) VALUES (?, ?, ?, 'GRANT_UPDATED', ?, ?, 1, 2, "
                        + "'SUCCESS', ?, '{}'::jsonb, ?)",
                UUID.randomUUID(), operationId, FIXTURE_COMPANY, SUBJECT, FIXTURE_MEMBER_MEMBERSHIP,
                occurredAt, occurredAt.plusYears(RETENTION_YEARS - 1)))
                .as("the event CHECK must refuse a 6-year retention window")
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE acl_audit_operation SET retention_until = occurred_at + INTERVAL '1 year' "
                        + "WHERE operation_id = ?", operationId))
                .as("the operation CHECK must refuse a 1-year retention window")
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(rowsOffMandate("acl_audit_operation", key))
                .as("both refused writes must have left the committed window untouched")
                .isZero();
    }

    @Test
    @DisplayName("RF-SEC-27: a replace and a delete never purge an audit row and nothing is already expired")
    void whenGrantsAreReplacedAndDeleted_thenNoAuditRowIsPurgedAndNoneIsAlreadyExpired() {
        String firstKey = "retention-no-purge-replace";
        permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY, ResourceType.FOLDER,
                FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP, firstKey, AclPayloadContract.CANONICAL, false,
                List.of(
                        GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                                AclCapabilities.upTo(PermissionLevel.MANAGE)),
                        GrantCommand.of(SubjectRef.ofUser(FIXTURE_MEMBER_MEMBERSHIP),
                                AclCapabilities.upTo(PermissionLevel.READ)))));
        int operationsAfterReplace = totalOperationCount();

        // A second replace that drops one grant: the grant row disappears, the audit row must not.
        permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY, ResourceType.FOLDER,
                FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP, "retention-no-purge-replace-2",
                AclPayloadContract.CANONICAL, false,
                List.of(GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)))));
        assertThat(totalOperationCount())
                .as("every replace appends an operation; none is rewritten or removed")
                .isEqualTo(operationsAfterReplace + 1);

        // Deleting the whole node's grant set is the strongest purge pressure a single request can
        // apply: a cascade from node_grant into the audit would empty the table here.
        permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY, ResourceType.FOLDER,
                FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP, "retention-no-purge-empty",
                AclPayloadContract.CANONICAL, false, List.of()));
        assertThat(grantCountForNode())
                .as("precondition: the node really has no grant left to delete")
                .isZero();

        assertThat(totalOperationCount())
                .as("a seven-year retention means no grant operation may ever be purged")
                .isEqualTo(operationsAfterReplace + 2);
        assertThat(expiredOperationCount()).isZero();
        assertThat(expiredEventCount()).isZero();
        assertThat(minRetentionDays())
                .as("no row may already be past its retention window")
                .isGreaterThan(0L);
    }

    @Test
    @DisplayName("RF-SEC-19/RNF-19: the durable audit refuses PII keys in subject_metadata")
    void whenSubjectMetadataCarriesAPiiKey_thenTheCheckRejectsTheRow() {
        String key = "retention-metadata-pii";
        permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY, ResourceType.FOLDER,
                FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP, key, AclPayloadContract.CANONICAL, false,
                List.of(GrantCommand.of(SubjectRef.ofUser(FIXTURE_MEMBER_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.READ)))));
        UUID operationId = operationId(key);
        OffsetDateTime occurredAt = operationOccurredAt(key);

        for (String piiKey : List.of("email", "name", "path", "password", "secret", "token", "payload")) {
            String metadata = "{\"" + piiKey + "\":\"acl-fixture@example.invalid\"}";
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "INSERT INTO acl_audit_event (event_id, operation_id, company_id, event_action, "
                            + "subject_type, subject_id, previous_level, new_level, outcome, occurred_at, "
                            + "subject_metadata, retention_until) VALUES (?, ?, ?, 'GRANT_UPDATED', ?, ?, "
                            + "1, 2, 'SUCCESS', ?, ?::jsonb, ?)",
                    UUID.randomUUID(), operationId, FIXTURE_COMPANY, SUBJECT, FIXTURE_MEMBER_MEMBERSHIP,
                    occurredAt, metadata, occurredAt.plusYears(RETENTION_YEARS)))
                    .as("subject_metadata must not accept the PII key '%s'", piiKey)
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        // A non-PII metadata object is still accepted, so the control is a key blacklist and not a
        // blanket refusal of every metadata payload.
        jdbcTemplate.update("INSERT INTO acl_audit_event (event_id, operation_id, company_id, "
                        + "event_action, subject_type, subject_id, previous_level, new_level, outcome, "
                        + "occurred_at, subject_metadata, retention_until) VALUES (?, ?, ?, "
                        + "'GRANT_UPDATED', ?, ?, 1, 2, 'SUCCESS', ?, ?::jsonb, ?)",
                UUID.randomUUID(), operationId, FIXTURE_COMPANY, SUBJECT, FIXTURE_MEMBER_MEMBERSHIP,
                occurredAt, "{\"grant_id\":\"" + UUID.randomUUID() + "\",\"inherited\":false}",
                occurredAt.plusYears(RETENTION_YEARS));

        assertThat(eventCountForOperation(operationId)).isEqualTo(2);
    }

    /**
     * Counts the rows of {@code table} that do not satisfy the retention mandate
     * {@code retention_until = occurred_at + INTERVAL '7 years'}.
     *
     * <p>B8.2 (measurement correction, not a relaxation): the first version of this assertion
     * compared {@code EXTRACT(EPOCH FROM (retention_until - occurred_at - INTERVAL '7 years'))}
     * against zero and read {@code 21600.0} - exactly 6h - on a row byte-identical to the mandate.
     * The cause is the metric, not the data: {@code EXTRACT(EPOCH FROM interval)} justifies months
     * at 30 days, so 7 years (84 months) normalises to 2.520 days while 84 <em>calendar</em> months
     * over this window is 2.557 days, and the mixed day/month normalisation collapses the leap-day
     * difference into a 6h artefact. PostgreSQL's own
     * {@code occurred_at + INTERVAL '7 years'} returns exactly the stored {@code retention_until} and
     * the CHECK {@code chk_*_retention_until} admits every insert, so the product is correct - the
     * reading was the defect. The assertion now uses the <em>same expression the CHECK enforces</em>
     * ({@code IS DISTINCT FROM}) and additionally pins the window inside the 2.555-2.558-day band a
     * 7-year mandate must occupy, so a 0-day or a 1.000-day window still fails it.</p>
     */
    private int rowsOffMandate(String table, String key) {
        String sql = table.equals("acl_audit_event")
                ? "SELECT COUNT(*) FROM acl_audit_event t JOIN acl_audit_operation o "
                + "ON o.operation_id = t.operation_id WHERE o.company_id = ? AND o.idempotency_key = ? "
                + "AND (t.retention_until IS DISTINCT FROM (t.occurred_at + INTERVAL '7 years') "
                + "OR (t.retention_until - t.occurred_at) < INTERVAL '2555 days' "
                + "OR (t.retention_until - t.occurred_at) > INTERVAL '2558 days')"
                : "SELECT COUNT(*) FROM acl_audit_operation t WHERE t.company_id = ? "
                + "AND t.idempotency_key = ? "
                + "AND (t.retention_until IS DISTINCT FROM (t.occurred_at + INTERVAL '7 years') "
                + "OR (t.retention_until - t.occurred_at) < INTERVAL '2555 days' "
                + "OR (t.retention_until - t.occurred_at) > INTERVAL '2558 days')";
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, FIXTURE_COMPANY, key);
        return count == null ? 0 : count;
    }

    private OffsetDateTime operationOccurredAt(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT occurred_at FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                OffsetDateTime.class, FIXTURE_COMPANY, key);
    }

    private UUID operationId(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT operation_id FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                UUID.class, FIXTURE_COMPANY, key);
    }

    private int totalOperationCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ?",
                Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }

    private int grantCountForNode() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ?",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
        return count == null ? 0 : count;
    }

    private int expiredOperationCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND retention_until <= CURRENT_TIMESTAMP",
                Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }

    private int expiredEventCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE company_id = ? AND retention_until <= CURRENT_TIMESTAMP",
                Integer.class, FIXTURE_COMPANY);
        return count == null ? 0 : count;
    }

    private long minRetentionDays() {
        Long days = jdbcTemplate.queryForObject(
                "SELECT COALESCE(MIN(EXTRACT(EPOCH FROM (retention_until - CURRENT_TIMESTAMP)) / 86400), 0) "
                        + "FROM acl_audit_operation WHERE company_id = ?",
                Long.class, FIXTURE_COMPANY);
        return days == null ? 0L : days;
    }

    private int eventCountForOperation(UUID operationId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE operation_id = ?", Integer.class, operationId);
        return count == null ? 0 : count;
    }
}
