package br.com.fusionlf.ecm.accesscontrol.impl.listener;

import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.accesscontrol.impl.service.ProcessedEventStore;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Bug {@code acl-seed-tenant-no-root}, class (c) second half: a membership that becomes an
 * active tenant administrator must leave the tenant with a usable root ACL.
 *
 * <p>The listener is the <b>only</b> ACL reaction to {@link TenantAdminAssigned}: it calls
 * the existing {@link RootGrantSeeder} (which delegates to the single {@code RootFolderWriter}),
 * so no second root-creation path is introduced. The effect and its
 * {@code processed_event} mark share the transaction, and a redelivery is a no-op.</p>
 */
@ExtendWith(MockitoExtension.class)
class TenantAdminRootGrantListenerTest {

    @Mock
    private RootGrantSeeder rootGrantSeeder;
    @Mock
    private ProcessedEventStore store;

    @InjectMocks
    private TenantAdminRootGrantListener listener;

    private void stubRunOnce() {
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(3)).run();
            return true;
        }).when(store).processOnce(anyString(), anyString(), any(), any(Runnable.class));
    }

    @Test
    @DisplayName("whenTenantAdminAssigned_thenRootSeedRunsForThatMembership")
    void whenTenantAdminAssigned_thenRootSeedRunsForThatMembership() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        stubRunOnce();

        listener.onTenantAdminAssigned(new TenantAdminAssigned(companyId, companyUserId, null));

        verify(rootGrantSeeder).seedRoot(companyId, companyUserId);
    }

    @Test
    @DisplayName("whenAlreadyProcessed_thenNoSecondSeed")
    void whenAlreadyProcessed_thenNoSecondSeed() {
        doReturn(false).when(store)
                .processOnce(anyString(), anyString(), any(), any(Runnable.class));

        listener.onTenantAdminAssigned(
                new TenantAdminAssigned(UUID.randomUUID(), UUID.randomUUID(), null));

        verifyNoInteractions(rootGrantSeeder);
    }

    @Test
    @DisplayName("whenEventIsNullOrIncomplete_thenNothingHappens")
    void whenEventIsNullOrIncomplete_thenNothingHappens() {
        listener.onTenantAdminAssigned(null);
        listener.onTenantAdminAssigned(new TenantAdminAssigned(null, UUID.randomUUID(), null));
        listener.onTenantAdminAssigned(new TenantAdminAssigned(UUID.randomUUID(), null, null));

        verifyNoInteractions(store);
        verifyNoInteractions(rootGrantSeeder);
    }

    @Test
    @DisplayName("whenSeedFails_thenFailurePropagatesSoTheMembershipIsNotLeftHalfProvisioned")
    void whenSeedFails_thenFailurePropagatesSoTheMembershipIsNotLeftHalfProvisioned() {
        UUID companyId = UUID.randomUUID();
        stubRunOnce();
        org.mockito.Mockito.doThrow(new DomainException("seed failed"))
                .when(rootGrantSeeder).seedRoot(any(), any());

        assertThatThrownBy(() -> listener.onTenantAdminAssigned(
                new TenantAdminAssigned(companyId, UUID.randomUUID(), null)))
                .isInstanceOf(DomainException.class);

        verify(store).processOnce(anyString(), anyString(), any(), any(Runnable.class));
    }

    @Test
    @DisplayName("whenDuplicateDelivery_thenTheSeederIsStillNotCalledTwice")
    void whenDuplicateDelivery_thenTheSeederIsStillNotCalledTwice() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        stubRunOnce();
        TenantAdminAssigned event = new TenantAdminAssigned(companyId, companyUserId, null);

        listener.onTenantAdminAssigned(event);
        doReturn(false).when(store)
                .processOnce(anyString(), anyString(), any(), any(Runnable.class));
        listener.onTenantAdminAssigned(event);

        verify(rootGrantSeeder).seedRoot(companyId, companyUserId);
    }

    @Test
    @DisplayName("whenConsumerNameIsDeclared_thenItIsStable")
    void whenConsumerNameIsDeclared_thenItIsStable() {
        assertThat(TenantAdminRootGrantListener.CONSUMER).isEqualTo("acl-root-bootstrap");
        verify(store, never()).isProcessed(anyString(), anyString());
    }
}
