package br.com.fusionlf.ecm.organization.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.organization.api.domain.GroupMember;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface GroupMemberService {

    GroupMember addMember(UUID groupId, UUID companyUserId) throws BaseException;

    void removeMember(UUID groupId, UUID companyUserId) throws BaseException;

    Page<GroupMember> listMembers(UUID groupId, Pageable pageable) throws BaseException;

    long countByGroup(UUID groupId) throws BaseException;
}
