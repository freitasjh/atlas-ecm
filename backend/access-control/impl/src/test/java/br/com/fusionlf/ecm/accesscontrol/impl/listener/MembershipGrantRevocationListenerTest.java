package br.com.fusionlf.ecm.accesscontrol.impl.listener;

import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.service.ProcessedEventStore;
import br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked;
import br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved;
import br.com.fusionlf.ecm.organization.api.events.GroupDeleted;
import br.com.fusionlf.ecm.organization.api.events.GroupMemberRemoved;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * B6.3 — membership/group event semantics.
 *
 * <ul>
 *   <li>{@code GroupMemberRemoved}: preserves direct grants, revokes nothing.</li>
 *   <li>{@code CompanyMembershipBlocked/Removed}: no grant mutation at all
 *       (rows stay dormant); the request-time ACTIVE check is the authority.</li>
 *   <li>{@code GroupDeleted}: revokes the group subject only, once per
 *       {@code processed_event(consumer, idempotency_key)}.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class MembershipGrantRevocationListenerTest {

    @Mock
    private NodeGrantRepository repository;
    @Mock
    private ProcessedEventStore store;

    @InjectMocks
    private MembershipGrantRevocationListener listener;

    private void stubRunOnce() {
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(3)).run();
            return true;
        }).when(store).processOnce(anyString(), anyString(), any(), any(Runnable.class));
    }

    @Test
    @DisplayName("whenGroupMemberRemoved_thenDirectGrantsPreservedAndNoRevoke")
    void whenGroupMemberRemoved_thenDirectGrantsPreservedAndNoRevoke() {
        stubRunOnce();
        GroupMemberRemoved event = new GroupMemberRemoved(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        listener.onGroupMemberRemoved(event);

        verify(store).processOnce(eq(MembershipGrantRevocationListener.CONSUMER),
                eq(event.idempotencyKey()), eq(event.getEventId()), any(Runnable.class));
        verify(repository, never()).deleteByGroupSubject(any(), any());
    }

    @Test
    @DisplayName("whenGroupMemberRemovedReplayed_thenNoOp")
    void whenGroupMemberRemovedReplayed_thenNoOp() {
        doReturn(false).when(store).processOnce(anyString(), anyString(), any(), any(Runnable.class));
        GroupMemberRemoved event = new GroupMemberRemoved(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        listener.onGroupMemberRemoved(event);

        verify(repository, never()).deleteByGroupSubject(any(), any());
    }

    @Test
    @DisplayName("whenMembershipBlocked_thenGrantsStayDormant")
    void whenMembershipBlocked_thenGrantsStayDormant() {
        stubRunOnce();
        CompanyMembershipBlocked event = new CompanyMembershipBlocked(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        listener.onCompanyMembershipBlocked(event);

        verify(store).processOnce(eq(MembershipGrantRevocationListener.CONSUMER),
                eq(event.idempotencyKey()), eq(event.getEventId()), any(Runnable.class));
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("whenMembershipRemoved_thenGrantsStayDormant")
    void whenMembershipRemoved_thenGrantsStayDormant() {
        stubRunOnce();
        CompanyMembershipRemoved event = new CompanyMembershipRemoved(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        listener.onCompanyMembershipRemoved(event);

        verify(store).processOnce(eq(MembershipGrantRevocationListener.CONSUMER),
                eq(event.idempotencyKey()), eq(event.getEventId()), any(Runnable.class));
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("whenMembershipRemovedReplayed_thenNoOp")
    void whenMembershipRemovedReplayed_thenNoOp() {
        doReturn(false).when(store).processOnce(anyString(), anyString(), any(), any(Runnable.class));

        listener.onCompanyMembershipRemoved(new CompanyMembershipRemoved(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()));

        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("whenGroupDeleted_thenGroupGrantsBulkRevoked")
    void whenGroupDeleted_thenGroupGrantsBulkRevoked() {
        stubRunOnce();
        UUID companyId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        GroupDeleted event = new GroupDeleted(companyId, groupId, UUID.randomUUID());
        doReturn(3).when(repository).deleteByGroupSubject(companyId, groupId);

        listener.onGroupDeleted(event);

        verify(repository).deleteByGroupSubject(companyId, groupId);
    }

    @Test
    @DisplayName("whenGroupDeletedOfNullScope_thenIgnored")
    void whenGroupDeletedOfNullScope_thenIgnored() {
        listener.onGroupDeleted(null);
        listener.onGroupDeleted(new GroupDeleted(null, UUID.randomUUID(), UUID.randomUUID()));
        listener.onGroupDeleted(new GroupDeleted(UUID.randomUUID(), null, UUID.randomUUID()));
        listener.onGroupMemberRemoved(null);
        listener.onCompanyMembershipBlocked(null);
        listener.onCompanyMembershipRemoved(null);

        verifyNoInteractions(store, repository);
    }

    @Test
    @DisplayName("whenDuplicateEvent_thenNoOp")
    void whenDuplicateEvent_thenNoOp() {
        doReturn(false).when(store).processOnce(anyString(), anyString(), any(), any(Runnable.class));
        GroupDeleted event = new GroupDeleted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        listener.onGroupDeleted(event);

        verify(repository, never()).deleteByGroupSubject(any(), any());
    }

    @Test
    @DisplayName("whenConcurrentRedelivery_thenExactlyOneEffectiveRevoke")
    void whenConcurrentRedelivery_thenExactlyOneEffectiveRevoke() throws Exception {
        AtomicInteger firstDeliveries = new AtomicInteger();
        AtomicBoolean alreadyProcessed = new AtomicBoolean(false);
        doAnswer(invocation -> {
            if (alreadyProcessed.compareAndSet(false, true)) {
                firstDeliveries.incrementAndGet();
                ((Runnable) invocation.getArgument(3)).run();
                return true;
            }
            return false;
        }).when(store).processOnce(anyString(), anyString(), any(), any(Runnable.class));
        UUID companyId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        doReturn(2).when(repository).deleteByGroupSubject(companyId, groupId);
        GroupDeleted event = new GroupDeleted(companyId, groupId, UUID.randomUUID());

        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    listener.onGroupDeleted(event);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
            thread.setDaemon(true);
            thread.start();
        }
        start.countDown();
        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        assertThat(firstDeliveries.get()).isEqualTo(1);
        verify(repository, org.mockito.Mockito.times(1)).deleteByGroupSubject(companyId, groupId);
    }
}
