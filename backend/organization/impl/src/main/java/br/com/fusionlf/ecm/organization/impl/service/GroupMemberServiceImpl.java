package br.com.fusionlf.ecm.organization.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.organization.api.domain.GroupMember;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import br.com.fusionlf.ecm.organization.api.events.GroupMemberRemoved;
import br.com.fusionlf.ecm.organization.api.events.MemberAdded;
import br.com.fusionlf.ecm.organization.api.exception.LastAdminException;
import br.com.fusionlf.ecm.organization.api.exception.MemberAlreadyExistsException;
import br.com.fusionlf.ecm.organization.api.exception.MemberInactiveException;
import br.com.fusionlf.ecm.organization.api.service.GroupMemberService;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;
import br.com.fusionlf.ecm.organization.impl.entity.GroupMemberEntity;
import br.com.fusionlf.ecm.organization.impl.repository.GroupMemberRepository;
import br.com.fusionlf.ecm.organization.impl.repository.GroupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class GroupMemberServiceImpl implements GroupMemberService {

    private static final Logger log = LoggerFactory.getLogger(GroupMemberServiceImpl.class);

    private final GroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final CompanyUserService companyUserService;
    private final DomainEventPublisher publisher;
    private final AuditRecorder auditRecorder;

    public GroupMemberServiceImpl(GroupRepository groupRepository,
                                  GroupMemberRepository memberRepository,
                                  CompanyUserService companyUserService,
                                  DomainEventPublisher publisher,
                                  AuditRecorder auditRecorder) {
        this.groupRepository = Objects.requireNonNull(groupRepository, "groupRepository must not be null");
        this.memberRepository = Objects.requireNonNull(memberRepository, "memberRepository must not be null");
        this.companyUserService = Objects.requireNonNull(companyUserService, "companyUserService must not be null");
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    /**
     * COV-005: 1 audit event per persisted membership change via the recorder (never safePublish).
     * Batch 5.1: per-operation nonce -- the natural action+group+user key collided on
     * add-after-remove of the same member.
     */
    private void recordAudit(AuditAction action, UUID groupId, UUID companyUserId) {
        auditRecorder.record(new AuditEventDraft(
                action, "GROUP", groupId, AuditOutcome.SUCCESS,
                UUID.randomUUID(), action.name().toLowerCase() + ":" + groupId + ":" + companyUserId + ":" + UUID.randomUUID(),
                action.name() + ":" + groupId + ":" + companyUserId,
                "{\"companyUserId\":\"" + companyUserId + "\"}", null));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public GroupMember addMember(UUID groupId, UUID companyUserId) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            if (companyUserId == null) {
                throw new DomainException("companyUserId is required");
            }
            GroupEntity group = loadScopedGroup(groupId, companyId);
            CompanyUser membership = loadMembership(companyUserId);
            if (!companyId.equals(membership.getCompanyId())) {
                throw new ObjectNotFoundException("Company user not found");
            }
            if (membership.getStatus() != CompanyUserStatus.ACTIVE) {
                throw new MemberInactiveException("Company user is not active");
            }
            if (memberRepository.existsByGroupAndUser(groupId, companyUserId)) {
                throw new MemberAlreadyExistsException("Already a group member");
            }
            GroupMemberEntity entity = new GroupMemberEntity();
            entity.setGroupId(groupId);
            entity.setCompanyUserId(companyUserId);
            entity.setAddedBy(CompanyContext.getCurrentUserId());
            entity.setAddedAt(LocalDateTime.now());
            try {
                GroupMemberEntity saved = memberRepository.save(entity);
                log.info("group_action=member_add group_id={} company_id={} member={} by={}",
                        groupId, companyId, companyUserId, CompanyContext.getCurrentUserId());
                publisher.publish(new MemberAdded(companyId, groupId, companyUserId,
                        CompanyContext.getCurrentUserId()));
                recordAudit(AuditAction.GROUP_MEMBER_ADDED, groupId, companyUserId);
                return toDomain(saved, membership, group);
            } catch (DataIntegrityViolationException race) {
                throw new MemberAlreadyExistsException("Already a group member");
            }
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error adding member {} to group {}", companyUserId, groupId, e);
            throw new BaseException("Error adding group member", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void removeMember(UUID groupId, UUID companyUserId) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            GroupEntity group = loadScopedGroup(groupId, companyId);
            if (!memberRepository.existsByGroupAndUser(groupId, companyUserId)) {
                throw new ObjectNotFoundException("Group member not found");
            }
            if (group.getType() == GroupType.SYSTEM && memberRepository.countByGroup(groupId) <= 1) {
                throw new LastAdminException("Cannot remove the last member of the SYSTEM group");
            }
            memberRepository.deleteMember(groupId, companyUserId);
            log.info("group_action=member_remove group_id={} company_id={} member={} by={}",
                    groupId, companyId, companyUserId, CompanyContext.getCurrentUserId());
            publisher.publish(new GroupMemberRemoved(companyId, groupId, companyUserId,
                    CompanyContext.getCurrentUserId()));
            recordAudit(AuditAction.GROUP_MEMBER_REMOVED, groupId, companyUserId);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error removing member {} from group {}", companyUserId, groupId, e);
            throw new BaseException("Error removing group member", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<GroupMember> listMembers(UUID groupId, Pageable pageable) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            loadScopedGroup(groupId, companyId);
            Pageable capped = cap(pageable);
            Page<GroupMemberEntity> page = memberRepository.findPageByGroup(groupId, capped);
            List<UUID> membershipIds = page.getContent().stream()
                    .map(GroupMemberEntity::getCompanyUserId)
                    .distinct()
                    .toList();
            Map<UUID, CompanyUser> memberships = membershipsById(membershipIds);
            Collection<UUID> userIds = memberships.values().stream()
                    .map(CompanyUser::getUserId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            Map<UUID, User> users = companyUserService.resolveUsersByIds(userIds);
            List<GroupMember> content = page.getContent().stream()
                    .map(entity -> {
                        CompanyUser membership = memberships.get(entity.getCompanyUserId());
                        User user = membership == null ? null : users.get(membership.getUserId());
                        return toDomain(entity, membership, user);
                    })
                    .toList();
            return new PageImpl<>(content, capped, page.getTotalElements());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error listing members of group {}", groupId, e);
            throw new BaseException("Error listing group members", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countByGroup(UUID groupId) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            loadScopedGroup(groupId, companyId);
            return memberRepository.countByGroup(groupId);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error counting members of group {}", groupId, e);
            throw new BaseException("Error counting group members", e);
        }
    }

    private GroupEntity loadScopedGroup(UUID groupId, UUID companyId) {
        if (groupId == null) {
            throw new DomainException("Group id is required");
        }
        return groupRepository.findByIdAndCompany(groupId, companyId)
                .orElseThrow(() -> new ObjectNotFoundException("Group not found: " + groupId));
    }

    private CompanyUser loadMembership(UUID companyUserId) {
        try {
            CompanyUser membership = companyUserService.findById(companyUserId);
            if (membership == null) {
                throw new ObjectNotFoundException("Company user not found");
            }
            return membership;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new ObjectNotFoundException("Company user not found");
        }
    }

    private Map<UUID, CompanyUser> membershipsById(List<UUID> ids) {
        return ids.stream()
                .map(id -> {
                    try {
                        return companyUserService.findById(id);
                    } catch (BaseException e) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(CompanyUser::getId, membership -> membership, (a, b) -> a));
    }

    private GroupMember toDomain(GroupMemberEntity entity, CompanyUser membership, GroupEntity group) {
        User user = null;
        if (membership != null && membership.getUserId() != null) {
            user = companyUserService.resolveUser(membership.getUserId());
        }
        return toDomain(entity, membership, user);
    }

    private GroupMember toDomain(GroupMemberEntity entity, CompanyUser membership, User user) {
        GroupMember domain = new GroupMember();
        domain.setGroupId(entity.getGroupId());
        domain.setCompanyUserId(entity.getCompanyUserId());
        domain.setAddedBy(entity.getAddedBy());
        domain.setAddedAt(entity.getAddedAt());
        if (membership != null && membership.getStatus() != null) {
            domain.setMembershipStatus(membership.getStatus().name());
        }
        if (user != null) {
            domain.setUserName(user.getName());
            domain.setUserEmail(maskEmail(user.getEmail() == null ? null : user.getEmail().value()));
        }
        return domain;
    }

    static String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return email;
        }
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        String domainPart = email.substring(at);
        if (local.length() <= 1) {
            return "*".concat(domainPart.replaceAll(".", "*"));
        }
        return local.charAt(0) + "***@***";
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }

    private UUID requireCompanyId() {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new DomainException("companyId is required");
        }
        return companyId;
    }
}
