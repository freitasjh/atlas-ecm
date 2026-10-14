package br.com.fusionlf.ecm.identity.impl.entity;

import br.com.fusionlf.atlas.ecm.impl.entity.BaseEntity;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockOrigin;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.io.Serial;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "identity_global_block_audit")
public class IdentityGlobalBlockAuditEntity extends BaseEntity {

    public static final String ACTION = "IDENTITY_GLOBAL_BLOCK";

    @Serial
    private static final long serialVersionUID = 1L;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(name = "action", nullable = false, updatable = false, length = 32)
    private String action = ACTION;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin", nullable = false, updatable = false, length = 16)
    private GlobalBlockOrigin origin;

    @Column(name = "acted_by", updatable = false)
    private UUID actedBy;

    /**
     * The instant the block happened, as an absolute point on the timeline (SPEC B, A-2). Mapped as
     * {@link Instant} over {@code TIMESTAMPTZ} on purpose: a {@code LocalDateTime} over
     * {@code timestamptz} silently drops the offset and reads back a wall-clock that depends on the
     * session zone. The sibling event {@code IdentityGlobalBlock} already carries {@code Instant};
     * the durable audit row must speak the same time. b6_3 made the same correction for the
     * membership signals.
     */
    @Column(name = "occurred_at", nullable = false, updatable = false, columnDefinition = "TIMESTAMPTZ")
    private Instant occurredAt;

    public IdentityGlobalBlockAuditEntity() {
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public GlobalBlockOrigin getOrigin() {
        return origin;
    }

    public void setOrigin(GlobalBlockOrigin origin) {
        this.origin = origin;
    }

    public UUID getActedBy() {
        return actedBy;
    }

    public void setActedBy(UUID actedBy) {
        this.actedBy = actedBy;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }
}
