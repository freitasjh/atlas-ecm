package br.com.fusionlf.ecm.organization.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.impl.entity.GroupMemberEntity;
import br.com.fusionlf.ecm.organization.impl.entity.GroupMemberId;
import jakarta.persistence.TypedQuery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class GroupMemberRepository extends AbstractRepository<GroupMemberEntity, GroupMemberId> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByGroupAndUser(UUID groupId, UUID companyUserId) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(m) FROM GroupMemberEntity m WHERE m.groupId = :groupId AND m.companyUserId = :companyUserId",
                Long.class);
        query.setParameter("groupId", groupId);
        query.setParameter("companyUserId", companyUserId);
        Long count = query.getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countByGroup(UUID groupId) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(m) FROM GroupMemberEntity m WHERE m.groupId = :groupId", Long.class);
        query.setParameter("groupId", groupId);
        Long count = query.getSingleResult();
        return count == null ? 0 : count;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Map<UUID, Long> countByGroupIds(List<UUID> groupIds) {
        if (groupIds == null || groupIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = entityManager.createQuery(
                "SELECT m.groupId, COUNT(m) FROM GroupMemberEntity m WHERE m.groupId IN :ids GROUP BY m.groupId",
                Object[].class)
                .setParameter("ids", groupIds)
                .getResultList();
        Map<UUID, Long> result = new HashMap<>();
        for (Object[] row : rows) {
            result.put((UUID) row[0], (Long) row[1]);
        }
        return result;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<GroupMemberEntity> findPageByGroup(UUID groupId, Pageable pageable) {
        TypedQuery<GroupMemberEntity> query = entityManager.createQuery(
                "SELECT m FROM GroupMemberEntity m WHERE m.groupId = :groupId ORDER BY m.addedAt ASC",
                GroupMemberEntity.class);
        query.setParameter("groupId", groupId);
        List<GroupMemberEntity> content = query
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();
        long total = countByGroup(groupId);
        return new PageImpl<>(content, pageable, total);
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<UUID> findGroupIdsByUser(UUID companyUserId) {
        return entityManager.createQuery(
                "SELECT m.groupId FROM GroupMemberEntity m WHERE m.companyUserId = :companyUserId",
                UUID.class)
                .setParameter("companyUserId", companyUserId)
                .getResultList();
    }

    /**
     * Active-only variant (RN-10): joins {@code organization_group} and keeps
     * only {@code status = 'ACTIVE'} groups. Single query, used by the ACL
     * subject resolver via {@code GroupMembershipQuery}.
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<UUID> findActiveGroupIdsByUser(UUID companyUserId) {
        return entityManager.createQuery(
                "SELECT m.groupId FROM GroupMemberEntity m, GroupEntity g "
                        + "WHERE m.groupId = g.id AND m.companyUserId = :companyUserId AND g.status = :status "
                        + "ORDER BY m.groupId",
                UUID.class)
                .setParameter("companyUserId", companyUserId)
                .setParameter("status", GroupStatus.ACTIVE)
                .getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean isActiveMember(UUID companyUserId, UUID groupId) {
        Long count = entityManager.createQuery(
                "SELECT COUNT(m) FROM GroupMemberEntity m, GroupEntity g "
                        + "WHERE m.groupId = g.id AND m.companyUserId = :companyUserId "
                        + "AND m.groupId = :groupId AND g.status = :status",
                Long.class)
                .setParameter("companyUserId", companyUserId)
                .setParameter("groupId", groupId)
                .setParameter("status", GroupStatus.ACTIVE)
                .getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteByGroup(UUID groupId) {
        entityManager.createQuery("DELETE FROM GroupMemberEntity m WHERE m.groupId = :groupId")
                .setParameter("groupId", groupId)
                .executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteMember(UUID groupId, UUID companyUserId) {
        entityManager.createQuery(
                "DELETE FROM GroupMemberEntity m WHERE m.groupId = :groupId AND m.companyUserId = :companyUserId")
                .setParameter("groupId", groupId)
                .setParameter("companyUserId", companyUserId)
                .executeUpdate();
    }
}
