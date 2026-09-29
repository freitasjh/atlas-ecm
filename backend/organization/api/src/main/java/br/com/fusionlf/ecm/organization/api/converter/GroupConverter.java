package br.com.fusionlf.ecm.organization.api.converter;

import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;

public final class GroupConverter {

    private GroupConverter() {
    }

    public static GroupConverter of() {
        return new GroupConverter();
    }

    public Group copy(Group source) {
        if (source == null) {
            return null;
        }
        Group target = new Group();
        target.setId(source.getId());
        target.setCompanyId(source.getCompanyId());
        target.setCode(source.getCode());
        target.setName(source.getName());
        target.setDescription(source.getDescription());
        target.setStatus(source.getStatus());
        target.setType(source.getType());
        target.setMemberCount(source.getMemberCount());
        target.setCreatedBy(source.getCreatedBy());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }

    public GroupStatus toStatus(String raw) {
        if (raw == null) {
            return null;
        }
        return GroupStatus.valueOf(raw.trim().toUpperCase());
    }

    public GroupType toType(String raw) {
        if (raw == null) {
            return null;
        }
        return GroupType.valueOf(raw.trim().toUpperCase());
    }
}
