package br.com.fusionlf.ecm.identity.impl.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class CompanyUserRoleId implements Serializable {

    private UUID companyUserId;
    private UUID roleId;

    public CompanyUserRoleId() {
    }

    public CompanyUserRoleId(UUID companyUserId, UUID roleId) {
        this.companyUserId = companyUserId;
        this.roleId = roleId;
    }

    public UUID getCompanyUserId() {
        return companyUserId;
    }

    public void setCompanyUserId(UUID companyUserId) {
        this.companyUserId = companyUserId;
    }

    public UUID getRoleId() {
        return roleId;
    }

    public void setRoleId(UUID roleId) {
        this.roleId = roleId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CompanyUserRoleId that = (CompanyUserRoleId) o;
        return Objects.equals(companyUserId, that.companyUserId) && Objects.equals(roleId, that.roleId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(companyUserId, roleId);
    }
}
