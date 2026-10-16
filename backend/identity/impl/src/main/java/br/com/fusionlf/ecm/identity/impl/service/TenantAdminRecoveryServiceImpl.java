package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned;
import br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated;
import br.com.fusionlf.ecm.identity.api.exception.RecoveryPreconditionFailedException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.TenantAdminRecoveryPort;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.RoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.mapper.CompanyUserDomainMapper;
import br.com.fusionlf.ecm.identity.impl.repository.ActiveAdminCarrierCounter;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.RoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Service
public class TenantAdminRecoveryServiceImpl implements TenantAdminRecoveryPort {

    private static final Logger log = LoggerFactory.getLogger(TenantAdminRecoveryServiceImpl.class);
    private static final String COMPANY_ADMIN_ROLE = "COMPANY_ADMIN";

    private final ActiveAdminCarrierCounter carrierCounter;
    private final CompanyUserRepository companyUserRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final CompanyUserRoleRepository companyUserRoleRepository;
    private final ApplicationEventPublisher publisher;
    private final CompanyUserDomainMapper mapper;

    public TenantAdminRecoveryServiceImpl(ActiveAdminCarrierCounter carrierCounter,
                                          CompanyUserRepository companyUserRepository,
                                          UserRepository userRepository,
                                          RoleRepository roleRepository,
                                          CompanyUserRoleRepository companyUserRoleRepository,
                                          ApplicationEventPublisher publisher) {
        this.carrierCounter = carrierCounter;
        this.companyUserRepository = companyUserRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.companyUserRoleRepository = companyUserRoleRepository;
        this.publisher = publisher;
        this.mapper = CompanyUserDomainMapper.of();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public CompanyUser nominate(UUID companyId, UUID nomineeUserId, UUID recoveredBy) throws BaseException {
        try {
            if (companyId == null) {
                throw new DomainException("companyId is required");
            }
            if (nomineeUserId == null) {
                throw new DomainException("nomineeUserId is required");
            }
            long activeAdmins = carrierCounter.countActiveAdmins(companyId);
            if (activeAdmins > 0) {
                throw new RecoveryPreconditionFailedException("RECOVERY_PRECONDITION_FAILED");
            }
            Optional<UserEntity> userOpt = userRepository.findById(nomineeUserId);
            if (userOpt.isEmpty()) {
                throw new UserNotFoundException("User not found: " + nomineeUserId);
            }
            UserEntity nominee = userOpt.get();
            if (nominee.getGlobalStatus() != UserStatus.ACTIVE) {
                throw new RecoveryPreconditionFailedException("RECOVERY_PRECONDITION_FAILED");
            }
            if (companyUserRepository.existsByCompanyIdAndUserId(companyId, nomineeUserId)) {
                throw new UserAlreadyExistsException(nominee.getEmail(), companyId.toString());
            }
            Optional<RoleEntity> roleOpt = roleRepository.findByCode(COMPANY_ADMIN_ROLE);
            if (roleOpt.isEmpty()) {
                throw new DomainException("Role not found: " + COMPANY_ADMIN_ROLE);
            }
            RoleEntity adminRole = roleOpt.get();
            CompanyUserEntity entity = new CompanyUserEntity();
            entity.setCompanyId(companyId);
            entity.setUserId(nomineeUserId);
            entity.setStatus(CompanyUserStatus.ACTIVE);
            entity.setInvitedBy(recoveredBy);
            entity.setCreatedAt(LocalDateTime.now());
            entity.setUpdatedAt(LocalDateTime.now());
            CompanyUserEntity saved = companyUserRepository.save(entity);
            CompanyUserRoleEntity link = new CompanyUserRoleEntity();
            link.setCompanyUserId(saved.getId());
            link.setRoleId(adminRole.getId());
            link.setGrantedAt(LocalDateTime.now());
            link.setGrantedBy(recoveredBy);
            companyUserRoleRepository.save(link);
            log.info("Tenant admin nominated by recovery companyId={} companyUserId={}", companyId, saved.getId());
            publisher.publishEvent(new TenantAdminAssigned(companyId, saved.getId(), recoveredBy));
            // ADR-022 rev.3 (RF-03): the recovery path creates an ACTIVE membership, so it is one of
            // the six producers of the personal-folder state. Published directly here, like
            // TenantAdminAssigned above and for the same reason: the recovery service is a different
            // class from the membership service, and the event, not a shared bean, is the contract.
            publisher.publishEvent(new TenantMembershipActivated(companyId, saved.getId(), recoveredBy));
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to nominate tenant admin: " + e.getMessage(), e);
        }
    }
}
