package br.com.fusionlf.ecm.organization.impl.fake;

import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupMember;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;
import br.com.fusionlf.ecm.organization.impl.entity.GroupMemberEntity;

import java.time.LocalDateTime;
import java.util.UUID;

public final class GroupFake {

    private GroupFake() {
    }

    public static UUID companyId() {
        return UUID.fromString("11111111-1111-1111-1111-111111111111");
    }

    public static Group fake() {
        Group group = new Group();
        group.setId(UUID.randomUUID());
        group.setCompanyId(companyId());
        group.setCode("FINANCEIRO");
        group.setName("Financeiro");
        group.setDescription("Grupo financeiro");
        group.setStatus(GroupStatus.ACTIVE);
        group.setType(GroupType.CUSTOM);
        group.setCreatedBy(UUID.randomUUID());
        group.setCreatedAt(LocalDateTime.now());
        return group;
    }

    public static Group fakeSystem() {
        Group group = fake();
        group.setCode("ADMINISTRADORES");
        group.setName("Administradores");
        group.setType(GroupType.SYSTEM);
        return group;
    }

    public static GroupEntity fakeEntity() {
        GroupEntity entity = new GroupEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId());
        entity.setCode("FINANCEIRO");
        entity.setName("Financeiro");
        entity.setDescription("Grupo financeiro");
        entity.setStatus(GroupStatus.ACTIVE);
        entity.setType(GroupType.CUSTOM);
        entity.setCreatedBy(UUID.randomUUID());
        return entity;
    }

    public static GroupEntity fakeSystemEntity() {
        GroupEntity entity = fakeEntity();
        entity.setCode("ADMINISTRADORES");
        entity.setName("Administradores");
        entity.setType(GroupType.SYSTEM);
        return entity;
    }

    public static GroupMemberEntity fakeMemberEntity(UUID groupId, UUID companyUserId) {
        GroupMemberEntity entity = new GroupMemberEntity();
        entity.setGroupId(groupId);
        entity.setCompanyUserId(companyUserId);
        entity.setAddedBy(UUID.randomUUID());
        entity.setAddedAt(LocalDateTime.now());
        return entity;
    }

    public static CompanyUser fakeMembership(UUID companyUserId) {
        CompanyUser membership = new CompanyUser();
        membership.setId(companyUserId);
        membership.setCompanyId(companyId());
        membership.setUserId(UUID.randomUUID());
        membership.setStatus(CompanyUserStatus.ACTIVE);
        return membership;
    }

    public static User fakeUser(UUID userId) {
        User user = new User();
        user.setId(userId);
        user.setName("Jane Doe");
        user.setEmail(Email.of("jane.doe@atlas.local"));
        return user;
    }

    public static GroupMember fakeMember(UUID groupId, UUID companyUserId) {
        GroupMember member = new GroupMember();
        member.setGroupId(groupId);
        member.setCompanyUserId(companyUserId);
        member.setUserName("Jane Doe");
        member.setUserEmail("j***@***");
        member.setMembershipStatus(CompanyUserStatus.ACTIVE.name());
        member.setAddedAt(LocalDateTime.now());
        return member;
    }

    public static Group fakeWithMembers(long memberCount) {
        Group group = fake();
        group.setMemberCount(memberCount);
        return group;
    }

    public static br.com.fusionlf.ecm.organization.api.domain.GroupFilter fakeFilter() {
        br.com.fusionlf.ecm.organization.api.domain.GroupFilter filter =
                new br.com.fusionlf.ecm.organization.api.domain.GroupFilter();
        filter.setQ("fin");
        filter.setStatus(GroupStatus.ACTIVE);
        filter.setType(GroupType.CUSTOM);
        return filter;
    }
}
