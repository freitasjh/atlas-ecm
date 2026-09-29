package br.com.fusionlf.ecm.organization.api.domain;

import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;

import java.io.Serial;
import java.time.LocalDateTime;
import java.util.UUID;

public class Group extends BaseDomain {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID companyId;
    private String code;
    private String name;
    private String description;
    private GroupStatus status;
    private GroupType type;
    private long memberCount;
    private UUID createdBy;
    private LocalDateTime updatedAt;

    public Group() {
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public GroupStatus getStatus() {
        return status;
    }

    public void setStatus(GroupStatus status) {
        this.status = status;
    }

    public GroupType getType() {
        return type;
    }

    public void setType(GroupType type) {
        this.type = type;
    }

    public long getMemberCount() {
        return memberCount;
    }

    public void setMemberCount(long memberCount) {
        this.memberCount = memberCount;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
