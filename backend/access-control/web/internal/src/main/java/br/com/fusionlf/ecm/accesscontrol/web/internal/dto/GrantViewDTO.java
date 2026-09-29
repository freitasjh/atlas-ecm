package br.com.fusionlf.ecm.accesscontrol.web.internal.dto;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectType;

import java.time.Instant;
import java.util.UUID;

public class GrantViewDTO {

    private UUID id;
    private SubjectType subjectType;
    private UUID subjectUserId;
    private UUID subjectGroupId;
    private String subjectLabel;
    private PermissionLevel level;
    private UUID grantedBy;
    private Instant createdAt;

    public GrantViewDTO() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public SubjectType getSubjectType() {
        return subjectType;
    }

    public void setSubjectType(SubjectType subjectType) {
        this.subjectType = subjectType;
    }

    public UUID getSubjectUserId() {
        return subjectUserId;
    }

    public void setSubjectUserId(UUID subjectUserId) {
        this.subjectUserId = subjectUserId;
    }

    public UUID getSubjectGroupId() {
        return subjectGroupId;
    }

    public void setSubjectGroupId(UUID subjectGroupId) {
        this.subjectGroupId = subjectGroupId;
    }

    public String getSubjectLabel() {
        return subjectLabel;
    }

    public void setSubjectLabel(String subjectLabel) {
        this.subjectLabel = subjectLabel;
    }

    public PermissionLevel getLevel() {
        return level;
    }

    public void setLevel(PermissionLevel level) {
        this.level = level;
    }

    public UUID getGrantedBy() {
        return grantedBy;
    }

    public void setGrantedBy(UUID grantedBy) {
        this.grantedBy = grantedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
