package br.com.fusionlf.ecm.organization.impl.service;

import br.com.fusionlf.ecm.organization.api.service.GroupMembershipQuery;
import br.com.fusionlf.ecm.organization.impl.repository.GroupMemberRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Implementation of {@link GroupMembershipQuery}: a single query that joins
 * {@code group_member} with {@code organization_group} and filters
 * {@code status = 'ACTIVE'} (RN-10). The legacy
 * {@code findGroupIdsByUser} did <b>not</b> filter status.
 */
@Service
public class GroupMembershipQueryImpl implements GroupMembershipQuery {

    private final GroupMemberRepository memberRepository;

    public GroupMembershipQueryImpl(GroupMemberRepository memberRepository) {
        this.memberRepository = Objects.requireNonNull(memberRepository, "memberRepository must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<UUID> findActiveGroupIds(UUID companyUserId) {
        if (companyUserId == null) {
            return List.of();
        }
        return memberRepository.findActiveGroupIdsByUser(companyUserId);
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean isMember(UUID companyUserId, UUID groupId) {
        if (companyUserId == null || groupId == null) {
            return false;
        }
        return memberRepository.isActiveMember(companyUserId, groupId);
    }
}
