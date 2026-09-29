package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.AclCapabilities;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclPayloadContract;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand.GrantCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceResult;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectRef;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclPayloadException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSemanticException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.IdempotencyKeyReusedException;
import br.com.fusionlf.ecm.accesscontrol.api.service.PermissionApplicationService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RF-SEC-26 / RNF-17: idempotency of the single permission application service against a real
 * PostgreSQL. Precedence under test: {@code 400} never reserves, semantic {@code 422} reserves and
 * replays the same status, same key + different fingerprint is {@code 409}, and a key occupied by
 * a {@code REJECTED} operation refuses a new valid request.
 */
class AclAuditIdempotencyIT extends AbstractIT {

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
    @DisplayName("whenSameKeyAndSameFingerprint_thenReplaysWithoutNewAuditRowOrMutation")
    void whenSameKeyAndSameFingerprint_thenReplaysWithoutNewAuditRowOrMutation() {
        String key = "idem-same-fingerprint";
        List<GrantCommand> grants = List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)),
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_MEMBER_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.READ)));

        PermissionReplaceResult first = permissions.replaceAll(command(key, true, grants));
        UUID firstGrantId = grantId(FIXTURE_MEMBER_MEMBERSHIP);
        PermissionReplaceResult replay = permissions.replaceAll(command(key, true, grants));

        assertThat(first.replayed()).isFalse();
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.grants()).hasSameSizeAs(first.grants());
        assertThat(operationCount(key)).isOne();
        assertThat(eventCount(key)).isEqualTo(2);
        assertThat(grantId(FIXTURE_MEMBER_MEMBERSHIP)).isEqualTo(firstGrantId);
        assertThat(grantCount(FIXTURE_FOLDER)).isEqualTo(2);
    }

    @Test
    @DisplayName("whenSameKeyDifferentFingerprint_then409WithoutNewAuditRowOrMutation")
    void whenSameKeyDifferentFingerprint_then409WithoutNewAuditRowOrMutation() {
        String key = "idem-different-fingerprint";
        permissions.replaceAll(command(key, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)))));
        int eventsAfterFirst = eventCount(key);

        assertThatThrownBy(() -> permissions.replaceAll(command(key, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE)),
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_MEMBER_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.READ))))))
                .isInstanceOf(IdempotencyKeyReusedException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(409));

        assertThat(operationCount(key)).isOne();
        assertThat(eventCount(key)).isEqualTo(eventsAfterFirst);
        assertThat(grantCount(FIXTURE_FOLDER)).isOne();
    }

    @Test
    @DisplayName("whenSemanticRejection_thenKeyIsReservedAndReplaysTheSame422WithoutNewRows")
    void whenSemanticRejection_thenKeyIsReservedAndReplaysTheSame422WithoutNewRows() {
        String key = "idem-semantic-rejection";
        List<GrantCommand> isolatedWrite = List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.of(List.of(PermissionLevel.WRITE))));

        assertThatThrownBy(() -> permissions.replaceAll(command(key, true, isolatedWrite)))
                .isInstanceOf(AclSemanticException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(422));
        assertThat(operationCount(key)).isOne();
        assertThat(rejectedOutcomeCount(key)).isOne();
        assertThat(grantCount(FIXTURE_FOLDER)).isZero();

        assertThatThrownBy(() -> permissions.replaceAll(command(key, true, isolatedWrite)))
                .isInstanceOf(AclSemanticException.class)
                .satisfies(error -> assertThat(((AclSemanticException) error).getCode())
                        .isEqualTo(AclSemanticException.LEVEL_NOT_CUMULATIVE));
        assertThat(operationCount(key)).isOne();
        assertThat(eventCount(key)).isOne();
        assertThat(grantCount(FIXTURE_FOLDER)).isZero();
    }

    @Test
    @DisplayName("whenKeyOccupiedByRejection_thenNewValidRequestIs409")
    void whenKeyOccupiedByRejection_thenNewValidRequestIs409() {
        String key = "idem-rejected-then-valid";
        assertThatThrownBy(() -> permissions.replaceAll(command(key, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.of(List.of(PermissionLevel.WRITE)))))))
                .isInstanceOf(AclSemanticException.class);

        assertThatThrownBy(() -> permissions.replaceAll(command(key, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE))))))
                .isInstanceOf(IdempotencyKeyReusedException.class);

        assertThat(operationCount(key)).isOne();
        assertThat(eventCount(key)).isOne();
        assertThat(grantCount(FIXTURE_FOLDER)).isZero();
    }

    @Test
    @DisplayName("whenCanonicalRequestHasNoKey_then400AndNothingIsReserved")
    void whenCanonicalRequestHasNoKey_then400AndNothingIsReserved() {
        assertThatThrownBy(() -> permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY,
                ResourceType.FOLDER, FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP, null,
                AclPayloadContract.CANONICAL, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.MANAGE))))))
                .isInstanceOf(AclPayloadException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(400));

        assertThat(totalOperationCount()).isZero();
        assertThat(grantCount(FIXTURE_FOLDER)).isZero();
    }

    @Test
    @DisplayName("whenPayloadHasNoCapabilities_then400WithoutOperationOrGrant")
    void whenPayloadHasNoCapabilities_then400WithoutOperationOrGrant() {
        assertThatThrownBy(() -> permissions.replaceAll(command("idem-no-capabilities", true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP), AclCapabilities.none())))))
                .isInstanceOf(AclPayloadException.class)
                .satisfies(error -> assertThat(((AclPayloadException) error).getCode())
                        .isEqualTo(AclPayloadException.PERMISSIONS_REQUIRED));

        assertThat(totalOperationCount()).isZero();
        assertThat(grantCount(FIXTURE_FOLDER)).isZero();
    }

    private PermissionReplaceCommand command(String key, boolean confirm, List<GrantCommand> grants) {
        return new PermissionReplaceCommand(FIXTURE_COMPANY, ResourceType.FOLDER, FIXTURE_FOLDER,
                FIXTURE_ADMIN_MEMBERSHIP, key, AclPayloadContract.CANONICAL, confirm, grants);
    }

    private UUID grantId(UUID companyUserId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ?",
                UUID.class, FIXTURE_COMPANY, FIXTURE_FOLDER, companyUserId);
    }

    private int grantCount(UUID resourceId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ?",
                Integer.class, FIXTURE_COMPANY, resourceId);
    }

    private int totalOperationCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ?",
                Integer.class, FIXTURE_COMPANY);
    }

    private int operationCount(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ?",
                Integer.class, FIXTURE_COMPANY, key);
    }

    private int rejectedOutcomeCount(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ? AND idempotency_key = ? "
                        + "AND outcome = 'REJECTED'",
                Integer.class, FIXTURE_COMPANY, key);
    }

    private int eventCount(String key) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event e JOIN acl_audit_operation o "
                        + "ON o.operation_id = e.operation_id WHERE o.company_id = ? AND o.idempotency_key = ?",
                Integer.class, FIXTURE_COMPANY, key);
    }
}
