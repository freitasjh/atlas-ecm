package br.com.fusionlf.ecm.identity.impl.entity;

import br.com.fusionlf.atlas.ecm.impl.entity.BaseEntity;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.SuspensionSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.io.Serial;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "company_user")
public class CompanyUserEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private CompanyUserStatus status;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    @Column(name = "invite_token_hash", length = 64)
    private String inviteTokenHash;

    @Column(name = "invite_expires_at", columnDefinition = "TIMESTAMPTZ")
    private LocalDateTime inviteExpiresAt;

    @Column(name = "blocked_at", columnDefinition = "TIMESTAMPTZ")
    private LocalDateTime blockedAt;

    @Column(name = "invited_by")
    private UUID invitedBy;

    /**
     * Provenance of a suspension (SPEC B). Written only by the single choke point
     * {@code CompanyUserSuspension}, and only together with a {@code SUSPENDED} status;
     * {@code null} means unknown and every reader treats unknown as denied.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "suspension_source", length = 32)
    private SuspensionSource suspensionSource;

    public CompanyUserEntity() {
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public CompanyUserStatus getStatus() {
        return status;
    }

    public void setStatus(CompanyUserStatus status) {
        this.status = status;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public void setMustChangePassword(boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    public String getInviteTokenHash() {
        return inviteTokenHash;
    }

    public void setInviteTokenHash(String inviteTokenHash) {
        this.inviteTokenHash = inviteTokenHash;
    }

    public LocalDateTime getInviteExpiresAt() {
        return inviteExpiresAt;
    }

    public void setInviteExpiresAt(LocalDateTime inviteExpiresAt) {
        this.inviteExpiresAt = inviteExpiresAt;
    }

    public LocalDateTime getBlockedAt() {
        return blockedAt;
    }

    public void setBlockedAt(LocalDateTime blockedAt) {
        this.blockedAt = blockedAt;
    }

    public UUID getInvitedBy() {
        return invitedBy;
    }

    public void setInvitedBy(UUID invitedBy) {
        this.invitedBy = invitedBy;
    }

    public SuspensionSource getSuspensionSource() {
        return suspensionSource;
    }

    public void setSuspensionSource(SuspensionSource suspensionSource) {
        this.suspensionSource = suspensionSource;
    }
}
