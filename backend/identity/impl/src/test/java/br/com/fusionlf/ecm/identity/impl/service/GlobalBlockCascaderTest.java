package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockOrigin;
import br.com.fusionlf.ecm.identity.api.domain.SuspensionSource;
import br.com.fusionlf.ecm.identity.api.events.IdentityGlobalBlock;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.IdentityGlobalBlockAuditEntity;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.IdentityGlobalBlockAuditRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class GlobalBlockCascaderTest {

    @Mock
    private CompanyUserRepository companyUserRepository;

    @Mock
    private IdentityGlobalBlockAuditRepository auditRepository;

    @Mock
    private ApplicationEventPublisher publisher;

    @InjectMocks
    private GlobalBlockCascader cascader;

    private CompanyUserEntity membership(CompanyUserStatus status) {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(UUID.randomUUID());
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(status);
        return entity;
    }

    @Test
    void whenActive_thenPersistsAuditAndEventWithOriginAndTenant() {
        CompanyUserEntity entity = membership(CompanyUserStatus.ACTIVE);
        UUID by = UUID.randomUUID();

        boolean transitioned = cascader.cascade(entity, GlobalBlockOrigin.BACKFILL, by);

        assertThat(transitioned).isTrue();
        assertThat(entity.getStatus()).isEqualTo(CompanyUserStatus.SUSPENDED);
        assertThat(entity.getSuspensionSource()).isEqualTo(SuspensionSource.GLOBAL_BLOCK);
        verify(companyUserRepository).update(entity);
        ArgumentCaptor<IdentityGlobalBlockAuditEntity> audit =
                ArgumentCaptor.forClass(IdentityGlobalBlockAuditEntity.class);
        verify(auditRepository).save(audit.capture());
        assertThat(audit.getValue().getAction())
                .isEqualTo(IdentityGlobalBlockAuditEntity.ACTION)
                .isEqualTo("IDENTITY_GLOBAL_BLOCK");
        assertThat(audit.getValue().getOrigin()).isEqualTo(GlobalBlockOrigin.BACKFILL);
        assertThat(audit.getValue().getCompanyId()).isEqualTo(entity.getCompanyId());
        assertThat(audit.getValue().getUserId()).isEqualTo(entity.getUserId());
        assertThat(audit.getValue().getOccurredAt())
                .as("A-2: the durable audit instant must be absolute (Instant), not a zone-less wall clock")
                .isInstanceOf(Instant.class)
                .isNotNull();
        ArgumentCaptor<IdentityGlobalBlock> event =
                ArgumentCaptor.forClass(IdentityGlobalBlock.class);
        verify(publisher).publishEvent(event.capture());
        assertThat(event.getValue().getCompanyId()).isEqualTo(entity.getCompanyId());
        assertThat(event.getValue().getOrigin()).isEqualTo(GlobalBlockOrigin.BACKFILL);
    }

    @Test
    void whenNotActive_thenWritesNothingAtAll() {
        CompanyUserEntity entity = membership(CompanyUserStatus.BLOCKED);

        boolean transitioned = cascader.cascade(entity, GlobalBlockOrigin.RUNTIME, UUID.randomUUID());

        assertThat(transitioned).isFalse();
        verifyNoInteractions(companyUserRepository);
        verifyNoInteractions(auditRepository);
        verifyNoInteractions(publisher);
    }
}
