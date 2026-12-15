package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockOrigin;
import br.com.fusionlf.ecm.identity.api.domain.SuspensionSource;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.events.IdentityGlobalBlock;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.infra.security.RateLimiter;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.IdentityGlobalBlockAuditRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class UserServiceImplCascadeTest {

    @Mock
    private UserRepository repository;

    @Mock
    private CompanyUserRepository companyUserRepository;

    @Mock
    private AuthenticationProvider authenticationProvider;

    @Mock
    private RateLimiter rateLimiter;

    @Mock
    private IdentityGlobalBlockAuditRepository auditRepository;

    @Mock
    private ApplicationEventPublisher publisher;

    @Mock
    private AuditRecorder auditRecorder;

    private UserServiceImpl service;

    @BeforeEach
    void wireRealCascader() {
        GlobalBlockCascader cascader =
                new GlobalBlockCascader(companyUserRepository, auditRepository, publisher);
        service = new UserServiceImpl(repository, companyUserRepository,
                authenticationProvider, rateLimiter, cascader, auditRecorder);
    }

    private UserEntity activeUser(UUID id) {
        UserEntity entity = new UserEntity();
        entity.setId(id);
        entity.setEmail("victim@example.invalid");
        entity.setName("Victim");
        entity.setGlobalStatus(UserStatus.ACTIVE);
        return entity;
    }

    private CompanyUserEntity membership(UUID companyId, UUID userId, CompanyUserStatus status) {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setUserId(userId);
        entity.setStatus(status);
        return entity;
    }

    @Test
    void whenBlockGlobal_thenSuspendsEveryActiveMembershipInEveryTenant() {
        UUID userId = UUID.randomUUID();
        UUID companyA = UUID.randomUUID();
        UUID companyB = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        CompanyUserEntity inA = membership(companyA, userId, CompanyUserStatus.ACTIVE);
        CompanyUserEntity inB = membership(companyB, userId, CompanyUserStatus.ACTIVE);
        CompanyUserEntity blockedInB = membership(companyB, userId, CompanyUserStatus.BLOCKED);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(user)).when(repository).findById(userId);
        doReturn(List.of(inA, inB, blockedInB)).when(companyUserRepository).findActiveByUserId(userId);

        service.blockGlobal(userId, "platform decision");

        assertThat(user.getGlobalStatus()).isEqualTo(UserStatus.BLOCKED_GLOBAL);
        assertThat(inA.getStatus()).isEqualTo(CompanyUserStatus.SUSPENDED);
        assertThat(inA.getSuspensionSource()).isEqualTo(SuspensionSource.GLOBAL_BLOCK);
        assertThat(inB.getStatus()).isEqualTo(CompanyUserStatus.SUSPENDED);
        assertThat(inB.getSuspensionSource()).isEqualTo(SuspensionSource.GLOBAL_BLOCK);
        assertThat(blockedInB.getStatus())
                .as("non-ACTIVE memberships are not part of the cascade")
                .isEqualTo(CompanyUserStatus.BLOCKED);
        verify(companyUserRepository).update(inA);
        verify(companyUserRepository).update(inB);
        verify(companyUserRepository, never()).update(blockedInB);
        verify(auditRepository, times(2)).save(any());
        ArgumentCaptor<IdentityGlobalBlock> events =
                ArgumentCaptor.forClass(IdentityGlobalBlock.class);
        verify(publisher, times(2)).publishEvent(events.capture());
        assertThat(events.getAllValues()).hasSize(2);
        assertThat(events.getAllValues())
                .allMatch(event -> event.getOrigin() == GlobalBlockOrigin.RUNTIME
                        && event.getUserId().equals(userId));
        assertThat(events.getAllValues().stream().map(IdentityGlobalBlock::getCompanyId).toList())
                .containsExactlyInAnyOrder(companyA, companyB);
    }

    @Test
    void whenBlockGlobal_thenAlreadySuspendedMembershipIsNeverRemarked() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        CompanyUserEntity alreadySuspended = membership(companyId, userId, CompanyUserStatus.SUSPENDED);
        doReturn(true).when(rateLimiter).tryAcquireByIp(any());
        doReturn(Optional.of(user)).when(repository).findById(userId);
        doReturn(List.of(alreadySuspended)).when(companyUserRepository).findActiveByUserId(userId);

        service.blockGlobal(userId, "platform decision");

        assertThat(alreadySuspended.getStatus()).isEqualTo(CompanyUserStatus.SUSPENDED);
        assertThat(alreadySuspended.getSuspensionSource())
                .as("no provenance is fabricated for a row the cascade did not transition")
                .isNull();
        verifyNoInteractions(auditRepository);
        verifyNoInteractions(publisher);
    }

    @Test
    void whenUnblockGlobal_thenMembershipsAreNeverRestored() {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        user.setGlobalStatus(UserStatus.BLOCKED_GLOBAL);
        doReturn(Optional.of(user)).when(repository).findById(userId);

        service.unblockGlobal(userId);

        assertThat(user.getGlobalStatus()).isEqualTo(UserStatus.ACTIVE);
        verifyNoInteractions(companyUserRepository);
        verifyNoInteractions(auditRepository);
        verifyNoInteractions(publisher);
    }
}
