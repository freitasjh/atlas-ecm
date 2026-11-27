package br.com.fusionlf.ecm.platform.impl;

import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import br.com.fusionlf.ecm.platform.impl.repository.OutboxEventRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxWriterTest {

    private static final UUID ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID COMPANY_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");

    @Mock
    private OutboxEventRepository repository;

    private SimpleMeterRegistry meterRegistry;
    private OutboxWriter writer;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        writer = new OutboxWriter(repository, meterRegistry);
        TransactionSynchronizationManager.clear();
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void publishRejectsMissingTransaction() {
        TransactionSynchronizationManager.clear();

        assertThatThrownBy(() -> writer.publish(event()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("transaction");
        verifyNoInteractions(repository);
        assertThat(meterRegistry.find("outbox_rows_written").counter()).isNull();
    }

    @Test
    void publishRejectsMissingCompanyId() {
        OutboundEvent noTenant = mock(OutboundEvent.class);
        when(noTenant.companyId()).thenReturn(null);

        assertThatThrownBy(() -> writer.publish(noTenant))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("companyId");
        verifyNoInteractions(repository);
    }

    @Test
    void publishCountsOnlyCommittedRows() {
        when(repository.insertIfAbsent(any(OutboundEvent.class))).thenReturn(1);
        OutboundEvent event = event();

        writer.publish(event);

        ArgumentCaptor<OutboundEvent> captor = ArgumentCaptor.forClass(OutboundEvent.class);
        verify(repository).insertIfAbsent(captor.capture());
        assertThat(captor.getValue()).isEqualTo(event);
        assertThat(meterRegistry.find("outbox_rows_written").counter()).isNull();

        TransactionSynchronizationManager.getSynchronizations().get(0).afterCommit();
        assertThat(meterRegistry.get("outbox_rows_written").counter().count()).isEqualTo(1.0);
    }

    @Test
    void publishWithoutSynchronizationCountsImmediately() {
        TransactionSynchronizationManager.clear();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        when(repository.insertIfAbsent(any(OutboundEvent.class))).thenReturn(1);

        writer.publish(event());

        assertThat(meterRegistry.get("outbox_rows_written").counter().count()).isEqualTo(1.0);
    }

    @Test
    void duplicateKeyIsNoOp() {
        OutboundEvent event = event();
        when(repository.insertIfAbsent(event)).thenReturn(0);

        writer.publish(event);

        verify(repository).insertIfAbsent(event);
        assertThat(meterRegistry.find("outbox_rows_written").counter()).isNull();
    }

    @Test
    void publishDoesNotReadCompanyContext() throws IOException {
        String source = Files.readString(findSource(), StandardCharsets.UTF_8);
        assertThat(source).doesNotContain("CompanyContext");
    }

    private static OutboundEvent event() {
        return new OutboundEvent(ID, COMPANY_ID, "atlas.platform.test.probe.v1", "Probe",
                "probe-1", "probe-1", "{\"probe\":true}", Instant.parse("2026-12-03T10:15:30Z"));
    }

    private static Path findSource() {
        String relative = "src/main/java/br/com/fusionlf/ecm/platform/impl/OutboxWriter.java";
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate : List.of(here.resolve(relative), here.resolve("platform/impl").resolve(relative),
                here.resolve("../platform/impl").resolve(relative))) {
            Path normalized = candidate.normalize();
            if (Files.isRegularFile(normalized)) {
                return normalized;
            }
        }
        throw new IllegalStateException("OutboxWriter.java not found from " + here);
    }
}
