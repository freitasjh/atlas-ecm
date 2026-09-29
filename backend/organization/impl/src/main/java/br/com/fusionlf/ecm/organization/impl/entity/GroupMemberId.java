package br.com.fusionlf.ecm.organization.impl.entity;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class GroupMemberId implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID groupId;
    private UUID companyUserId;

    public GroupMemberId() {
    }

    public GroupMemberId(UUID groupId, UUID companyUserId) {
        this.groupId = groupId;
        this.companyUserId = companyUserId;
    }

    public UUID getGroupId() {
        return groupId;
    }

    public void setGroupId(UUID groupId) {
        this.groupId = groupId;
    }

    public UUID getCompanyUserId() {
        return companyUserId;
    }

    public void setCompanyUserId(UUID companyUserId) {
        this.companyUserId = companyUserId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        GroupMemberId that = (GroupMemberId) o;
        return Objects.equals(groupId, that.groupId) && Objects.equals(companyUserId, that.companyUserId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(groupId, companyUserId);
    }
}
