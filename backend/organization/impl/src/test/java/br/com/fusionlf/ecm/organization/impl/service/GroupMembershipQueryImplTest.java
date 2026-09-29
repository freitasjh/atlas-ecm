package br.com.fusionlf.ecm.organization.impl.service;

import br.com.fusionlf.ecm.organization.impl.repository.GroupMemberRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GroupMembershipQueryImplTest {

    @Mock
    private GroupMemberRepository memberRepository;

    @InjectMocks
    private GroupMembershipQueryImpl query;

    @Test
    @DisplayName("whenUserInActiveAndBlockedGroups_thenOnlyActiveReturned")
    void whenUserInActiveAndBlockedGroups_thenOnlyActiveReturned() {
        UUID companyUserId = UUID.randomUUID();
        UUID activeGroup = UUID.randomUUID();
        doReturn(List.of(activeGroup)).when(memberRepository).findActiveGroupIdsByUser(companyUserId);

        List<UUID> result = query.findActiveGroupIds(companyUserId);

        assertThat(result).containsExactly(activeGroup);
        verify(memberRepository).findActiveGroupIdsByUser(companyUserId);
    }

    @Test
    @DisplayName("whenNoMembership_thenEmptyList")
    void whenNoMembership_thenEmptyList() {
        UUID companyUserId = UUID.randomUUID();
        doReturn(List.of()).when(memberRepository).findActiveGroupIdsByUser(companyUserId);

        assertThat(query.findActiveGroupIds(companyUserId)).isEmpty();
    }

    @Test
    @DisplayName("whenNullCompanyUserId_thenEmptyListWithoutQuery")
    void whenNullCompanyUserId_thenEmptyListWithoutQuery() {
        assertThat(query.findActiveGroupIds(null)).isEmpty();
        verify(memberRepository, never()).findActiveGroupIdsByUser(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("whenIsMemberOfActiveGroup_thenTrueViaSingleQuery")
    void whenIsMemberOfActiveGroup_thenTrue() {
        UUID companyUserId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        doReturn(true).when(memberRepository).isActiveMember(companyUserId, groupId);

        assertThat(query.isMember(companyUserId, groupId)).isTrue();
        verify(memberRepository).isActiveMember(companyUserId, groupId);
        verify(memberRepository, never()).findActiveGroupIdsByUser(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("whenNotMember_thenFalseViaSingleQuery")
    void whenNotMember_thenFalse() {
        UUID companyUserId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        doReturn(false).when(memberRepository).isActiveMember(companyUserId, groupId);

        assertThat(query.isMember(companyUserId, groupId)).isFalse();
        verify(memberRepository).isActiveMember(companyUserId, groupId);
        verify(memberRepository, never()).findActiveGroupIdsByUser(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("whenNullArgs_thenFalseWithoutQuery")
    void whenNullArgs_thenFalse() {
        assertThat(query.isMember(null, UUID.randomUUID())).isFalse();
        assertThat(query.isMember(UUID.randomUUID(), null)).isFalse();
        verify(memberRepository, never()).isActiveMember(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }
}
