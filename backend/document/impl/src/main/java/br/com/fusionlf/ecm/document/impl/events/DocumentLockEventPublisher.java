package br.com.fusionlf.ecm.document.impl.events;

import br.com.fusionlf.ecm.document.api.domain.DocumentLock;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.platform.api.AsyncDomainEventPublisher;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Single point where the C-09 wire contract is assembled; the rest of document/impl stays pure. */
@Component
public class DocumentLockEventPublisher {

    private static final String AGGREGATE_TYPE = "DOCUMENT";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AsyncDomainEventPublisher publisher;

    public DocumentLockEventPublisher(AsyncDomainEventPublisher publisher) {
        this.publisher = Objects.requireNonNull(publisher, "publisher");
    }

    public void checkedOut(UUID companyId, DocumentLock lock, Instant occurredAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("documentId", lock.documentId().toString());
        payload.put("companyId", lock.companyId().toString());
        payload.put("holderCompanyUserId", lock.holderCompanyUserId().toString());
        payload.put("lockToken", lock.lockToken().toString());
        payload.put("baseVersionId", lock.baseVersionId().toString());
        payload.put("comment", lock.comment());
        payload.put("acquiredAt", lock.acquiredAt().toString());
        payload.put("expiresAt", lock.expiresAt().toString());
        publish(companyId, "DocumentCheckedOut", lock.documentId(),
                "document-lock:" + lock.documentId() + ":" + lock.lockToken() + ":checked-out",
                payload, occurredAt);
    }

    public void discarded(UUID companyId, UUID documentId, UUID actorCompanyUserId, UUID lockToken,
                          Instant occurredAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("documentId", documentId.toString());
        payload.put("companyId", companyId.toString());
        payload.put("actorCompanyUserId", actorCompanyUserId.toString());
        payload.put("lockToken", lockToken.toString());
        payload.put("occurredAt", occurredAt.toString());
        publish(companyId, "DocumentLockDiscarded", documentId,
                "document-lock:" + documentId + ":" + lockToken + ":discarded", payload, occurredAt);
    }

    public void checkedIn(UUID companyId, UUID documentId, UUID actorCompanyUserId, UUID lockToken,
                          UUID baseVersionId, int versionNumber, VersionKind versionKind, String comment,
                          Instant occurredAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("documentId", documentId.toString());
        payload.put("companyId", companyId.toString());
        payload.put("actorCompanyUserId", actorCompanyUserId.toString());
        payload.put("lockToken", lockToken.toString());
        payload.put("baseVersionId", baseVersionId.toString());
        payload.put("versionNumber", versionNumber);
        payload.put("versionKind", versionKind == null ? null : versionKind.name());
        payload.put("comment", comment);
        payload.put("occurredAt", occurredAt.toString());
        publish(companyId, "DocumentCheckedIn", documentId,
                "document-lock:" + documentId + ":" + lockToken + ":checked-in", payload, occurredAt);
    }

    public void forceReleased(UUID companyId, UUID documentId, UUID actorCompanyUserId,
                              UUID previousHolderCompanyUserId, UUID lockToken, String reason,
                              Instant occurredAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("documentId", documentId.toString());
        payload.put("companyId", companyId.toString());
        payload.put("actorCompanyUserId", actorCompanyUserId.toString());
        payload.put("previousHolderCompanyUserId", previousHolderCompanyUserId.toString());
        payload.put("lockToken", lockToken.toString());
        payload.put("reason", reason);
        payload.put("occurredAt", occurredAt.toString());
        publish(companyId, "DocumentLockForceReleased", documentId,
                "document-lock:" + documentId + ":" + lockToken + ":force-unlocked", payload, occurredAt);
    }

    private void publish(UUID companyId, String eventType, UUID documentId, String idempotencyKey,
                         Map<String, Object> payload, Instant occurredAt) {
        try {
            publisher.publish(new OutboundEvent(UUID.randomUUID(), companyId, eventType, AGGREGATE_TYPE,
                    documentId.toString(), idempotencyKey, MAPPER.writeValueAsString(payload), occurredAt));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to serialize document lock event", e);
        }
    }
}
