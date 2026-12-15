package br.com.fusionlf.ecm.audit.api.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit gate for {@link AuditEventDraft} (COV-001, TDD-first): the draft carries
 * only caller-owned facts. Actor, IP, hashes and retention are impossible by
 * construction -- no such component or field exists for a caller to supply.
 */
class AuditEventDraftTest {

    private static final Set<String> FROZEN_COMPONENTS = Set.of(
            "action", "resourceType", "resourceId", "outcome", "correlationId",
            "idempotencyKey", "requestPayload", "details", "companyId");

    private static final Set<String> FORBIDDEN = Set.of(
            "actorUserId", "actorCompanyUserId", "actorId", "clientIp", "ip",
            "requestFingerprint", "payloadHash", "hash", " retentionUntil", "retentionUntil",
            "occurredAt", "userId", "companyUserId");

    private static AuditEventDraft validDraft() {
        return new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", UUID.randomUUID(),
                AuditOutcome.SUCCESS, UUID.randomUUID(), "create-doc-1",
                "{\"title\":\"contrato\"}", "{}", null);
    }

    @Test
    @DisplayName("valid draft preserves every caller-owned field")
    void whenValid_thenFieldsPreserved() {
        UUID documentId = UUID.randomUUID();
        UUID correlationId = UUID.randomUUID();
        AuditEventDraft draft = new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", documentId,
                AuditOutcome.SUCCESS, correlationId, "create-doc-1",
                "{\"title\":\"contrato\"}", "{\"source\":\"web\"}", null);

        assertThat(draft.action()).isEqualTo(AuditAction.DOCUMENT_CREATED);
        assertThat(draft.resourceType()).isEqualTo("DOCUMENT");
        assertThat(draft.resourceId()).isEqualTo(documentId);
        assertThat(draft.outcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(draft.correlationId()).isEqualTo(correlationId);
        assertThat(draft.idempotencyKey()).isEqualTo("create-doc-1");
        assertThat(draft.requestPayload()).isEqualTo("{\"title\":\"contrato\"}");
        assertThat(draft.details()).isEqualTo("{\"source\":\"web\"}");
        assertThat(draft.companyId()).isNull();
    }

    @Test
    @DisplayName("resourceId is nullable: batch events carry affected ids in details")
    void whenResourceIdNull_thenAccepted() {
        AuditEventDraft draft = new AuditEventDraft(
                AuditAction.DOCUMENT_DELETED, "DOCUMENT", null,
                AuditOutcome.SUCCESS, UUID.randomUUID(), "delete-batch-1",
                "{}", "{\"documentIds\":[]}", null);

        assertThat(draft.resourceId()).isNull();
    }

    @Test
    @DisplayName("companyId override is accepted (registration/onboarding only)")
    void whenCompanyIdPresent_thenAccepted() {
        UUID companyId = UUID.randomUUID();
        AuditEventDraft draft = new AuditEventDraft(
                AuditAction.COMPANY_REGISTERED, "COMPANY", companyId,
                AuditOutcome.SUCCESS, UUID.randomUUID(), "register-1",
                "{}", "{}", companyId);

        assertThat(draft.companyId()).isEqualTo(companyId);
    }

    @Test
    @DisplayName("null details defaults to an empty JSON object")
    void whenDetailsNull_thenDefaultsToEmptyObject() {
        AuditEventDraft draft = new AuditEventDraft(
                AuditAction.USER_CREATED, "USER", UUID.randomUUID(),
                AuditOutcome.SUCCESS, UUID.randomUUID(), "create-user-1",
                null, null, null);

        assertThat(draft.details()).isEqualTo("{}");
        assertThat(draft.requestPayload()).isNull();
    }

    @Test
    @DisplayName("draft exposes exactly the frozen components -- no actor/IP/hash/retention")
    void whenInspected_thenOnlyFrozenComponents() {
        Set<String> components = Arrays.stream(AuditEventDraft.class.getRecordComponents())
                .map(RecordComponent::getName)
                .collect(Collectors.toSet());

        assertThat(components).isEqualTo(FROZEN_COMPONENTS);
        assertThat(components).doesNotContainAnyElementsOf(FORBIDDEN);

        Set<String> fields = Arrays.stream(AuditEventDraft.class.getDeclaredFields())
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .map(Field::getName)
                .collect(Collectors.toSet());
        assertThat(fields).isEqualTo(FROZEN_COMPONENTS);
    }

    @Test
    @DisplayName("null action is rejected (no free-form action literal)")
    void whenActionNull_thenRejected() {
        assertThatThrownBy(() -> new AuditEventDraft(
                null, "DOCUMENT", UUID.randomUUID(), AuditOutcome.SUCCESS,
                UUID.randomUUID(), "k-1", null, null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("blank resourceType is rejected")
    void whenResourceTypeBlank_thenRejected() {
        assertThatThrownBy(() -> new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, " ", UUID.randomUUID(), AuditOutcome.SUCCESS,
                UUID.randomUUID(), "k-1", null, null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("lowercase resourceType is rejected (CHECK mirror)")
    void whenResourceTypeLowercase_thenRejected() {
        assertThatThrownBy(() -> new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "document", UUID.randomUUID(), AuditOutcome.SUCCESS,
                UUID.randomUUID(), "k-1", null, null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("null outcome is rejected")
    void whenOutcomeNull_thenRejected() {
        assertThatThrownBy(() -> new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", UUID.randomUUID(), null,
                UUID.randomUUID(), "k-1", null, null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("null correlationId is rejected")
    void whenCorrelationIdNull_thenRejected() {
        assertThatThrownBy(() -> new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", UUID.randomUUID(), AuditOutcome.SUCCESS,
                null, "k-1", null, null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("blank or oversized idempotencyKey is rejected")
    void whenIdempotencyKeyInvalid_thenRejected() {
        assertThatThrownBy(() -> new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", UUID.randomUUID(), AuditOutcome.SUCCESS,
                UUID.randomUUID(), " ", null, null, null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", UUID.randomUUID(), AuditOutcome.SUCCESS,
                UUID.randomUUID(), "k".repeat(256), null, null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("non-object details is rejected (JSONB object CHECK mirror)")
    void whenDetailsNotObject_thenRejected() {
        assertThatThrownBy(() -> new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", UUID.randomUUID(), AuditOutcome.SUCCESS,
                UUID.randomUUID(), "k-1", null, "[]", null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", UUID.randomUUID(), AuditOutcome.SUCCESS,
                UUID.randomUUID(), "k-1", null, "not-json", null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("details with a forbidden anti-PII key is rejected")
    void whenDetailsForbiddenKey_thenRejected() {
        assertThatThrownBy(() -> new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", UUID.randomUUID(), AuditOutcome.SUCCESS,
                UUID.randomUUID(), "k-1", null, "{\"email\":\"a@b.c\"}", null))
                .isInstanceOf(DomainException.class);
    }
}
