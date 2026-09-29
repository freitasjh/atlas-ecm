package br.com.fusionlf.ecm.organization.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import br.com.fusionlf.ecm.organization.api.events.GroupCreated;
import br.com.fusionlf.ecm.organization.api.service.GroupSeedService;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;
import br.com.fusionlf.ecm.organization.impl.mapper.GroupDomainMapper;
import br.com.fusionlf.ecm.organization.impl.repository.GroupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class GroupSeedServiceImpl implements GroupSeedService {

    public static final String SYSTEM_CODE = "ADMINISTRADORES";
    public static final String SYSTEM_NAME = "Administradores";

    private static final Logger log = LoggerFactory.getLogger(GroupSeedServiceImpl.class);

    private final GroupRepository repository;
    private final DomainEventPublisher publisher;
    private final GroupDomainMapper mapper;

    public GroupSeedServiceImpl(GroupRepository repository, DomainEventPublisher publisher) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.mapper = GroupDomainMapper.of();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Group ensureSystemGroup() throws BaseException {
        try {
            UUID companyId = requireCompanyId();
            Optional<GroupEntity> existing = repository.findSystemByCompany(companyId);
            if (existing.isPresent()) {
                return mapper.toDomain(existing.get());
            }
            GroupEntity entity = new GroupEntity();
            entity.setCompanyId(companyId);
            entity.setCode(SYSTEM_CODE);
            entity.setName(SYSTEM_NAME);
            entity.setStatus(GroupStatus.ACTIVE);
            entity.setType(GroupType.SYSTEM);
            entity.setCreatedBy(CompanyContext.getCurrentUserId());
            try {
                GroupEntity saved = repository.save(entity);
                log.info("group_action=system_seed group_id={} company_id={} by={}",
                        saved.getId(), companyId, CompanyContext.getCurrentUserId());
                publisher.publish(new GroupCreated(companyId, saved.getId(), saved.getCode(),
                        saved.getType().name(), CompanyContext.getCurrentUserId()));
                return mapper.toDomain(saved);
            } catch (DataIntegrityViolationException race) {
                Optional<GroupEntity> retry = repository.findSystemByCompany(companyId);
                if (retry.isPresent()) {
                    return mapper.toDomain(retry.get());
                }
                throw new BaseException("Concurrent SYSTEM group seed failed", race);
            }
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error ensuring SYSTEM group", e);
            throw new BaseException("Error ensuring SYSTEM group", e);
        }
    }

    private UUID requireCompanyId() {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new DomainException("companyId is required");
        }
        return companyId;
    }
}
