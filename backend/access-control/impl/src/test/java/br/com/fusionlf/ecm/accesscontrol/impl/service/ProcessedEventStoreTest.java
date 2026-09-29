package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.impl.repository.ProcessedEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProcessedEventStoreTest {

    @Mock
    private ProcessedEventRepository repository;

    @InjectMocks
    private ProcessedEventStore store;

    @Test
    @DisplayName("whenFirstDelivery_thenMarkedProcessed")
    void whenFirstDelivery_thenMarkedProcessed() {
        UUID eventId = UUID.randomUUID();
        when(repository.insertIfAbsent(eq("acl-revocation"), eq("k:v1"), eq(eventId))).thenReturn(1);

        assertThat(store.markProcessed("acl-revocation", "k:v1", eventId)).isTrue();
    }

    @Test
    @DisplayName("whenRedelivered_thenNoOp")
    void whenRedelivered_thenNoOp() {
        UUID eventId = UUID.randomUUID();
        when(repository.insertIfAbsent(any(), any(), any())).thenReturn(1, 0);

        assertThat(store.markProcessed("acl-revocation", "k:v1", eventId)).isTrue();
        assertThat(store.markProcessed("acl-revocation", "k:v1", eventId)).isFalse();
    }

    @Test
    @DisplayName("whenDuplicateProcessOnce_thenActionRunsOnce")
    void whenDuplicateProcessOnce_thenActionRunsOnce() {
        AtomicInteger runs = new AtomicInteger();
        doReturn(1, 0).when(repository).insertIfAbsent(any(), any(), any());

        boolean first = store.processOnce("c", "k", UUID.randomUUID(), runs::incrementAndGet);
        boolean second = store.processOnce("c", "k", UUID.randomUUID(), runs::incrementAndGet);

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(runs.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("whenInvalidArgs_thenThrow")
    void whenInvalidArgs_thenThrow() {
        assertThatThrownBy(() -> store.markProcessed(null, "k", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.markProcessed("c", " ", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("whenIsProcessed_thenDelegateToRepository")
    void whenIsProcessed_thenDelegateToRepository() {
        when(repository.existsByConsumerAndKey("c", "k")).thenReturn(true);

        assertThat(store.isProcessed("c", "k")).isTrue();
        verify(repository).existsByConsumerAndKey("c", "k");
    }
}
