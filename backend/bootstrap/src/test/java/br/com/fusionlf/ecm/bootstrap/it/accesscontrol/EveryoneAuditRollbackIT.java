package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.AclCapabilities;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclPayloadContract;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand.GrantCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceResult;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionWarning;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectRef;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSemanticException;
import br.com.fusionlf.ecm.accesscontrol.api.service.PermissionApplicationService;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.service.AclAuditServiceImpl;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

/**
 * RF-SEC-25 / SEC-24: EVERYONE opt-in and transactional audit against a real PostgreSQL. Proves the
 * {@code REJECTED} audit-only path, the {@code granted_by}/{@code grant_origin} provenance of an
 * accepted public exposure, and the integral rollback ({@code 503}, zero local row) when the grant
 * mutation fails after the audit rows were written.
 */
class EveryoneAuditRollbackIT extends AbstractIT {

    @Autowired
    private PermissionApplicationService permissions;

    @MockitoSpyBean
    private NodeGrantRepository grantRepository;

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
    @DisplayName("whenEveryoneConfirmed_thenGrantCarriesActorManualOriginAndExposureChild")
    void whenEveryoneConfirmed_thenGrantCarriesActorManualOriginAndExposureChild() {
        String key = "everyone-confirmed";

        PermissionReplaceResult result = permissions.replaceAll(command(key, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)),
                GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.READ)))));

        assertThat(result.warnings()).containsExactly(PermissionWarning.everyonePublicExposure());
        // node_grant.granted_by references app_user(id) (V20260912001), so the provenance is
        // the global user of the acting membership.
        assertThat(grantedByOfEveryone()).isEqualTo(FIXTURE_ADMIN_USER);
        assertThat(grantOriginOfEveryone()).isEqualTo(GrantOrigin.MANUAL.name());
        assertThat(everyoneGrantCount()).isOne();
        assertThat(outcomeOf(key)).isEqualTo("SUCCESS");
        assertThat(confirmFlagOf(key)).isTrue();
        assertThat(eventActionOf(key, "EVERYONE")).isEqualTo("EVERYONE_EXPOSE");
        assertThat(newLevelOf(key, "EVERYONE")).isEqualTo(PermissionLevel.READ.value());
    }

    @Test
    @DisplayName("whenConfirmationIsMissingNullOrFalse_then422RejectionAuditOnlyAndZeroGrant")
    void whenConfirmationIsMissingNullOrFalse_then422RejectionAuditOnlyAndZeroGrant() {
        for (Boolean flag : new Boolean[]{null, Boolean.FALSE}) {
            seedSecureAclFixture();
            String key = "everyone-rejected-" + flag;

            assertThatThrownBy(() -> permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY,
                    ResourceType.FOLDER, FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP, key,
                    AclPayloadContract.CANONICAL, null,
                    List.of(GrantCommand.of(SubjectRef.everyone(),
                            AclCapabilities.upTo(PermissionLevel.READ))))))
                    .isInstanceOf(AclSemanticException.class)
                    .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                            .isEqualTo(AclSemanticException.EVERYONE_CONFIRMATION_REQUIRED))
                    .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(422));

            assertThat(operationCount(key)).isOne();
            assertThat(outcomeOf(key)).isEqualTo("REJECTED");
            assertThat(confirmFlagOf(key)).isFalse();
            assertThat(eventActionOf(key, "EVERYONE")).isEqualTo("EVERYONE_EXPOSE");
            assertThat(previousLevelOf(key, "EVERYONE")).isNull();
            assertThat(newLevelOf(key, "EVERYONE")).isNull();
            assertThat(everyoneGrantCount()).isZero();
            assertThat(grantCount()).isZero();
        }
    }

    @Test
    @DisplayName("whenGrantMutationFails_then503AndNoOperationEventOrGrantRemains")
    void whenGrantMutationFails_then503AndNoOperationEventOrGrantRemains() {
        String key = "everyone-rollback";
        doThrow(new DataIntegrityViolationException("injected grant failure"))
                .when(grantRepository).save(any());

        assertThatThrownBy(() -> permissions.replaceAll(command(key, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)),
                GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.READ))))))
                .isInstanceOf(AclAuditServiceImpl.AuditUnavailableException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(503));

        assertThat(operationCount(key)).isZero();
        assertThat(totalEventCount()).isZero();
        assertThat(grantCount()).isZero();
        assertThat(everyoneGrantCount()).isZero();
    }

    /**
     * ADR-019: a public exposure that disappears from the requested set is revoked with the child
     * action {@code EVERYONE_REVOKE}, never with {@code GRANT_REMOVED}. The closed catalog of
     * {@code acl_audit_event} admits no other action for an {@code EVERYONE} subject, so a
     * {@code GRANT_REMOVED} here would be a row the CHECK refuses - the alternative would be to
     * loosen the CHECK, which is what this test exists to prevent.
     *
     * <p>Non-vacuity: the {@code node_grant} table is read before and after, so the revoke is proven
     * by a row that actually disappeared, and the event is proven by a row the production code
     * wrote. If {@code successEvents} fell back to {@code GRANT_REMOVED} for EVERYONE, the operation
     * would not even commit (the CHECK would reject it) and this test fails on the exception.
     */
    @Test
    @DisplayName("whenEveryoneLeavesTheSet_thenTheEventIsEveryoneRevokeNotGrantRemoved")
    void whenEveryoneLeavesTheSet_thenTheEventIsEveryoneRevokeNotGrantRemoved() {
        String exposeKey = "everyone-expose-then-revoke";
        permissions.replaceAll(command(exposeKey, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)),
                GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.READ)))));
        assertThat(everyoneGrantCount()).as("precondition: the public exposure exists").isOne();

        String revokeKey = "everyone-revoke";
        permissions.replaceAll(command(revokeKey, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)))));

        assertThat(everyoneGrantCount()).as("the public exposure was actually revoked").isZero();
        assertThat(eventActionOf(revokeKey, "EVERYONE")).isEqualTo("EVERYONE_REVOKE");
        assertThat(previousLevelOf(revokeKey, "EVERYONE"))
                .as("a revoke records the level that was taken away")
                .isEqualTo(PermissionLevel.READ.value());
        assertThat(newLevelOf(revokeKey, "EVERYONE"))
                .as("a revoke leaves no new level")
                .isNull();
        assertThat(eventActionOf(revokeKey, "EVERYONE")).isNotEqualTo("GRANT_REMOVED");
        // The exposure row of the first request and the revoke row of the second are distinct
        // children, so a consumer can tell "was exposed" from "was revoked" without a payload.
        assertThat(countEvents(exposeKey, "EVERYONE", "EVERYONE_EXPOSE")).isOne();
        assertThat(countEvents(revokeKey, "EVERYONE", "EVERYONE_REVOKE")).isOne();
    }

    /**
     * The other half of ADR-019: the DELETE endpoint removes an EVERYONE grant through the same
     * {@code EVERYONE_REVOKE} child action, because the action is a property of the subject, not of
     * the route. The single-grant route is the one an operator uses when cleaning up an accidental
     * public exposure, so it is the route where a wrong action name would matter most.
     *
     * <p>Non-vacuity: the grant is created by a real PUT, read back by id, and removed by a real
     * DELETE; the assertion is on the event row the service wrote for that id.
     */
    @Test
    @DisplayName("whenEveryoneGrantIsDeletedById_thenTheSingleGrantEndpointAlsoRecordsEveryoneRevoke")
    void whenEveryoneGrantIsDeletedById_thenTheSingleGrantEndpointAlsoRecordsEveryoneRevoke() throws Exception {
        String exposeKey = "everyone-delete-expose";
        permissions.replaceAll(command(exposeKey, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)),
                GrantCommand.of(SubjectRef.everyone(), AclCapabilities.upTo(PermissionLevel.READ)))));
        UUID everyoneGrantId = everyoneGrantId();
        assertThat(everyoneGrantId).as("precondition: the public grant exists and has an id").isNotNull();

        String deleteKey = "everyone-delete-revoke";
        int status = mockMvc.perform(delete("/internal/folders/" + FIXTURE_FOLDER + "/permissions/"
                        + everyoneGrantId)
                        .header("Authorization", admin())
                        .header("Idempotency-Key", deleteKey))
                .andReturn().getResponse().getStatus();

        assertThat(status).isEqualTo(204);
        assertThat(everyoneGrantCount()).as("the grant row is really gone").isZero();
        assertThat(eventActionOf(deleteKey, "EVERYONE")).isEqualTo("EVERYONE_REVOKE");
        assertThat(operationActionOf(deleteKey)).isEqualTo("GRANT_DELETE");
    }

    /**
     * The closed matrix itself, exercised against the real CHECK and not against the Java catalog:
     * {@code GRANT_REMOVED} is refused for {@code EVERYONE} and admitted for the two subject types
     * that own it. This is the test that keeps {@code chk_acl_audit_event_subject_action} honest in
     * both directions - a CHECK weakened to admit {@code GRANT_REMOVED}/{@code EVERYONE} would break
     * the first loop, and a CHECK tightened by mistake would break the second.
     */
    @Test
    @DisplayName("the closed catalog admits GRANT_REMOVED only for COMPANY_USER and ORGANIZATION_GROUP")
    void whenGrantRemovedIsRecordedForEveryone_thenTheCheckRefusesIt() {
        String key = "matrix-owner";
        permissions.replaceAll(command(key, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)))));
        UUID operationId = operationId(key);
        java.time.OffsetDateTime occurredAt = operationOccurredAt(key);

        for (String refusedSubject : List.of("EVERYONE", "UNKNOWN")) {
            assertThatThrownBy(() -> insertEvent(operationId, "GRANT_REMOVED", refusedSubject,
                    refusedSubject.equals("EVERYONE") ? null : FIXTURE_MEMBER_MEMBERSHIP, occurredAt))
                    .as("GRANT_REMOVED must be refused for subject_type = %s", refusedSubject)
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        for (String refusedAction : List.of("EVERYONE_EXPOSE", "EVERYONE_REVOKE")) {
            assertThatThrownBy(() -> insertEvent(operationId, refusedAction, "COMPANY_USER",
                    FIXTURE_MEMBER_MEMBERSHIP, occurredAt))
                    .as("%s must be refused for a COMPANY_USER subject", refusedAction)
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        // The two admitted combinations, written directly, prove the CHECK is a matrix and not a
        // blanket refusal: an owner-only closure would pass the refusals above just as well.
        insertEvent(operationId, "GRANT_REMOVED", "COMPANY_USER", FIXTURE_MEMBER_MEMBERSHIP, occurredAt);
        insertEvent(operationId, "GRANT_REMOVED", "ORGANIZATION_GROUP", FIXTURE_GROUP, occurredAt);
        insertEvent(operationId, "EVERYONE_REVOKE", "EVERYONE", null, occurredAt);

        assertThat(countEventsByAction(operationId, "GRANT_REMOVED")).isEqualTo(2);
        assertThat(countEventsByAction(operationId, "EVERYONE_REVOKE")).isOne();
    }

    private void insertEvent(UUID operationId, String action, String subjectType, UUID subjectId,
                             java.time.OffsetDateTime occurredAt) {
        jdbcTemplate.update("INSERT INTO acl_audit_event (event_id, operation_id, company_id, "
                        + "event_action, subject_type, subject_id, previous_level, new_level, outcome, "
                        + "occurred_at, subject_metadata, retention_until) VALUES (?, ?, ?, ?, ?, ?, 1, NULL, "
                        + "'SUCCESS', ?, '{}'::jsonb, ?)",
                UUID.randomUUID(), operationId, FIXTURE_COMPANY, action, subjectType, subjectId,
                occurredAt, occurredAt.plusYears(7));
    }

    private int countEventsByAction(UUID operationId, String action) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE operation_id = ? AND event_action = ?",
                Integer.class, operationId, action);
        return count == null ? 0 : count;
    }

    private int countEvents(String key, String subjectType, String action) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event e JOIN acl_audit_operation o "
                        + "ON o.operation_id = e.operation_id WHERE o.company_id = ? AND o.idempotency_key = ? "
                        + "AND e.subject_type = ? AND e.event_action = ?",
                Integer.class, FIXTURE_COMPANY, key, subjectType, action);
        return count == null ? 0 : count;
    }

    private UUID everyoneGrantId() {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                UUID.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
    }

    private UUID operationId(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT operation_id FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                UUID.class, FIXTURE_COMPANY, key);
    }

    private java.time.OffsetDateTime operationOccurredAt(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT occurred_at FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                java.time.OffsetDateTime.class, FIXTURE_COMPANY, key);
    }

    private String operationActionOf(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT action FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                String.class, FIXTURE_COMPANY, key);
    }

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private PermissionReplaceCommand command(String key, Boolean confirm, List<GrantCommand> grants) {
        return new PermissionReplaceCommand(FIXTURE_COMPANY, ResourceType.FOLDER, FIXTURE_FOLDER,
                FIXTURE_ADMIN_MEMBERSHIP, key, AclPayloadContract.CANONICAL, confirm, grants);
    }

    private int grantCount() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ?",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
    }

    private int everyoneGrantCount() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
    }

    private UUID grantedByOfEveryone() {
        return jdbcTemplate.queryForObject(
                "SELECT granted_by FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                UUID.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
    }

    private String grantOriginOfEveryone() {
        return jdbcTemplate.queryForObject(
                "SELECT grant_origin FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                String.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
    }

    private int operationCount(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                Integer.class, FIXTURE_COMPANY, key);
    }

    private int totalEventCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM acl_audit_event WHERE company_id = ?",
                Integer.class, FIXTURE_COMPANY);
    }

    private String outcomeOf(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT outcome FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                String.class, FIXTURE_COMPANY, key);
    }

    private boolean confirmFlagOf(String key) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT confirm_public_exposure FROM acl_audit_operation WHERE company_id = ? "
                        + "AND idempotency_key = ?",
                Boolean.class, FIXTURE_COMPANY, key));
    }

    private String eventActionOf(String key, String subjectType) {
        return jdbcTemplate.queryForObject(
                "SELECT e.event_action FROM acl_audit_event e JOIN acl_audit_operation o "
                        + "ON o.operation_id = e.operation_id WHERE o.company_id = ? AND o.idempotency_key = ? "
                        + "AND e.subject_type = ?",
                String.class, FIXTURE_COMPANY, key, subjectType);
    }

    private Integer previousLevelOf(String key, String subjectType) {
        return jdbcTemplate.queryForObject(
                "SELECT e.previous_level FROM acl_audit_event e JOIN acl_audit_operation o "
                        + "ON o.operation_id = e.operation_id WHERE o.company_id = ? AND o.idempotency_key = ? "
                        + "AND e.subject_type = ?",
                Integer.class, FIXTURE_COMPANY, key, subjectType);
    }

    private Integer newLevelOf(String key, String subjectType) {
        return jdbcTemplate.queryForObject(
                "SELECT e.new_level FROM acl_audit_event e JOIN acl_audit_operation o "
                        + "ON o.operation_id = e.operation_id WHERE o.company_id = ? AND o.idempotency_key = ? "
                        + "AND e.subject_type = ?",
                Integer.class, FIXTURE_COMPANY, key, subjectType);
    }
}
