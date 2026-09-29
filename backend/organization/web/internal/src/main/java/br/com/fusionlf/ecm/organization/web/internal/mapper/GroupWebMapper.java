package br.com.fusionlf.ecm.organization.web.internal.mapper;

import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupFilter;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupFilterDTO;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupResponseDTO;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupSaveDTO;
import br.com.fusionlf.ecm.organization.web.internal.dto.GroupUpdateDTO;

public final class GroupWebMapper {

    private GroupWebMapper() {
    }

    public static GroupWebMapper of() {
        return new GroupWebMapper();
    }

    public Group toDomain(GroupSaveDTO dto) {
        if (dto == null) {
            return null;
        }
        Group group = new Group();
        group.setName(dto.getName());
        group.setDescription(dto.getDescription());
        group.setCode(dto.getCode());
        return group;
    }

    public Group toDomain(GroupUpdateDTO dto) {
        if (dto == null) {
            return null;
        }
        Group group = new Group();
        group.setName(dto.getName());
        group.setDescription(dto.getDescription());
        return group;
    }

    public GroupResponseDTO toResponseDTO(Group group) {
        if (group == null) {
            return null;
        }
        GroupResponseDTO dto = new GroupResponseDTO();
        dto.setId(group.getId());
        dto.setName(group.getName());
        dto.setDescription(group.getDescription());
        dto.setCode(group.getCode());
        dto.setStatus(group.getStatus());
        dto.setType(group.getType());
        dto.setMemberCount(group.getMemberCount());
        dto.setCreatedBy(group.getCreatedBy());
        dto.setCreatedAt(group.getCreatedAt());
        dto.setUpdatedAt(group.getUpdatedAt());
        return dto;
    }

    public GroupFilter toFilter(GroupFilterDTO dto) {
        GroupFilter filter = new GroupFilter();
        if (dto == null) {
            return filter;
        }
        filter.setQ(dto.getQ());
        filter.setStatus(dto.getStatus());
        filter.setType(dto.getType());
        return filter;
    }
}
