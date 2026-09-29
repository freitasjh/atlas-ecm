package br.com.fusionlf.ecm.organization.web.internal.mapper;

import br.com.fusionlf.ecm.organization.api.domain.GroupMember;
import br.com.fusionlf.ecm.organization.web.internal.dto.MemberResponseDTO;

public final class GroupMemberWebMapper {

    private GroupMemberWebMapper() {
    }

    public static GroupMemberWebMapper of() {
        return new GroupMemberWebMapper();
    }

    public MemberResponseDTO toResponseDTO(GroupMember member) {
        if (member == null) {
            return null;
        }
        MemberResponseDTO dto = new MemberResponseDTO();
        dto.setCompanyUserId(member.getCompanyUserId());
        dto.setUserName(member.getUserName());
        dto.setUserEmail(member.getUserEmail());
        dto.setMembershipStatus(member.getMembershipStatus());
        dto.setAddedBy(member.getAddedBy());
        dto.setAddedAt(member.getAddedAt());
        return dto;
    }
}
