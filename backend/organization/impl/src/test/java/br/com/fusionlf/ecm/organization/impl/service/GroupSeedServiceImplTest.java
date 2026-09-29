package br.com.fusionlf.ecm.organization.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;
import br.com.fusionlf.ecm.organization.impl.fake.GroupFake;
import br.com.fusionlf.ecm.organization.impl.repository.GroupRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GroupSeedServiceImplTest {

    @Mock
    private GroupRepository repository;
    @Mock
    private DomainEventPublisher publisher;

    @InjectMocks
    private GroupSeedServiceImpl service;

    @BeforeEach
    void setUp() {
        CompanyContext.set(GroupFake.companyId(), UUID.randomUUID(), List.of("COMPANY_ADMIN"));
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenSystemExists_thenReturnExisting")
    void whenSystemExists_thenReturnExisting() {
        GroupEntity existing = GroupFake.fakeSystemEntity();
        doReturn(Optional.of(existing)).when(repository).findSystemByCompany(GroupFake.companyId());

        Group result = service.ensureSystemGroup();

        assertThat(result.getCode()).isEqualTo("ADMINISTRADORES");
        verify(repository).findSystemByCompany(GroupFake.companyId());
    }

    @Test
    @DisplayName("whenSystemMissing_thenCreateAdministradores")
    void whenSystemMissing_thenCreateAdministradores() {
        doReturn(Optional.empty()).when(repository).findSystemByCompany(GroupFake.companyId());
        GroupEntity saved = GroupFake.fakeSystemEntity();
        doReturn(saved).when(repository).save(any(GroupEntity.class));

        Group result = service.ensureSystemGroup();

        assertThat(result.getCode()).isEqualTo("ADMINISTRADORES");
        verify(publisher).publish(any());
    }

    @Test
    @DisplayName("whenSeedRace_thenReselectExisting")
    void whenSeedRace_thenReselectExisting() {
        GroupEntity existing = GroupFake.fakeSystemEntity();
        doReturn(Optional.empty(), Optional.of(existing)).when(repository).findSystemByCompany(GroupFake.companyId());
        doThrow(new DataIntegrityViolationException("uq")).when(repository).save(any(GroupEntity.class));

        Group result = service.ensureSystemGroup();

        assertThat(result.getCode()).isEqualTo("ADMINISTRADORES");
    }
}
