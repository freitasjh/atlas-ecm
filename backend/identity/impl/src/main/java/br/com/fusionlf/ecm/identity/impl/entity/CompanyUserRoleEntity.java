package br.com.fusionlf.ecm.identity.impl.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "company_user_role")
@IdClass(CompanyUserRoleId.class)
public class CompanyUserRoleEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "company_user_id", nullable = false)
    private UUID companyUserId;

    @Id
    @Column(name = "role_id", nullable = false)
    private UUID roleId;

    @Column(name = "assigned_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
    private LocalDateTime grantedAt;

    @Column(name = "granted_by")
    private UUID grantedBy;

    public CompanyUserRoleEntity() {
    }

    public CompanyUserRoleEntity(UUID companyUserId, UUID roleId, LocalDateTime grantedAt, UUID grantedBy) {
        this.companyUserId = companyUserId;
        this.roleId = roleId;
        this.grantedAt = grantedAt;
        this.grantedBy = grantedBy;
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

    public LocalDateTime getGrantedAt() {
        return grantedAt;
    }

    public void setGrantedAt(LocalDateTime grantedAt) {
        this.grantedAt = grantedAt;
    }

    public UUID getGrantedBy() {
        return grantedBy;
    }

    public void setGrantedBy(UUID grantedBy) {
        this.grantedBy = grantedBy;
    }
}
