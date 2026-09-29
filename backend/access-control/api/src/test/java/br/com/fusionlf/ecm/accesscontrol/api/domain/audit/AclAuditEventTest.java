package br.com.fusionlf.ecm.accesscontrol.api.domain.audit;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AclAuditEventTest {

    private static final UUID EVENT_ID = UUID.fromString("50000000-0000-4000-8000-000000000001");
    private static final UUID OPERATION_ID = UUID.fromString("50000000-0000-4000-8000-000000000002");
    private static final UUID COMPANY_ID = UUID.fromString("50000000-0000-4000-8000-000000000003");
    private static final UUID SUBJECT_ID = UUID.fromString("50000000-0000-4000-8000-000000000004");
    private static final Instant OCCURRED_AT = Instant.parse("2026-09-24T10:00:00Z");

    @Test
    @DisplayName("whenCanonicalSubjectCreated_thenTypeAndIdentifierStayConsistent")
    void whenCanonicalSubjectCreated_thenTypeAndIdentifierStayConsistent() {
        assertThat(AclAuditEvent.Subject.companyUser(SUBJECT_ID).type()).isEqualTo("COMPANY_USER");
        assertThat(AclAuditEvent.Subject.organizationGroup(SUBJECT_ID).type()).isEqualTo("ORGANIZATION_GROUP");
        assertThat(AclAuditEvent.Subject.everyone().id()).isNull();
        assertThat(AclAuditEvent.Subject.unknown().id()).isNull();
        assertThatThrownBy(() -> new AclAuditEvent.Subject("COMPANY_USER", null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new AclAuditEvent.Subject("EVERYONE", SUBJECT_ID))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenUnrecognizedSubjectTypeUsed_thenRejectBeforeEventValidation")
    void whenUnrecognizedSubjectTypeUsed_thenRejectBeforeEventValidation() {
        assertThatThrownBy(() -> new AclAuditEvent.Subject("UNRECOGNIZED", null))
                .isInstanceOf(DomainException.class)
                .hasMessage("Audit subject type is invalid");
    }

    @Test
    @DisplayName("whenEveryoneSubjectUsesEveryoneAction_thenAcceptCanonicalEvent")
    void whenEveryoneSubjectUsesEveryoneAction_thenAcceptCanonicalEvent() {
        AclAuditEvent event = AclAuditEvent.of(
                EVENT_ID, OPERATION_ID, COMPANY_ID, AclEventAction.EVERYONE_EXPOSE,
                AclAuditEvent.Subject.everyone(), null, PermissionLevel.READ,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none());

        assertThat(event.subject().type()).isEqualTo("EVERYONE");
        assertThat(event.eventAction()).isEqualTo(AclEventAction.EVERYONE_EXPOSE);
    }

    @Test
    @DisplayName("whenCanonicalLevelRequested_thenMapOnlyCumulativeLevelsOneThroughFour")
    void whenCanonicalLevelRequested_thenMapOnlyCumulativeLevelsOneThroughFour() {
        assertThat(AclAuditEvent.canonicalLevel(null)).isNull();
        assertThat(AclAuditEvent.canonicalLevel(1)).isEqualTo(PermissionLevel.READ);
        assertThat(AclAuditEvent.canonicalLevel(2)).isEqualTo(PermissionLevel.WRITE);
        assertThat(AclAuditEvent.canonicalLevel(3)).isEqualTo(PermissionLevel.DELETE);
        assertThat(AclAuditEvent.canonicalLevel(4)).isEqualTo(PermissionLevel.MANAGE);
        assertThatThrownBy(() -> AclAuditEvent.canonicalLevel(0)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> AclAuditEvent.canonicalLevel(5)).isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenGrantChanged_thenEventPreservesScopeLevelsAndSevenYearRetention")
    void whenGrantChanged_thenEventPreservesScopeLevelsAndSevenYearRetention() {
        AclAuditEvent event = AclAuditEvent.of(
                EVENT_ID, OPERATION_ID, COMPANY_ID, AclEventAction.GRANT_UPDATED,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), PermissionLevel.READ, PermissionLevel.WRITE,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.ofGrant(SUBJECT_ID, false));

        assertThat(event.operationId()).isEqualTo(OPERATION_ID);
        assertThat(event.companyId()).isEqualTo(COMPANY_ID);
        assertThat(event.previousLevel()).isEqualTo(PermissionLevel.READ);
        assertThat(event.newLevel()).isEqualTo(PermissionLevel.WRITE);
        assertThat(event.subjectMetadata().grantId()).isEqualTo(SUBJECT_ID);
        AclAuditEvent defaultMetadata = AclAuditEvent.of(
                UUID.randomUUID(), OPERATION_ID, COMPANY_ID, AclEventAction.GRANT_REMOVED,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), PermissionLevel.READ, null,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, null);
        assertThat(defaultMetadata.subjectMetadata()).isEqualTo(AclAuditEvent.SubjectMetadata.none());
        assertThat(event.retentionUntil())
                .isEqualTo(OCCURRED_AT.atZone(ZoneOffset.UTC).plusYears(7).toInstant());
    }

    @Test
    @DisplayName("whenUnknownSubjectAppears_thenOnlyRejectedChildIsAccepted")
    void whenUnknownSubjectAppears_thenOnlyRejectedChildIsAccepted() {
        AclAuditEvent rejected = AclAuditEvent.rejectedUnknownSubject(
                EVENT_ID, OPERATION_ID, COMPANY_ID, OCCURRED_AT);

        assertThat(rejected.eventAction()).isEqualTo(AclEventAction.UNKNOWN);
        assertThat(rejected.outcome()).isEqualTo(AclAuditOutcome.REJECTED);
        assertThat(rejected.previousLevel()).isNull();
        assertThat(rejected.newLevel()).isNull();
        assertThat(rejected.subjectMetadata()).isEqualTo(AclAuditEvent.SubjectMetadata.none());

        assertThatThrownBy(() -> AclAuditEvent.of(
                EVENT_ID, OPERATION_ID, COMPANY_ID, AclEventAction.UNKNOWN,
                AclAuditEvent.Subject.unknown(), null, null, AclAuditOutcome.SUCCESS,
                OCCURRED_AT, AclAuditEvent.SubjectMetadata.none()))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenEveryoneActionUsesGrantCatalogOrKnownSubjectUsesEveryoneAction_thenReject")
    void whenEveryoneActionUsesGrantCatalogOrKnownSubjectUsesEveryoneAction_thenReject() {
        assertThatThrownBy(() -> AclAuditEvent.of(
                EVENT_ID, OPERATION_ID, COMPANY_ID, AclEventAction.GRANT_UPDATED,
                AclAuditEvent.Subject.everyone(), PermissionLevel.READ, PermissionLevel.WRITE,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none()))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> AclAuditEvent.of(
                EVENT_ID, OPERATION_ID, COMPANY_ID, AclEventAction.EVERYONE_EXPOSE,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), null, PermissionLevel.READ,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none()))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenRequiredScopeMissing_thenRejectChildEvent")
    void whenRequiredScopeMissing_thenRejectChildEvent() {
        assertThatThrownBy(() -> AclAuditEvent.of(
                EVENT_ID, null, COMPANY_ID, AclEventAction.GRANT_ADDED,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), null, PermissionLevel.READ,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none()))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> AclAuditEvent.of(
                EVENT_ID, OPERATION_ID, null, AclEventAction.GRANT_ADDED,
                AclAuditEvent.Subject.companyUser(SUBJECT_ID), null, PermissionLevel.READ,
                AclAuditOutcome.SUCCESS, OCCURRED_AT, AclAuditEvent.SubjectMetadata.none()))
                .isInstanceOf(DomainException.class);
    }
}
