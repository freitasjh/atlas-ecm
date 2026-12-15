package br.com.fusionlf.ecm.organization.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupFilter;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import br.com.fusionlf.ecm.organization.api.exception.GroupCodeExistsException;
import br.com.fusionlf.ecm.organization.api.exception.GroupImmutableFieldException;
import br.com.fusionlf.ecm.organization.api.exception.GroupNotEmptyException;
import br.com.fusionlf.ecm.organization.api.exception.SystemGroupImmutableException;
import br.com.fusionlf.ecm.organization.api.exception.TooManyMembersException;
import br.com.fusionlf.ecm.organization.api.service.GroupSeedService;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;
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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GroupServiceImplTest {

    @Mock
    private GroupRepository repository;
    @Mock
    private GroupMemberRepository memberRepository;
    @Mock
    private CompanyUserService companyUserService;
    @Mock
    private GroupSeedService seedService;
    @Mock
    private DomainEventPublisher publisher;
    @Mock
    private AuditRecorder auditRecorder;

    @InjectMocks
    private GroupServiceImpl service;

    @BeforeEach
    void setUp() {
        CompanyContext.set(GroupFake.companyId(), UUID.randomUUID(), List.of("COMPANY_ADMIN"));
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenCreateValid_thenReturnSuccess")
    void whenCreateValid_thenReturnSuccess() {
        Group input = GroupFake.fake();
        input.setId(null);
        input.setCode("financeiro q1");
        GroupEntity saved = GroupFake.fakeEntity();
        saved.setCode("FINANCEIRO_Q1");
        doReturn(false).when(repository).existsByCompanyAndCode(eq(GroupFake.companyId()), eq("FINANCEIRO_Q1"));
        doReturn(saved).when(repository).save(any(GroupEntity.class));
        doReturn(0L).when(memberRepository).countByGroup(any());

        Group result = service.create(input);

        assertThat(result).isNotNull();
        assertThat(result.getCode()).isEqualTo("FINANCEIRO_Q1");
        assertThat(result.getType()).isEqualTo(GroupType.CUSTOM);
        verify(publisher).publish(any());
    }

    @Test
    @DisplayName("whenCreateDuplicateCode_thenThrowConflict")
    void whenCreateDuplicateCode_thenThrowConflict() {
        Group input = GroupFake.fake();
        doReturn(true).when(repository).existsByCompanyAndCode(eq(GroupFake.companyId()), eq("FINANCEIRO"));

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(GroupCodeExistsException.class);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("whenCreateRaceDuplicate_thenThrowConflict")
    void whenCreateRaceDuplicate_thenThrowConflict() {
        Group input = GroupFake.fake();
        doReturn(false).when(repository).existsByCompanyAndCode(any(), any());
        doThrow(new DataIntegrityViolationException("uq")).when(repository).save(any(GroupEntity.class));

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(GroupCodeExistsException.class);
    }

    @Test
    @DisplayName("whenCreateSystemType_thenThrowBadRequest")
    void whenCreateSystemType_thenThrowBadRequest() {
        Group input = GroupFake.fakeSystem();

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenUpdateSystem_thenThrowUnprocessable")
    void whenUpdateSystem_thenThrowUnprocessable() {
        GroupEntity system = GroupFake.fakeSystemEntity();
        doReturn(Optional.of(system)).when(repository).findByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.update(system.getId(), GroupFake.fake()))
                .isInstanceOf(SystemGroupImmutableException.class);
        verify(repository, never()).update(any());
    }

    @Test
    @DisplayName("whenUpdateCodeChanged_thenThrowImmutable")
    void whenUpdateCodeChanged_thenThrowImmutable() {
        GroupEntity existing = GroupFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        Group input = GroupFake.fake();
        input.setCode("OUTRO_CODE");

        assertThatThrownBy(() -> service.update(existing.getId(), input))
                .isInstanceOf(GroupImmutableFieldException.class);
    }

    @Test
    @DisplayName("whenFindCrossTenant_thenThrowNotFound")
    void whenFindCrossTenant_thenThrowNotFound() {
        doReturn(Optional.empty()).when(repository).findByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.findById(UUID.randomUUID()))
                .isInstanceOf(ObjectNotFoundException.class);
    }

    @Test
    @DisplayName("whenPlatformAdminForeignCompany_thenThrowNotFoundNoBypass")
    void whenPlatformAdminForeignCompany_thenThrowNotFoundNoBypass() {
        CompanyContext.set(GroupFake.companyId(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        doReturn(Optional.empty()).when(repository).findByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.findById(UUID.randomUUID()))
                .isInstanceOf(ObjectNotFoundException.class);
        verify(repository, org.mockito.Mockito.never()).findById(any());
    }

    @Test
    @DisplayName("whenDelete_thenGroupDeletedPublished")
    void whenDelete_thenGroupDeletedPublished() {
        GroupEntity existing = GroupFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(memberRepository).countByGroup(any());

        service.delete(existing.getId(), false);

        org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(publisher).publish(captor.capture());
        assertThat(captor.getValue())
                .isInstanceOf(br.com.fusionlf.ecm.organization.api.events.GroupDeleted.class);
        assertThat(((br.com.fusionlf.ecm.organization.api.events.GroupDeleted) captor.getValue())
                .getGroupId()).isEqualTo(existing.getId());
    }

    @Test
    @DisplayName("whenDeleteNonEmptyWithoutForce_thenThrowConflictWithCount")
    void whenDeleteNonEmptyWithoutForce_thenThrowConflictWithCount() {
        GroupEntity existing = GroupFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(4L).when(memberRepository).countByGroup(any());

        assertThatThrownBy(() -> service.delete(existing.getId(), false))
                .isInstanceOf(GroupNotEmptyException.class)
                .satisfies(e -> assertThat(((GroupNotEmptyException) e).getMemberCount()).isEqualTo(4L));
    }

    @Test
    @DisplayName("whenDeleteForceOver500_thenThrowUnprocessable")
    void whenDeleteForceOver500_thenThrowUnprocessable() {
        GroupEntity existing = GroupFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(501L).when(memberRepository).countByGroup(any());

        assertThatThrownBy(() -> service.delete(existing.getId(), true))
                .isInstanceOf(TooManyMembersException.class);
    }

    @Test
    @DisplayName("whenFilter_thenAttachCountsWithoutNPlusOne")
    void whenFilter_thenAttachCountsWithoutNPlusOne() {
        GroupEntity entity = GroupFake.fakeEntity();
        PageRequest pageable = PageRequest.of(0, 20);
        doReturn(new PageImpl<>(List.of(entity), pageable, 1))
                .when(repository).findByCompany(any(), any(), any(), any(), any());
        doReturn(Map.of(entity.getId(), 2L)).when(memberRepository).countByGroupIds(anyList());

        Page<Group> page = service.filter(new GroupFilter(), pageable);

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getMemberCount()).isEqualTo(2L);
        verify(memberRepository).countByGroupIds(anyList());
    }

    @Test
    @DisplayName("whenPatchStatusSystem_thenThrowUnprocessable")
    void whenPatchStatusSystem_thenThrowUnprocessable() {
        GroupEntity system = GroupFake.fakeSystemEntity();
        doReturn(Optional.of(system)).when(repository).findByIdAndCompany(any(), any());

        assertThatThrownBy(() -> service.patchStatus(system.getId(), GroupStatus.BLOCKED))
                .isInstanceOf(SystemGroupImmutableException.class);
    }

    // COV-005 audit coverage: recorder only, never safePublish.

    private AuditEventDraft capturedGroupDraft() {
        org.mockito.ArgumentCaptor<AuditEventDraft> captor =
                org.mockito.ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("audit: create records GROUP_CREATED once")
    void whenCreateAudit_thenRecordsCreatedOnce() {
        Group input = GroupFake.fake(); input.setId(null); input.setCode("financeiro q1");
        GroupEntity saved = GroupFake.fakeEntity(); saved.setCode("FINANCEIRO_Q1");
        doReturn(false).when(repository).existsByCompanyAndCode(any(), any());
        doReturn(saved).when(repository).save(any(GroupEntity.class));
        doReturn(0L).when(memberRepository).countByGroup(any());

        service.create(input);

        AuditEventDraft draft = capturedGroupDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.GROUP_CREATED);
        assertThat(draft.resourceType()).isEqualTo("GROUP");
        assertThat(draft.resourceId()).isEqualTo(saved.getId());
    }

    @Test
    @DisplayName("audit: update records GROUP_UPDATED once")
    void whenUpdateAudit_thenRecordsUpdatedOnce() {
        GroupEntity existing = GroupFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(existing).when(repository).update(any(GroupEntity.class));
        doReturn(0L).when(memberRepository).countByGroup(any());
        Group input = GroupFake.fake(); input.setCode(existing.getCode());

        service.update(existing.getId(), input);

        AuditEventDraft draft = capturedGroupDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.GROUP_UPDATED);
        assertThat(draft.resourceId()).isEqualTo(existing.getId());
    }

    @Test
    @DisplayName("audit: patchStatus records GROUP_UPDATED once")
    void whenPatchStatusAudit_thenRecordsUpdatedOnce() {
        GroupEntity existing = GroupFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(existing).when(repository).update(any(GroupEntity.class));
        doReturn(0L).when(memberRepository).countByGroup(any());

        service.patchStatus(existing.getId(), GroupStatus.BLOCKED);

        AuditEventDraft draft = capturedGroupDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.GROUP_UPDATED);
        assertThat(draft.details()).contains("BLOCKED");
    }

    @Test
    @DisplayName("audit: delete records GROUP_DELETED once")
    void whenDeleteAudit_thenRecordsDeletedOnce() {
        GroupEntity existing = GroupFake.fakeEntity();
        doReturn(Optional.of(existing)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(memberRepository).countByGroup(any());

        service.delete(existing.getId(), false);

        AuditEventDraft draft = capturedGroupDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.GROUP_DELETED);
        assertThat(draft.resourceId()).isEqualTo(existing.getId());
    }

    @Test
    @DisplayName("audit: reads record nothing")
    void whenReadsAudit_thenRecordsNothing() throws Exception {
        GroupEntity entity = GroupFake.fakeEntity();
        doReturn(Optional.of(entity)).when(repository).findByIdAndCompany(any(), any());
        doReturn(0L).when(memberRepository).countByGroup(any());
        Page<GroupEntity> page = new PageImpl<>(List.of(entity));
        doReturn(page).when(repository).findByCompany(any(), any(), any(), any(), any());
        doReturn(Map.of(entity.getId(), 0L)).when(memberRepository).countByGroupIds(anyList());

        service.findById(entity.getId());
        service.filter(new GroupFilter(), PageRequest.of(0, 20));

        verify(auditRecorder, never()).record(any(AuditEventDraft.class));
    }

}
