package br.com.fusionlf.ecm.document.impl.events;

import br.com.fusionlf.ecm.document.api.domain.DocumentLock;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.platform.api.AsyncDomainEventPublisher;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class DocumentLockEventPublisherTest {

    @Mock
    private AsyncDomainEventPublisher publisher;

    private final ObjectMapper mapper = new ObjectMapper();
    private DocumentLockEventPublisher events;

    private final UUID companyId = UUID.randomUUID();
    private final UUID documentId = UUID.randomUUID();
    private final UUID lockToken = UUID.randomUUID();
    private final UUID holderId = UUID.randomUUID();
    private final UUID baseVersionId = UUID.randomUUID();
    private final Instant occurredAt = Instant.parse("2026-12-16T12:00:00Z");

    @BeforeEach
    void setUp() {
        events = new DocumentLockEventPublisher(publisher);
    }

    @Test
    @DisplayName("DocumentCheckedOut wire fields, idempotency key and aggregate are frozen")
    void whenCheckedOut_thenWireContractIsFrozen() throws Exception {
        DocumentLock lock = new DocumentLock(documentId, companyId, lockToken, holderId, baseVersionId,
                "editing the contract", occurredAt.minusSeconds(60), occurredAt.plusSeconds(3600), occurredAt);

        events.checkedOut(companyId, lock, occurredAt);

        OutboundEvent event = capture();
        assertThat(event.eventType()).isEqualTo("DocumentCheckedOut");
        assertThat(event.aggregateType()).isEqualTo("DOCUMENT");
        assertThat(event.aggregateId()).isEqualTo(documentId.toString());
        assertThat(event.companyId()).isEqualTo(companyId);
        assertThat(event.idempotencyKey())
                .isEqualTo("document-lock:" + documentId + ":" + lockToken + ":checked-out");
        assertThat(event.occurredAt()).isEqualTo(occurredAt);

        JsonNode payload = mapper.readTree(event.payloadJson());
        assertThat(keys(payload)).containsExactlyInAnyOrder("documentId", "companyId", "holderCompanyUserId",
                "lockToken", "baseVersionId", "comment", "acquiredAt", "expiresAt");
        assertThat(payload.get("documentId").asText()).isEqualTo(documentId.toString());
        assertThat(payload.get("holderCompanyUserId").asText()).isEqualTo(holderId.toString());
        assertThat(payload.get("baseVersionId").asText()).isEqualTo(baseVersionId.toString());
        assertThat(payload.get("acquiredAt").asText()).isEqualTo(occurredAt.minusSeconds(60).toString());
        assertThat(payload.get("expiresAt").asText()).isEqualTo(occurredAt.plusSeconds(3600).toString());
    }

    @Test
    @DisplayName("BE-05: DocumentCheckedIn wire fields, idempotency key and aggregate are frozen")
    void whenCheckedIn_thenWireContractIsFrozen() throws Exception {
        events.checkedIn(companyId, documentId, holderId, lockToken, baseVersionId, 3,
                VersionKind.MAJOR, "completed clause seven", occurredAt);

        OutboundEvent event = capture();
        assertThat(event.eventType()).isEqualTo("DocumentCheckedIn");
        assertThat(event.aggregateType()).isEqualTo("DOCUMENT");
        assertThat(event.aggregateId()).isEqualTo(documentId.toString());
        assertThat(event.companyId()).isEqualTo(companyId);
        assertThat(event.idempotencyKey())
                .isEqualTo("document-lock:" + documentId + ":" + lockToken + ":checked-in");
        assertThat(event.occurredAt()).isEqualTo(occurredAt);

        JsonNode payload = mapper.readTree(event.payloadJson());
        assertThat(keys(payload)).containsExactlyInAnyOrder("documentId", "companyId", "actorCompanyUserId",
                "lockToken", "baseVersionId", "versionNumber", "versionKind", "comment", "occurredAt");
        assertThat(payload.get("actorCompanyUserId").asText()).isEqualTo(holderId.toString());
        assertThat(payload.get("baseVersionId").asText()).isEqualTo(baseVersionId.toString());
        assertThat(payload.get("versionNumber").asInt()).isEqualTo(3);
        assertThat(payload.get("versionKind").asText()).isEqualTo("MAJOR");
        assertThat(payload.get("comment").asText()).isEqualTo("completed clause seven");
        assertThat(payload.get("occurredAt").asText()).isEqualTo(occurredAt.toString());
    }

    @Test
    @DisplayName("DocumentLockDiscarded wire fields and idempotency key are frozen")
    void whenDiscarded_thenWireContractIsFrozen() throws Exception {
        events.discarded(companyId, documentId, holderId, lockToken, occurredAt);

        OutboundEvent event = capture();
        assertThat(event.eventType()).isEqualTo("DocumentLockDiscarded");
        assertThat(event.aggregateType()).isEqualTo("DOCUMENT");
        assertThat(event.aggregateId()).isEqualTo(documentId.toString());
        assertThat(event.idempotencyKey())
                .isEqualTo("document-lock:" + documentId + ":" + lockToken + ":discarded");
        JsonNode payload = mapper.readTree(event.payloadJson());
        assertThat(keys(payload)).containsExactlyInAnyOrder("documentId", "companyId", "actorCompanyUserId",
                "lockToken", "occurredAt");
        assertThat(payload.get("actorCompanyUserId").asText()).isEqualTo(holderId.toString());
    }

    @Test
    @DisplayName("DocumentLockForceReleased wire fields and idempotency key are frozen")
    void whenForceReleased_thenWireContractIsFrozen() throws Exception {
        events.forceReleased(companyId, documentId, holderId, UUID.randomUUID(), lockToken,
                "stale editor", occurredAt);

        OutboundEvent event = capture();
        assertThat(event.eventType()).isEqualTo("DocumentLockForceReleased");
        assertThat(event.aggregateType()).isEqualTo("DOCUMENT");
        assertThat(event.aggregateId()).isEqualTo(documentId.toString());
        assertThat(event.idempotencyKey())
                .isEqualTo("document-lock:" + documentId + ":" + lockToken + ":force-unlocked");
        JsonNode payload = mapper.readTree(event.payloadJson());
        assertThat(keys(payload)).containsExactlyInAnyOrder("documentId", "companyId", "actorCompanyUserId",
                "previousHolderCompanyUserId", "lockToken", "reason", "occurredAt");
        assertThat(payload.get("reason").asText()).isEqualTo("stale editor");
    }

    @Test
    @DisplayName("no payload carries a secret, JWT, binary content or PII field")
    void whenPayloadSerialized_thenNoSecrets() {
        events.forceReleased(companyId, documentId, holderId, UUID.randomUUID(), lockToken, "stale",
                occurredAt);

        assertThat(capture().payloadJson())
                .doesNotContain("Bearer", "password", "jwt", "email", "contentHash", "storageKey");
    }

    private OutboundEvent capture() {
        ArgumentCaptor<OutboundEvent> captor = ArgumentCaptor.forClass(OutboundEvent.class);
        verify(publisher).publish(captor.capture());
        return captor.getValue();
    }

    private static java.util.Set<String> keys(JsonNode payload) {
        java.util.Set<String> keys = new java.util.HashSet<>();
        payload.fieldNames().forEachRemaining(keys::add);
        return keys;
    }
}
