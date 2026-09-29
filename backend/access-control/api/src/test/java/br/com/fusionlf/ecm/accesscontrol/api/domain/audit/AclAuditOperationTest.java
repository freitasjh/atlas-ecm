package br.com.fusionlf.ecm.accesscontrol.api.domain.audit;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AclAuditOperationTest {

    private static final UUID OPERATION_ID = UUID.fromString("40000000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_ID = UUID.fromString("40000000-0000-4000-8000-000000000002");
    private static final UUID ACTOR_ID = UUID.fromString("40000000-0000-4000-8000-000000000003");
    private static final UUID RESOURCE_ID = UUID.fromString("40000000-0000-4000-8000-000000000004");
    private static final UUID CORRELATION_ID = UUID.fromString("40000000-0000-4000-8000-000000000005");
    private static final Instant OCCURRED_AT = Instant.parse("2026-09-24T10:00:00Z");
    private static final String HASH = "a".repeat(64);

    @Test
    @DisplayName("whenCanonicalOperationCreated_thenRequiredScopeAndSevenYearRetentionArePreserved")
    void whenCanonicalOperationCreated_thenRequiredScopeAndSevenYearRetentionArePreserved() {
        AclAuditOperation operation = new AclAuditOperation(
                OPERATION_ID, COMPANY_ID, ACTOR_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_REPLACE, AclAuditOutcome.SUCCESS, OCCURRED_AT, CORRELATION_ID,
                false, "permission-change-001", HASH, HASH, null);

        assertThat(operation.operationId()).isEqualTo(OPERATION_ID);
        assertThat(operation.companyId()).isEqualTo(COMPANY_ID);
        assertThat(operation.actorCompanyUserId()).isEqualTo(ACTOR_ID);
        assertThat(operation.action()).isEqualTo(AclOperationAction.GRANT_REPLACE);
        assertThat(operation.outcome()).isEqualTo(AclAuditOutcome.SUCCESS);
        assertThat(operation.retentionUntil())
                .isEqualTo(OCCURRED_AT.atZone(ZoneOffset.UTC).plusYears(7).toInstant());
    }

    @Test
    @DisplayName("whenRequiredContractValuesMissing_thenRejectOperation")
    void whenRequiredContractValuesMissing_thenRejectOperation() {
        assertThatThrownBy(() -> new AclAuditOperation(
                null, COMPANY_ID, ACTOR_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_DELETE, AclAuditOutcome.SUCCESS, OCCURRED_AT, CORRELATION_ID,
                false, "key-1", HASH, HASH, null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new AclAuditOperation(
                OPERATION_ID, null, ACTOR_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_DELETE, AclAuditOutcome.SUCCESS, OCCURRED_AT, CORRELATION_ID,
                false, "key-1", HASH, HASH, null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new AclAuditOperation(
                OPERATION_ID, COMPANY_ID, ACTOR_ID, ResourceType.FOLDER, null,
                AclOperationAction.GRANT_DELETE, AclAuditOutcome.SUCCESS, OCCURRED_AT, CORRELATION_ID,
                false, "key-1", HASH, HASH, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenKeyOrHashIsInvalid_thenRejectWithoutStoringRawPayload")
    void whenKeyOrHashIsInvalid_thenRejectWithoutStoringRawPayload() {
        assertThatThrownBy(() -> new AclAuditOperation(
                OPERATION_ID, COMPANY_ID, ACTOR_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_DELETE, AclAuditOutcome.SUCCESS, OCCURRED_AT, CORRELATION_ID,
                false, " ", HASH, HASH, null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new AclAuditOperation(
                OPERATION_ID, COMPANY_ID, ACTOR_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_DELETE, AclAuditOutcome.SUCCESS, OCCURRED_AT, CORRELATION_ID,
                false, "key-1", "not-a-sha256", HASH, null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new AclAuditOperation(
                OPERATION_ID, COMPANY_ID, ACTOR_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_DELETE, AclAuditOutcome.SUCCESS, OCCURRED_AT, CORRELATION_ID,
                false, "key-1", null, HASH, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenPublicExposureConfirmedOutsideSuccessfulReplace_thenRejectOperation")
    void whenPublicExposureConfirmedOutsideSuccessfulReplace_thenRejectOperation() {
        assertThatThrownBy(() -> new AclAuditOperation(
                OPERATION_ID, COMPANY_ID, ACTOR_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_REPLACE, AclAuditOutcome.REJECTED, OCCURRED_AT, CORRELATION_ID,
                true, "key-1", HASH, HASH, "EVERYONE_CONFIRMATION_REQUIRED"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new AclAuditOperation(
                OPERATION_ID, COMPANY_ID, ACTOR_ID, ResourceType.FOLDER, RESOURCE_ID,
                AclOperationAction.GRANT_DELETE, AclAuditOutcome.SUCCESS, OCCURRED_AT, CORRELATION_ID,
                true, "key-2", HASH, HASH, null))
                .isInstanceOf(DomainException.class);
    }
}
