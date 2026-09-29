package br.com.fusionlf.ecm.accesscontrol.api.domain.audit;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

public record AclAuditEvent(UUID eventId,
                            UUID operationId,
                            UUID companyId,
                            AclEventAction eventAction,
                            Subject subject,
                            PermissionLevel previousLevel,
                            PermissionLevel newLevel,
                            AclAuditOutcome outcome,
                            Instant occurredAt,
                            SubjectMetadata subjectMetadata) {

    private static final Set<String> SUBJECT_TYPES = Set.of(
            AuditSubjectType.COMPANY_USER.value(),
            AuditSubjectType.ORGANIZATION_GROUP.value(),
            AuditSubjectType.EVERYONE.value(),
            AuditSubjectType.UNKNOWN.value());

    private enum AuditSubjectType {
        COMPANY_USER("COMPANY_USER"),
        ORGANIZATION_GROUP("ORGANIZATION_GROUP"),
        EVERYONE("EVERYONE"),
        UNKNOWN("UNKNOWN");

        private final String value;

        AuditSubjectType(String value) {
            this.value = value;
        }

        private String value() {
            return value;
        }

        private static AuditSubjectType fromValue(String value) {
            for (AuditSubjectType type : values()) {
                if (type.value.equals(value)) {
                    return type;
                }
            }
            return null;
        }
    }

    public AclAuditEvent {
        require(eventId != null, "Audit eventId is required");
        require(operationId != null, "Audit operationId is required");
        require(companyId != null, "Audit companyId is required");
        require(eventAction != null, "Audit eventAction is required");
        require(subject != null, "Audit subject is required");
        require(outcome != null, "Audit outcome is required");
        require(occurredAt != null, "Audit occurredAt is required");
        subjectMetadata = subjectMetadata == null ? SubjectMetadata.none() : subjectMetadata;
        validateSubjectAction(subject, eventAction, outcome, previousLevel, newLevel);
    }

    public static AclAuditEvent of(UUID eventId,
                                   UUID operationId,
                                   UUID companyId,
                                   AclEventAction eventAction,
                                   Subject subject,
                                   PermissionLevel previousLevel,
                                   PermissionLevel newLevel,
                                   AclAuditOutcome outcome,
                                   Instant occurredAt,
                                   SubjectMetadata subjectMetadata) {
        return new AclAuditEvent(
                eventId, operationId, companyId, eventAction, subject,
                previousLevel, newLevel, outcome, occurredAt, subjectMetadata);
    }

    public static AclAuditEvent rejectedUnknownSubject(UUID eventId,
                                                       UUID operationId,
                                                       UUID companyId,
                                                       Instant occurredAt) {
        return new AclAuditEvent(
                eventId,
                operationId,
                companyId,
                AclEventAction.UNKNOWN,
                Subject.unknown(),
                null,
                null,
                AclAuditOutcome.REJECTED,
                occurredAt,
                SubjectMetadata.none());
    }

    public static PermissionLevel canonicalLevel(Integer value) {
        return value == null ? null : PermissionLevel.fromValue(value);
    }

    public Instant retentionUntil() {
        return occurredAt.atZone(ZoneOffset.UTC).plusYears(7).toInstant();
    }

    private static void validateSubjectAction(Subject subject,
                                              AclEventAction eventAction,
                                              AclAuditOutcome outcome,
                                              PermissionLevel previousLevel,
                                              PermissionLevel newLevel) {
        AuditSubjectType subjectType = subject.auditType();
        boolean unknownSubject = subjectType == AuditSubjectType.UNKNOWN;
        if (unknownSubject || eventAction == AclEventAction.UNKNOWN) {
            require(unknownSubject
                            && eventAction == AclEventAction.UNKNOWN
                            && outcome == AclAuditOutcome.REJECTED
                            && previousLevel == null
                            && newLevel == null,
                    "Unknown subject is valid only for a rejected unknown child event");
            return;
        }

        if (subjectType == AuditSubjectType.EVERYONE) {
            require(eventAction == AclEventAction.EVERYONE_EXPOSE
                            || eventAction == AclEventAction.EVERYONE_REVOKE,
                    "Everyone subject requires an everyone event action");
        } else {
            require(eventAction == AclEventAction.GRANT_ADDED
                            || eventAction == AclEventAction.GRANT_UPDATED
                            || eventAction == AclEventAction.GRANT_REMOVED,
                    "Known subject requires a grant event action");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new DomainException(message);
        }
    }

    public record Subject(String type, UUID id) {

        public Subject {
            require(type != null && SUBJECT_TYPES.contains(type), "Audit subject type is invalid");
            AuditSubjectType subjectType = AuditSubjectType.fromValue(type);
            boolean idRequired = subjectType == AuditSubjectType.COMPANY_USER
                    || subjectType == AuditSubjectType.ORGANIZATION_GROUP;
            require(idRequired == (id != null), "Audit subject id is inconsistent with subject type");
        }

        public static Subject companyUser(UUID companyUserId) {
            return new Subject(AuditSubjectType.COMPANY_USER.value(), companyUserId);
        }

        public static Subject organizationGroup(UUID groupId) {
            return new Subject(AuditSubjectType.ORGANIZATION_GROUP.value(), groupId);
        }

        public static Subject everyone() {
            return new Subject(AuditSubjectType.EVERYONE.value(), null);
        }

        public static Subject unknown() {
            return new Subject(AuditSubjectType.UNKNOWN.value(), null);
        }

        private AuditSubjectType auditType() {
            return AuditSubjectType.fromValue(type);
        }
    }

    public record SubjectMetadata(UUID grantId, Boolean inherited) {

        public SubjectMetadata {
            require(inherited == null || grantId != null,
                    "Inherited metadata requires a grantId");
        }

        public static SubjectMetadata none() {
            return new SubjectMetadata(null, null);
        }

        public static SubjectMetadata ofGrant(UUID grantId, boolean inherited) {
            return new SubjectMetadata(grantId, inherited);
        }
    }
}
