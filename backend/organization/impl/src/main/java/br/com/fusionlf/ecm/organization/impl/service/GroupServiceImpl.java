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
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupFilter;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import br.com.fusionlf.ecm.organization.api.events.GroupCreated;
import br.com.fusionlf.ecm.organization.api.events.GroupDeleted;
import br.com.fusionlf.ecm.organization.api.exception.GroupAccessDeniedException;
import br.com.fusionlf.ecm.organization.api.exception.GroupCodeExistsException;
import br.com.fusionlf.ecm.organization.api.exception.GroupImmutableFieldException;
import br.com.fusionlf.ecm.organization.api.exception.GroupNotEmptyException;
import br.com.fusionlf.ecm.organization.api.exception.SystemGroupImmutableException;
import br.com.fusionlf.ecm.organization.api.exception.TooManyMembersException;
import br.com.fusionlf.ecm.organization.api.service.GroupSeedService;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import br.com.fusionlf.ecm.organization.api.vo.GroupCode;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;
import br.com.fusionlf.ecm.organization.impl.mapper.GroupDomainMapper;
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

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class GroupServiceImpl implements GroupService {

    private static final Logger log = LoggerFactory.getLogger(GroupServiceImpl.class);

    private final GroupRepository repository;
    private final GroupMemberRepository memberRepository;
    private final CompanyUserService companyUserService;
    private final GroupSeedService seedService;
    private final DomainEventPublisher publisher;
    private final GroupDomainMapper mapper;
    private final AuditRecorder auditRecorder;

    public GroupServiceImpl(GroupRepository repository,
                            GroupMemberRepository memberRepository,
                            CompanyUserService companyUserService,
                            GroupSeedService seedService,
                            DomainEventPublisher publisher,
                            AuditRecorder auditRecorder) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.memberRepository = Objects.requireNonNull(memberRepository, "memberRepository must not be null");
        this.companyUserService = Objects.requireNonNull(companyUserService, "companyUserService must not be null");
        this.seedService = Objects.requireNonNull(seedService, "seedService must not be null");
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.mapper = GroupDomainMapper.of();
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    /**
     * COV-005: 1 audit event per persisted group write via the recorder (never safePublish).
     * Batch 5.1: per-operation nonce -- the natural action+group key collided on the second
     * legitimate write to the same group.
     */
    private void recordAudit(AuditAction action, UUID groupId, String details) {
        auditRecorder.record(new AuditEventDraft(
                action, "GROUP", groupId, AuditOutcome.SUCCESS,
                UUID.randomUUID(), action.name().toLowerCase() + ":" + groupId + ":" + UUID.randomUUID(),
                action.name() + ":" + groupId, details, null));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Group create(Group group) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            seedService.ensureSystemGroup();
            if (group == null) {
                throw new DomainException("Group is required");
            }

            validateName(group.getName());
            validateDescription(group.getDescription());

            if (group.getType() != null && group.getType() != GroupType.CUSTOM) {
                throw new DomainException("Only CUSTOM groups can be created");
            }

            String code = GroupCode.of(group.getCode()).value();

            if (repository.existsByCompanyAndCode(companyId, code)) {
                throw new GroupCodeExistsException("Group code already exists: " + code);
            }

            GroupEntity entity = new GroupEntity();
            entity.setCompanyId(companyId);
            entity.setCode(code);
            entity.setName(group.getName().trim());
            entity.setDescription(group.getDescription());
            entity.setStatus(GroupStatus.ACTIVE);
            entity.setType(GroupType.CUSTOM);
            entity.setCreatedBy(CompanyContext.getCurrentUserId());

            try {
                GroupEntity saved = repository.save(entity);
                log.info("group_action=create group_id={} company_id={} by={}",
                        saved.getId(), companyId, CompanyContext.getCurrentUserId());
                publisher.publish(new GroupCreated(companyId, saved.getId(), saved.getCode(),
                        saved.getType().name(), CompanyContext.getCurrentUserId()));
                recordAudit(AuditAction.GROUP_CREATED, saved.getId(), "{}");
                return attachCount(mapper.toDomain(saved));
            } catch (DataIntegrityViolationException race) {
                throw new GroupCodeExistsException("Group code already exists: " + code);
            }
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error creating group", e);
            throw new BaseException("Error creating group", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Group update(UUID id, Group group) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            GroupEntity existing = loadScoped(id, companyId);

            if (existing.getType() == GroupType.SYSTEM) {
                throw new SystemGroupImmutableException("SYSTEM group is immutable");
            }

            if (group == null) {
                throw new DomainException("Group is required");
            }

            if (group.getCode() != null && !group.getCode().equals(existing.getCode())) {
                throw new GroupImmutableFieldException("code is immutable");
            }

            if (group.getType() != null && group.getType() != existing.getType()) {
                throw new GroupImmutableFieldException("type is immutable");
            }

            validateName(group.getName());
            validateDescription(group.getDescription());

            existing.setName(group.getName().trim());
            existing.setDescription(group.getDescription());

            GroupEntity updated = repository.update(existing);

            log.info("group_action=update group_id={} company_id={} by={}",
                    id, companyId, CompanyContext.getCurrentUserId());
            recordAudit(AuditAction.GROUP_UPDATED, updated.getId(), "{}");
            return attachCount(mapper.toDomain(updated));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error updating group {}", id, e);
            throw new BaseException("Error updating group", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Group findById(UUID id) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            GroupEntity entity = loadScoped(id, companyId);
            return attachCount(mapper.toDomain(entity));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error finding group {}", id, e);
            throw new BaseException("Error finding group", e);
        }
    }

    /**
     * B8.1-fix (Y-1): tenant-scoped group lookup, deliberately without {@link #requireCompanyId()}
     * and without the {@code try/catch} of {@link #findById(UUID)}. Absence is an empty
     * {@code Optional}: the ACL anti-oracle needs to know "is this group of my tenant?", and any
     * literal raised on the way there (including a {@code DomainException} for a missing ambient
     * tenant context) is knowledge the caller must not be able to normalize on the origin side.
     */
    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<Group> findByIdAndCompany(UUID id, UUID companyId) throws BaseException {
        if (id == null || companyId == null) {
            return Optional.empty();
        }
        return repository.findByIdAndCompany(id, companyId).map(entity -> attachCount(mapper.toDomain(entity)));
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<Group> filter(GroupFilter filter, Pageable pageable) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            seedService.ensureSystemGroup();
            Pageable capped = cap(pageable);
            String q = filter == null ? null : filter.getQ();
            GroupStatus status = filter == null ? null : filter.getStatus();
            GroupType type = filter == null ? null : filter.getType();

            Page<GroupEntity> page = repository.findByCompany(companyId, q, status, type, capped);
            return attachCounts(page);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error filtering groups", e);
            throw new BaseException("Error filtering groups", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Group patchStatus(UUID id, GroupStatus status) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            if (status == null) {
                throw new DomainException("status is required");
            }

            GroupEntity existing = loadScoped(id, companyId);
            if (existing.getType() == GroupType.SYSTEM) {
                throw new SystemGroupImmutableException("SYSTEM group is immutable");
            }
            existing.setStatus(status);

            GroupEntity updated = repository.update(existing);
            log.info("group_action=status group_id={} company_id={} status={} by={}",
                    id, companyId, status, CompanyContext.getCurrentUserId());
            recordAudit(AuditAction.GROUP_UPDATED, updated.getId(),
                    "{\"status\":\"" + status.name() + "\"}");
            return attachCount(mapper.toDomain(updated));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error patching group status {}", id, e);
            throw new BaseException("Error patching group status", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void delete(UUID id, boolean force) throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            GroupEntity existing = loadScoped(id, companyId);
            if (existing.getType() == GroupType.SYSTEM) {
                throw new SystemGroupImmutableException("SYSTEM group is immutable");
            }
            long count = memberRepository.countByGroup(id);
            if (count > 0 && !force) {
                throw new GroupNotEmptyException("Group has members", count);
            }
            if (force && count > 500) {
                log.warn("group_action=delete_blocked_too_many group_id={} company_id={} memberCount={} by={}",
                        id, companyId, count, CompanyContext.getCurrentUserId());
                throw new TooManyMembersException("Group has too many members for force delete", count);
            }
            if (count > 0) {
                memberRepository.deleteByGroup(id);
            }
            repository.delete(existing);
            log.info("group_action=delete group_id={} company_id={} force={} by={}",
                    id, companyId, force, CompanyContext.getCurrentUserId());
            publisher.publish(new GroupDeleted(companyId, id, CompanyContext.getCurrentUserId()));
            recordAudit(AuditAction.GROUP_DELETED, id, "{\"force\":" + force + "}");
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error deleting group {}", id, e);
            throw new BaseException("Error deleting group", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<Group> groupsByUser(UUID companyUserId, Pageable pageable) throws BaseException {
        try {
            UUID companyId = requireCompanyId();

            if (companyUserId == null) {
                throw new DomainException("companyUserId is required");
            }

            CompanyUser membership = loadMembership(companyUserId);
            if (!companyId.equals(membership.getCompanyId())) {
                throw new ObjectNotFoundException("Group membership not found");
            }

            enforceOwnership(membership);
            Pageable capped = cap(pageable);

            List<UUID> groupIds = memberRepository.findGroupIdsByUser(companyUserId);
            List<GroupEntity> entities = repository.findByIdsAndCompany(groupIds, companyId);

            int total = entities.size();
            int from = Math.min((int) capped.getOffset(), total);
            int to = Math.min(from + capped.getPageSize(), total);

            List<Group> content = entities.subList(from, to).stream()
                    .map(mapper::toDomain)
                    .toList();
            attachCounts(content);

            return new PageImpl<>(content, capped, total);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error listing groups by user {}", companyUserId, e);
            throw new BaseException("Error listing groups by user", e);
        }
    }

    private GroupEntity loadScoped(UUID id, UUID companyId) {
        if (id == null) {
            throw new DomainException("Group id is required");
        }
        return repository.findByIdAndCompany(id, companyId)
                .orElseThrow(() -> new ObjectNotFoundException("Group not found: " + id));
    }

    private CompanyUser loadMembership(UUID companyUserId) {
        try {
            CompanyUser membership = companyUserService.findById(companyUserId);
            if (membership == null) {
                throw new ObjectNotFoundException("Group membership not found");
            }

            return membership;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new ObjectNotFoundException("Group membership not found");
        }
    }

    private void enforceOwnership(CompanyUser membership) {
        List<String> roles = CompanyContext.getCurrentRoles();
        if (roles.contains("COMPANY_ADMIN")) {
            return;
        }

        UUID currentUserId = CompanyContext.getCurrentUserId();
        if (currentUserId != null && currentUserId.equals(membership.getUserId())) {
            return;
        }

        throw new GroupAccessDeniedException("Access denied to groups of another user");
    }

    private Group attachCount(Group group) {
        if (group != null && group.getId() != null) {
            group.setMemberCount(memberRepository.countByGroup(group.getId()));
        }
        return group;
    }

    private Page<Group> attachCounts(Page<GroupEntity> page) {
        List<UUID> ids = page.getContent().stream().map(GroupEntity::getId).toList();
        Map<UUID, Long> counts = memberRepository.countByGroupIds(ids);

        List<Group> content = page.getContent().stream().map(entity -> {
            Group domain = mapper.toDomain(entity);
            domain.setMemberCount(counts.getOrDefault(entity.getId(), 0L));
            return domain;
        }).toList();

        return new PageImpl<>(content, page.getPageable(), page.getTotalElements());
    }

    private void attachCounts(List<Group> groups) {
        List<UUID> ids = groups.stream().map(Group::getId).toList();
        Map<UUID, Long> counts = memberRepository.countByGroupIds(ids);

        for (Group group : groups) {
            group.setMemberCount(counts.getOrDefault(group.getId(), 0L));
        }
    }

    private Pageable cap(Pageable pageable) {
        int size = Math.clamp(pageable.getPageSize(), 1, 100);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0), size, pageable.getSort());
    }

    private UUID requireCompanyId() {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new DomainException("companyId is required");
        }

        return companyId;
    }

    private void validateName(String name) {
        if (name == null || name.isBlank() || name.trim().length() < 2 || name.trim().length() > 120) {
            throw new DomainException("name size 2..120 is required");
        }
    }

    private void validateDescription(String description) {
        if (description != null && description.length() > 500) {
            throw new DomainException("description max 500");
        }
    }
}
