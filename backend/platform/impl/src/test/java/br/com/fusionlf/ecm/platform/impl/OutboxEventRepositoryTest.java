package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import br.com.fusionlf.ecm.platform.impl.repository.OutboxEventRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxEventRepositoryTest {

    private static final UUID ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-03T10:15:30Z");

    @Mock
    private EntityManager entityManager;
    @Mock
    private Query query;

    private OutboxEventRepository repository;

    @BeforeEach
    void setUp() {
        repository = new OutboxEventRepository(entityManager);
    }

    @Test
    void insertBindsProducerOccurredAt() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);

        repository.insertIfAbsent(event());

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue()).contains("occurred_at", ":occurredAt");
        verify(query).setParameter("occurredAt", OCCURRED_AT);
    }

    @Test
    void markDeliveredAndBackoffBindInstantsDirectly() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        Instant now = Instant.parse("2026-12-03T11:00:00Z");

        repository.markDelivered(ID, now);
        repository.markPendingWithBackoff(ID, 2, now, "EventDeliveryException");

        verify(query).setParameter("deliveredAt", now);
        verify(query).setParameter("nextAttemptAt", now);
    }

    @Test
    void markDeadNeverTouchesDeliveredAt() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);

        repository.markDead(ID, 5);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue())
                .contains("status = 'DEAD'", "attempts = :attempts")
                .doesNotContain("delivered_at");
        verify(query, never()).setParameter(eq("deliveredAt"), any());
    }

    private static OutboundEvent event() {
        return new OutboundEvent(ID, UUID.fromString("22222222-2222-4222-8222-222222222222"),
                "atlas.platform.test.probe.v1", "Probe", "probe-1", "probe-1", "{}", OCCURRED_AT);
    }
}
