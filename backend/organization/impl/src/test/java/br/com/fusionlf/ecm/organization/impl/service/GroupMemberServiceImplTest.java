package br.com.fusionlf.ecm.organization.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.organization.api.domain.GroupMember;
import br.com.fusionlf.ecm.organization.api.exception.LastAdminException;
import br.com.fusionlf.ecm.organization.api.exception.MemberAlreadyExistsException;
import br.com.fusionlf.ecm.organization.api.exception.MemberInactiveException;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;
import br.com.fusionlf.ecm.organization.impl.entity.GroupMemberEntity;
import br.com.fusionlf.ecm.organization.impl.fake.GroupFake;
import br.com.fusionlf.ecm.organization.impl.repository.GroupMemberRepository;
import br.com.fusionlf.ecm.organization.impl.repository.GroupRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GroupMemberServiceImplTest {

    @Mock
    private GroupRepository groupRepository;
    @Mock
    private GroupMemberRepository memberRepository;
    @Mock
    private CompanyUserService companyUserService;
    @Mock
    private DomainEventPublisher publisher;
    @Mock
    private AuditRecorder auditRecorder;

    @InjectMocks
    private GroupMemberServiceImpl service;

    @BeforeEach
    void setUp() {
        CompanyContext.set(GroupFake.companyId(), UUID.randomUUID(), List.of("COMPANY_ADMIN"));
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenAddActiveSameTenant_thenReturnSuccess")
    void whenAddActiveSameTenant_thenReturnSuccess() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        CompanyUser membership = GroupFake.fakeMembership(membershipId);
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(group.getId(), GroupFake.companyId());
        doReturn(membership).when(companyUserService).findById(membershipId);
        doReturn(false).when(memberRepository).existsByGroupAndUser(group.getId(), membershipId);
        GroupMemberEntity saved = GroupFake.fakeMemberEntity(group.getId(), membershipId);
        doReturn(saved).when(memberRepository).save(any(GroupMemberEntity.class));
        doReturn(GroupFake.fakeUser(membership.getUserId())).when(companyUserService).resolveUser(any());

        GroupMember result = service.addMember(group.getId(), membershipId);

        assertThat(result).isNotNull();
        assertThat(result.getCompanyUserId()).isEqualTo(membershipId);
        assertThat(result.getUserEmail()).isEqualTo("j***@***");
        verify(publisher).publish(any());
    }

    @Test
    @DisplayName("whenPlatformAdminForeignGroup_thenThrowNotFoundNoBypass")
    void whenPlatformAdminForeignGroup_thenThrowNotFoundNoBypass() {
        CompanyContext.set(GroupFake.companyId(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        UUID groupId = UUID.randomUUID();
        doReturn(Optional.empty()).when(groupRepository).findByIdAndCompany(groupId, GroupFake.companyId());

        assertThatThrownBy(() -> service.countByGroup(groupId))
                .isInstanceOf(ObjectNotFoundException.class);
        verify(groupRepository, never()).findById(any());
    }

    @Test
    @DisplayName("whenAddCrossTenant_thenThrowNotFound")
    void whenAddCrossTenant_thenThrowNotFound() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        CompanyUser foreign = GroupFake.fakeMembership(membershipId);
        foreign.setCompanyId(UUID.randomUUID());
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(foreign).when(companyUserService).findById(membershipId);

        assertThatThrownBy(() -> service.addMember(group.getId(), membershipId))
                .isInstanceOf(ObjectNotFoundException.class);
        verify(memberRepository, never()).save(any());
    }

    @Test
    @DisplayName("whenAddInactive_thenThrowUnprocessable")
    void whenAddInactive_thenThrowUnprocessable() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        CompanyUser blocked = GroupFake.fakeMembership(membershipId);
        blocked.setStatus(CompanyUserStatus.BLOCKED);
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(blocked).when(companyUserService).findById(membershipId);

        assertThatThrownBy(() -> service.addMember(group.getId(), membershipId))
                .isInstanceOf(MemberInactiveException.class);
    }

    @Test
    @DisplayName("whenAddDuplicate_thenThrowConflict")
    void whenAddDuplicate_thenThrowConflict() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(GroupFake.fakeMembership(membershipId)).when(companyUserService).findById(membershipId);
        doReturn(true).when(memberRepository).existsByGroupAndUser(group.getId(), membershipId);

        assertThatThrownBy(() -> service.addMember(group.getId(), membershipId))
                .isInstanceOf(MemberAlreadyExistsException.class);
    }

    @Test
    @DisplayName("whenAddRaceDuplicate_thenThrowConflict")
    void whenAddRaceDuplicate_thenThrowConflict() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(GroupFake.fakeMembership(membershipId)).when(companyUserService).findById(membershipId);
        doReturn(false).when(memberRepository).existsByGroupAndUser(any(), any());
        doThrow(new DataIntegrityViolationException("pk")).when(memberRepository).save(any(GroupMemberEntity.class));

        assertThatThrownBy(() -> service.addMember(group.getId(), membershipId))
                .isInstanceOf(MemberAlreadyExistsException.class);
    }

    @Test
    @DisplayName("whenRemoveLastSystemMember_thenThrowConflict")
    void whenRemoveLastSystemMember_thenThrowConflict() {
        GroupEntity system = GroupFake.fakeSystemEntity();
        UUID membershipId = UUID.randomUUID();
        doReturn(Optional.of(system)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(true).when(memberRepository).existsByGroupAndUser(system.getId(), membershipId);
        doReturn(1L).when(memberRepository).countByGroup(system.getId());

        assertThatThrownBy(() -> service.removeMember(system.getId(), membershipId))
                .isInstanceOf(LastAdminException.class);
        verify(memberRepository, never()).deleteMember(any(), any());
    }

    @Test
    @DisplayName("whenRemoveNonMember_thenThrowNotFound")
    void whenRemoveNonMember_thenThrowNotFound() {
        GroupEntity group = GroupFake.fakeEntity();
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(false).when(memberRepository).existsByGroupAndUser(any(), any());

        assertThatThrownBy(() -> service.removeMember(group.getId(), UUID.randomUUID()))
                .isInstanceOf(ObjectNotFoundException.class);
    }

    @Test
    @DisplayName("whenRemoveMember_thenPublishGroupMemberRemovedAndNeverMembershipEvent")
    void whenRemoveMember_thenPublishGroupMemberRemovedAndNeverMembershipEvent() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(true).when(memberRepository).existsByGroupAndUser(group.getId(), membershipId);

        service.removeMember(group.getId(), membershipId);

        org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(publisher).publish(captor.capture());
        Object published = captor.getValue();
        assertThat(published).isInstanceOf(
                br.com.fusionlf.ecm.organization.api.events.GroupMemberRemoved.class);
        assertThat(published).isNotInstanceOf(
                br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved.class);
        assertThat(published).isNotInstanceOf(
                br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked.class);
        br.com.fusionlf.ecm.organization.api.events.GroupMemberRemoved event =
                (br.com.fusionlf.ecm.organization.api.events.GroupMemberRemoved) published;
        assertThat(event.getCompanyId()).isEqualTo(CompanyContext.getCurrentCompanyId());
        assertThat(event.getGroupId()).isEqualTo(group.getId());
        assertThat(event.getCompanyUserId()).isEqualTo(membershipId);
    }

    @Test
    @DisplayName("whenListMembers_thenResolveBatchWithoutNPlusOne")
    void whenListMembers_thenResolveBatchWithoutNPlusOne() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        CompanyUser membership = GroupFake.fakeMembership(membershipId);
        GroupMemberEntity entity = GroupFake.fakeMemberEntity(group.getId(), membershipId);
        PageRequest pageable = PageRequest.of(0, 20);
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(new PageImpl<>(List.of(entity), pageable, 1)).when(memberRepository).findPageByGroup(any(), any());
        doReturn(membership).when(companyUserService).findById(membershipId);
        doReturn(Map.of(membership.getUserId(), GroupFake.fakeUser(membership.getUserId())))
                .when(companyUserService).resolveUsersByIds(any());

        Page<GroupMember> page = service.listMembers(group.getId(), pageable);

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getUserName()).isEqualTo("Jane Doe");
        verify(companyUserService).resolveUsersByIds(any());
    }

    @Test
    @DisplayName("whenMaskEmail_thenMinimizePii")
    void whenMaskEmail_thenMinimizePii() {
        assertThat(GroupMemberServiceImpl.maskEmail("jane.doe@atlas.local")).isEqualTo("j***@***");
        assertThat(GroupMemberServiceImpl.maskEmail(null)).isNull();
        assertThat(GroupMemberServiceImpl.maskEmail("no-at-sign")).isEqualTo("no-at-sign");
    }

    // COV-005 audit coverage: recorder only, never safePublish.

    private AuditEventDraft capturedMemberDraft() {
        org.mockito.ArgumentCaptor<AuditEventDraft> captor =
                org.mockito.ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("audit: addMember records GROUP_MEMBER_ADDED once")
    void whenAddMemberAudit_thenRecordsAddedOnce() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        CompanyUser membership = GroupFake.fakeMembership(membershipId);
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(group.getId(), GroupFake.companyId());
        doReturn(membership).when(companyUserService).findById(membershipId);
        doReturn(false).when(memberRepository).existsByGroupAndUser(group.getId(), membershipId);
        doReturn(GroupFake.fakeMemberEntity(group.getId(), membershipId)).when(memberRepository).save(any(GroupMemberEntity.class));
        doReturn(GroupFake.fakeUser(membership.getUserId())).when(companyUserService).resolveUser(any());

        service.addMember(group.getId(), membershipId);

        AuditEventDraft draft = capturedMemberDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.GROUP_MEMBER_ADDED);
        assertThat(draft.resourceType()).isEqualTo("GROUP");
        assertThat(draft.resourceId()).isEqualTo(group.getId());
        assertThat(draft.details()).contains(membershipId.toString());
    }

    @Test
    @DisplayName("audit: recorder failure on addMember propagates")
    void whenAddMemberRecorderFails_thenPropagates() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(group.getId(), GroupFake.companyId());
        doReturn(GroupFake.fakeMembership(membershipId)).when(companyUserService).findById(membershipId);
        doReturn(false).when(memberRepository).existsByGroupAndUser(group.getId(), membershipId);
        doReturn(GroupFake.fakeMemberEntity(group.getId(), membershipId)).when(memberRepository).save(any(GroupMemberEntity.class));
        doThrow(new AuditUnavailableException("audit unavailable")).when(auditRecorder).record(any(AuditEventDraft.class));

        assertThatThrownBy(() -> service.addMember(group.getId(), membershipId))
                .isInstanceOf(AuditUnavailableException.class);
    }

    @Test
    @DisplayName("audit: removeMember records GROUP_MEMBER_REMOVED once")
    void whenRemoveMemberAudit_thenRecordsRemovedOnce() {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(true).when(memberRepository).existsByGroupAndUser(group.getId(), membershipId);

        service.removeMember(group.getId(), membershipId);

        AuditEventDraft draft = capturedMemberDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.GROUP_MEMBER_REMOVED);
        assertThat(draft.resourceId()).isEqualTo(group.getId());
        assertThat(draft.details()).contains(membershipId.toString());
    }

    @Test
    @DisplayName("audit: reads record nothing")
    void whenReadsAudit_thenRecordsNothing() throws Exception {
        GroupEntity group = GroupFake.fakeEntity();
        UUID membershipId = UUID.randomUUID();
        CompanyUser membership = GroupFake.fakeMembership(membershipId);
        GroupMemberEntity entity = GroupFake.fakeMemberEntity(group.getId(), membershipId);
        PageRequest pageable = PageRequest.of(0, 20);
        doReturn(Optional.of(group)).when(groupRepository).findByIdAndCompany(any(), any());
        doReturn(new PageImpl<>(List.of(entity), pageable, 1)).when(memberRepository).findPageByGroup(any(), any());
        doReturn(membership).when(companyUserService).findById(membershipId);
        doReturn(Map.of(membership.getUserId(), GroupFake.fakeUser(membership.getUserId()))).when(companyUserService).resolveUsersByIds(any());
        doReturn(1L).when(memberRepository).countByGroup(group.getId());

        service.listMembers(group.getId(), pageable);
        service.countByGroup(group.getId());

        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
    }

}
