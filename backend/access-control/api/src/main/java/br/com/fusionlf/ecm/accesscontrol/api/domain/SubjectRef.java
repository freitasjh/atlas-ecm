package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.UUID;

public record SubjectRef(SubjectType type, UUID companyUserId, UUID groupId) {

    public SubjectRef {
        if (type == null) {
            throw new IllegalArgumentException("SubjectRef type is required");
        }
        boolean consistent = switch (type) {
            case USER -> companyUserId != null && groupId == null;
            case GROUP -> groupId != null && companyUserId == null;
            case EVERYONE -> companyUserId == null && groupId == null;
        };
        if (!consistent) {
            throw new IllegalArgumentException("Exactly one subject (user, group or everyone) is required");
        }
    }

    public static SubjectRef ofUser(UUID companyUserId) {
        if (companyUserId == null) {
            throw new IllegalArgumentException("SubjectRef companyUserId is required");
        }
        return new SubjectRef(SubjectType.USER, companyUserId, null);
    }

    public static SubjectRef ofGroup(UUID groupId) {
        if (groupId == null) {
            throw new IllegalArgumentException("SubjectRef groupId is required");
        }
        return new SubjectRef(SubjectType.GROUP, null, groupId);
    }

    public static SubjectRef everyone() {
        return new SubjectRef(SubjectType.EVERYONE, null, null);
    }
}
