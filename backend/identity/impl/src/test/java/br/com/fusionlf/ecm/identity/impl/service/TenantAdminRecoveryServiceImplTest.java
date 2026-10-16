package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.RoleType;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned;
import br.com.fusionlf.ecm.identity.api.exception.RecoveryPreconditionFailedException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.RoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.repository.ActiveAdminCarrierCounter;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.RoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TenantAdminRecoveryServiceImplTest {

    @Mock
    private ActiveAdminCarrierCounter carrierCounter;

    @Mock
    private CompanyUserRepository companyUserRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private CompanyUserRoleRepository companyUserRoleRepository;

    @Mock
    private ApplicationEventPublisher publisher;

    @InjectMocks
    private TenantAdminRecoveryServiceImpl service;

    private static UserEntity activeUser(UUID id) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setEmail("nominee@recovery.local");
        user.setName("Nominee");
        user.setGlobalStatus(UserStatus.ACTIVE);
        return user;
    }

    private static RoleEntity companyAdminRole() {
        RoleEntity role = new RoleEntity();
        role.setId(UUID.randomUUID());
        role.setCode("COMPANY_ADMIN");
        role.setType(RoleType.COMPANY);
        return role;
    }

    @Test
    void whenNominateInTenantWithoutActiveAdmin_thenCreatesActiveAdminAndPublishesEvent() {
        UUID companyId = UUID.randomUUID();
        UUID nomineeUserId = UUID.randomUUID();
        UUID recoveredBy = UUID.randomUUID();
        UUID savedMembershipId = UUID.randomUUID();

        doReturn(0L).when(carrierCounter).countActiveAdmins(companyId);
        doReturn(Optional.of(activeUser(nomineeUserId))).when(userRepository).findById(nomineeUserId);
        doReturn(false).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, nomineeUserId);
        doReturn(Optional.of(companyAdminRole())).when(roleRepository).findByCode("COMPANY_ADMIN");
        CompanyUserEntity saved = new CompanyUserEntity();
        saved.setId(savedMembershipId);
        saved.setCompanyId(companyId);
        saved.setUserId(nomineeUserId);
        saved.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(saved).when(companyUserRepository).save(any(CompanyUserEntity.class));
        doReturn(new CompanyUserRoleEntity()).when(companyUserRoleRepository).save(any(CompanyUserRoleEntity.class));

        var result = service.nominate(companyId, nomineeUserId, recoveredBy);

        assertThat(result.getCompanyId()).isEqualTo(companyId);
        assertThat(result.getUserId()).isEqualTo(nomineeUserId);
        assertThat(result.getStatus()).isEqualTo(CompanyUserStatus.ACTIVE);
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(publisher, org.mockito.Mockito.atLeastOnce()).publishEvent(captor.capture());
        TenantAdminAssigned event = captor.getAllValues().stream()
                .filter(TenantAdminAssigned.class::isInstance)
                .map(TenantAdminAssigned.class::cast)
                .findFirst()
                .orElseThrow();
        assertThat(event.getCompanyId()).isEqualTo(companyId);
        assertThat(event.getCompanyUserId()).isEqualTo(savedMembershipId);
        // ADR-022 rev.3 (RF-03): the recovery path also announces the ACTIVE membership so the
        // personal folder is provisioned in the same transaction.
        assertThat(captor.getAllValues())
                .anyMatch(br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated.class::isInstance);
    }

    @Test
    void whenNominateInTenantWithActiveAdmin_thenThrowsRecoveryPreconditionFailed() {
        UUID companyId = UUID.randomUUID();
        UUID nomineeUserId = UUID.randomUUID();

        doReturn(1L).when(carrierCounter).countActiveAdmins(companyId);

        assertThatThrownBy(() -> service.nominate(companyId, nomineeUserId, UUID.randomUUID()))
                .isInstanceOf(RecoveryPreconditionFailedException.class);
        verify(companyUserRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void whenNominateBlockedGlobalUser_thenThrowsRecoveryPreconditionFailed() {
        UUID companyId = UUID.randomUUID();
        UUID nomineeUserId = UUID.randomUUID();

        doReturn(0L).when(carrierCounter).countActiveAdmins(companyId);
        UserEntity blocked = activeUser(nomineeUserId);
        blocked.setGlobalStatus(UserStatus.BLOCKED_GLOBAL);
        doReturn(Optional.of(blocked)).when(userRepository).findById(nomineeUserId);

        assertThatThrownBy(() -> service.nominate(companyId, nomineeUserId, UUID.randomUUID()))
                .isInstanceOf(RecoveryPreconditionFailedException.class);
        verify(companyUserRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void whenNominateExistingMembership_thenThrowsUserAlreadyExists() {
        UUID companyId = UUID.randomUUID();
        UUID nomineeUserId = UUID.randomUUID();

        doReturn(0L).when(carrierCounter).countActiveAdmins(companyId);
        doReturn(Optional.of(activeUser(nomineeUserId))).when(userRepository).findById(nomineeUserId);
        doReturn(true).when(companyUserRepository).existsByCompanyIdAndUserId(companyId, nomineeUserId);

        assertThatThrownBy(() -> service.nominate(companyId, nomineeUserId, UUID.randomUUID()))
                .isInstanceOf(UserAlreadyExistsException.class);
        verify(companyUserRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }
}
