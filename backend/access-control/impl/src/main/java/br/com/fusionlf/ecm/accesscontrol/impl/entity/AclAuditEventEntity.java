package br.com.fusionlf.ecm.accesscontrol.impl.entity;

import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOutcome;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclEventAction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "acl_audit_event")
public class AclAuditEventEntity {

    @Id
    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "operation_id", nullable = false)
    private UUID operationId;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_action", nullable = false, length = 32)
    private AclEventAction eventAction;

    @Column(name = "subject_type", nullable = false, length = 32)
    private String subjectType;

    @Column(name = "subject_id")
    private UUID subjectId;

    @Column(name = "previous_level")
    private Integer previousLevel;

    @Column(name = "new_level")
    private Integer newLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 16)
    private AclAuditOutcome outcome;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "subject_metadata", nullable = false, columnDefinition = "JSONB")
    private String subjectMetadata;

    @Column(name = "retention_until", nullable = false)
    private OffsetDateTime retentionUntil;

    public UUID getEventId() {
        return eventId;
    }

    public void setEventId(UUID eventId) {
        this.eventId = eventId;
    }

    public UUID getOperationId() {
        return operationId;
    }

    public void setOperationId(UUID operationId) {
        this.operationId = operationId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public AclEventAction getEventAction() {
        return eventAction;
    }

    public void setEventAction(AclEventAction eventAction) {
        this.eventAction = eventAction;
    }

    public String getSubjectType() {
        return subjectType;
    }

    public void setSubjectType(String subjectType) {
        this.subjectType = subjectType;
    }

    public UUID getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(UUID subjectId) {
        this.subjectId = subjectId;
    }

    public Integer getPreviousLevel() {
        return previousLevel;
    }

    public void setPreviousLevel(Integer previousLevel) {
        this.previousLevel = previousLevel;
    }

    public Integer getNewLevel() {
        return newLevel;
    }

    public void setNewLevel(Integer newLevel) {
        this.newLevel = newLevel;
    }

    public AclAuditOutcome getOutcome() {
        return outcome;
    }

    public void setOutcome(AclAuditOutcome outcome) {
        this.outcome = outcome;
    }

    public OffsetDateTime getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(OffsetDateTime occurredAt) {
        this.occurredAt = occurredAt;
    }

    public String getSubjectMetadata() {
        return subjectMetadata;
    }

    public void setSubjectMetadata(String subjectMetadata) {
        this.subjectMetadata = subjectMetadata;
    }

    public OffsetDateTime getRetentionUntil() {
        return retentionUntil;
    }

    public void setRetentionUntil(OffsetDateTime retentionUntil) {
        this.retentionUntil = retentionUntil;
    }
}
