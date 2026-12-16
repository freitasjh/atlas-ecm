package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditPurgeResult;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclAuditPurgeRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit gate for {@link AclAuditPurgePortImpl} (RT-006, C-11/ADR-001): SPEC
 * section 5.5 frozen surface — {@code @Transactional(REQUIRES_NEW)} per batch
 * on the port bean, result projection, count parity with the purge batch and
 * argument validation. The predicate behaviour itself (floor, policy
 * extension, active hold, live-child guard) is proven against PostgreSQL in
 * LegalHoldIT / RetentionPurgeJobIT(f); here the repository is the seam.
 */
@ExtendWith(MockitoExtension.class)
class AclAuditPurgePortImplTest {

    private static final UUID COMPANY_ID = UUID.fromString("e6000000-0000-4000-8000-000000000002");
    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 12, 15, 12, 0, 0, 0, ZoneOffset.UTC);

    @Mock
    private AclAuditPurgeRepository repository;

    @InjectMocks
    private AclAuditPurgePortImpl port;

    @Test
    @DisplayName("purgeExpiredBatch projects (eventsDeleted, operationsDeleted) from one repository batch")
    void purgeProjectsCounts() {
        when(repository.deleteExpiredBatch(NOW, COMPANY_ID, 500))
                .thenReturn(new AclAuditPurgeRepository.DeletedCounts(2, 1));

        AclAuditPurgeResult result = port.purgeExpiredBatch(NOW, COMPANY_ID, 500);

        assertThat(result.eventsDeleted()).isEqualTo(2);
        assertThat(result.operationsDeleted()).isEqualTo(1);
        verify(repository).deleteExpiredBatch(NOW, COMPANY_ID, 500);
    }

    @Test
    @DisplayName("purgeExpiredBatch with null company is the global form (null passed through)")
    void purgeGlobalPassesNullCompany() {
        when(repository.deleteExpiredBatch(NOW, null, 500))
                .thenReturn(new AclAuditPurgeRepository.DeletedCounts(0, 0));

        AclAuditPurgeResult result = port.purgeExpiredBatch(NOW, null, 500);

        assertThat(result.eventsDeleted()).isZero();
        assertThat(result.operationsDeleted()).isZero();
        verify(repository).deleteExpiredBatch(NOW, null, 500);
    }

    @Test
    @DisplayName("countExpirable delegates to the mirrored count (dry-run parity surface)")
    void countDelegates() {
        when(repository.countExpirable(NOW, COMPANY_ID)).thenReturn(4L);

        assertThat(port.countExpirable(NOW, COMPANY_ID)).isEqualTo(4L);
        verify(repository).countExpirable(NOW, COMPANY_ID);
        verify(repository, never()).deleteExpiredBatch(NOW, COMPANY_ID, 500);
    }

    @Test
    @DisplayName("null now is rejected before the repository is touched")
    void nullNowRejected() {
        assertThatThrownBy(() -> port.purgeExpiredBatch(null, COMPANY_ID, 10))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> port.countExpirable(null, COMPANY_ID))
                .isInstanceOf(NullPointerException.class);
        verify(repository, never()).deleteExpiredBatch(NOW, COMPANY_ID, 10);
    }

    @Test
    @DisplayName("purgeExpiredBatch is @Transactional(REQUIRES_NEW) on the port bean (one batch = one short tx)")
    void purgeIsRequiresNew() throws Exception {
        Method method = AclAuditPurgePortImpl.class.getMethod("purgeExpiredBatch",
                OffsetDateTime.class, UUID.class, int.class);
        Transactional transactional = method.getAnnotation(Transactional.class);
        assertThat(transactional).as("purgeExpiredBatch").isNotNull();
        assertThat(transactional.propagation()).as("purgeExpiredBatch")
                .isEqualTo(Propagation.REQUIRES_NEW);
    }
}
