package br.com.fusionlf.ecm.accesscontrol.web.internal.dto;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectType;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * One grant of the canonical ADR-018 payload.
 *
 * <p>The only accepted capability shape is {@code permissions:[READ,WRITE,DELETE,MANAGE]}, which
 * may express any non-empty cumulative subset. The persisted level is derived from the highest
 * capability, so {@code level} is never an input.</p>
 *
 * <p>The transitional {@code level}, {@code read} and {@code write} fields are still bound so a
 * legacy client gets a deterministic {@code 422 ACL_NON_CANONICAL_PAYLOAD} instead of a silent
 * conversion into an authorization. They are write-only: they never leave the process.</p>
 */
public class GrantSaveItemDTO {

    @NotNull
    private SubjectType subjectType;

    private UUID subjectUserId;

    private UUID subjectGroupId;

    private List<PermissionLevel> permissions;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private PermissionLevel level;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Boolean read;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Boolean write;

    public GrantSaveItemDTO() {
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

    public List<PermissionLevel> getPermissions() {
        return permissions;
    }

    public void setPermissions(List<PermissionLevel> permissions) {
        this.permissions = permissions;
    }

    public PermissionLevel getLevel() {
        return level;
    }

    public void setLevel(PermissionLevel level) {
        this.level = level;
    }

    public Boolean getRead() {
        return read;
    }

    public void setRead(Boolean read) {
        this.read = read;
    }

    public Boolean getWrite() {
        return write;
    }

    public void setWrite(Boolean write) {
        this.write = write;
    }

    @AssertTrue(message = "subjectType must match exactly one of subjectUserId/subjectGroupId/EVERYONE")
    public boolean isSubjectConsistent() {
        if (subjectType == null) {
            return true;
        }
        return switch (subjectType) {
            case USER -> subjectUserId != null && subjectGroupId == null;
            case GROUP -> subjectGroupId != null && subjectUserId == null;
            case EVERYONE -> subjectUserId == null && subjectGroupId == null;
        };
    }

    /** {@code true} when the payload uses any non-canonical {@code level}/{@code read}/{@code write} shape. */
    public boolean hasLegacyLevelShape() {
        return level != null || read != null || write != null;
    }
}
