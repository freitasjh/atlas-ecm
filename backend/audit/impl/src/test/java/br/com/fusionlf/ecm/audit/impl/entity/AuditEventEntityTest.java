package br.com.fusionlf.ecm.audit.impl.entity;

import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit mapping gate for {@link AuditEventEntity} (AU-003, TDD-first): reflection
 * only, no Spring, no database. Pins the 16 frozen columns of ADR-001 §3.1,
 * the standalone entity shape (no {@code BaseEntity}, no {@code @GeneratedValue})
 * and the JSONB/INET Hibernate type codes.
 */
class AuditEventEntityTest {

    private static final Set<String> FROZEN_COLUMNS = Set.of(
            "event_id", "company_id", "actor_user_id", "actor_company_user_id", "action",
            "resource_type", "resource_id", "outcome", "occurred_at", "correlation_id",
            "idempotency_key", "request_fingerprint", "payload_hash", "client_ip",
            "details", "retention_until");

    private static final Set<String> NOT_NULL_COLUMNS = Set.of(
            "event_id", "company_id", "action", "resource_type", "outcome", "occurred_at",
            "correlation_id", "idempotency_key", "request_fingerprint", "payload_hash",
            "details", "retention_until");

    @Test
    @DisplayName("entity is standalone on audit_event with exactly the 16 frozen columns")
    void whenInspected_thenStandaloneTableAndExactlyFrozenColumns() {
        assertThat(AuditEventEntity.class.isAnnotationPresent(Entity.class))
                .as("AuditEventEntity must be a JPA @Entity")
                .isTrue();
        assertThat(AuditEventEntity.class.getAnnotation(Table.class).name())
                .as("table name is frozen by ADR-001 §3.1")
                .isEqualTo("audit_event");
        assertThat(AuditEventEntity.class.getSuperclass())
                .as("standalone entity: must NOT extend BaseEntity (DDL has no created_at/updated_at)")
                .isEqualTo(Object.class);

        Map<String, Field> fieldsByColumn = fieldsByColumn();
        assertThat(fieldsByColumn.keySet())
                .as("exactly the 16 frozen columns, no created_at/updated_at or other extras")
                .containsExactlyInAnyOrderElementsOf(FROZEN_COLUMNS);
        assertThat(fieldsByColumn).hasSize(16);
    }

    @Test
    @DisplayName("@Id sits on event_id without @GeneratedValue (impl generates the UUID)")
    void whenInspected_thenIdOnEventIdWithoutGeneratedValue() throws NoSuchFieldException {
        Field eventId = AuditEventEntity.class.getDeclaredField("eventId");
        assertThat(eventId.isAnnotationPresent(Id.class)).isTrue();
        assertThat(eventId.isAnnotationPresent(GeneratedValue.class))
                .as("impl generates the UUID like AclAuditOperationEntity; no @GeneratedValue")
                .isFalse();
        assertThat(eventId.getAnnotation(Column.class).name()).isEqualTo("event_id");
    }

    @Test
    @DisplayName("nullability mirrors §3.1 and column lengths pin the frozen widths")
    void whenInspected_thenNullabilityAndLengthsMirrorFrozenDdl() {
        Map<String, Field> fieldsByColumn = fieldsByColumn();
        for (String column : FROZEN_COLUMNS) {
            boolean nullable = fieldsByColumn.get(column).getAnnotation(Column.class).nullable();
            assertThat(nullable)
                    .as("column %s nullable flag must mirror ADR-001 §3.1", column)
                    .isEqualTo(!NOT_NULL_COLUMNS.contains(column));
        }
        assertThat(fieldsByColumn.get("action").getAnnotation(Column.class).length()).isEqualTo(64);
        assertThat(fieldsByColumn.get("resource_type").getAnnotation(Column.class).length()).isEqualTo(64);
        assertThat(fieldsByColumn.get("outcome").getAnnotation(Column.class).length()).isEqualTo(16);
        assertThat(fieldsByColumn.get("idempotency_key").getAnnotation(Column.class).length()).isEqualTo(255);
        assertThat(fieldsByColumn.get("request_fingerprint").getAnnotation(Column.class).length()).isEqualTo(64);
        assertThat(fieldsByColumn.get("payload_hash").getAnnotation(Column.class).length()).isEqualTo(64);
    }

    @Test
    @DisplayName("details maps JSONB and client_ip maps INET via Hibernate type codes")
    void whenInspected_thenDetailsJsonbAndClientIpInet() throws NoSuchFieldException {
        Field details = AuditEventEntity.class.getDeclaredField("details");
        JdbcTypeCode detailsType = details.getAnnotation(JdbcTypeCode.class);
        assertThat(detailsType).as("details must carry @JdbcTypeCode").isNotNull();
        assertThat(detailsType.value()).isEqualTo(SqlTypes.JSON);
        assertThat(details.getType()).isEqualTo(String.class);

        Field clientIp = AuditEventEntity.class.getDeclaredField("clientIp");
        JdbcTypeCode clientIpType = clientIp.getAnnotation(JdbcTypeCode.class);
        assertThat(clientIpType).as("client_ip must carry @JdbcTypeCode(SqlTypes.INET)").isNotNull();
        assertThat(clientIpType.value()).isEqualTo(SqlTypes.INET);
        assertThat(clientIp.getType()).isEqualTo(InetAddress.class);
    }

    @Test
    @DisplayName("manual getters/setters round-trip every field (no Lombok)")
    void whenFieldsSet_thenGettersReturnSameValues() throws Exception {
        AuditEventEntity entity = new AuditEventEntity();
        UUID eventId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID actorUserId = UUID.randomUUID();
        UUID actorCompanyUserId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID correlationId = UUID.randomUUID();
        OffsetDateTime occurredAt = OffsetDateTime.parse("2026-12-17T10:00:00Z");
        InetAddress clientIp = InetAddress.getByName("203.0.113.10");

        entity.setEventId(eventId);
        entity.setCompanyId(companyId);
        entity.setActorUserId(actorUserId);
        entity.setActorCompanyUserId(actorCompanyUserId);
        entity.setAction("DOCUMENT_UPLOADED");
        entity.setResourceType("DOCUMENT");
        entity.setResourceId(resourceId);
        entity.setOutcome(AuditOutcome.SUCCESS);
        entity.setOccurredAt(occurredAt);
        entity.setCorrelationId(correlationId);
        entity.setIdempotencyKey("key-1");
        entity.setRequestFingerprint("a".repeat(64));
        entity.setPayloadHash("b".repeat(64));
        entity.setClientIp(clientIp);
        entity.setDetails("{\"ok\":true}");
        entity.setRetentionUntil(occurredAt.plusYears(7));

        assertThat(entity.getEventId()).isEqualTo(eventId);
        assertThat(entity.getCompanyId()).isEqualTo(companyId);
        assertThat(entity.getActorUserId()).isEqualTo(actorUserId);
        assertThat(entity.getActorCompanyUserId()).isEqualTo(actorCompanyUserId);
        assertThat(entity.getAction()).isEqualTo("DOCUMENT_UPLOADED");
        assertThat(entity.getResourceType()).isEqualTo("DOCUMENT");
        assertThat(entity.getResourceId()).isEqualTo(resourceId);
        assertThat(entity.getOutcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(entity.getOccurredAt()).isEqualTo(occurredAt);
        assertThat(entity.getCorrelationId()).isEqualTo(correlationId);
        assertThat(entity.getIdempotencyKey()).isEqualTo("key-1");
        assertThat(entity.getRequestFingerprint()).isEqualTo("a".repeat(64));
        assertThat(entity.getPayloadHash()).isEqualTo("b".repeat(64));
        assertThat(entity.getClientIp()).isEqualTo(clientIp);
        assertThat(entity.getDetails()).isEqualTo("{\"ok\":true}");
        assertThat(entity.getRetentionUntil()).isEqualTo(occurredAt.plusYears(7));
    }

    @Test
    @DisplayName("every persistent field has a manual getter and setter")
    void whenInspected_thenEveryFieldHasGetterAndSetter() {
        Set<String> missing = new LinkedHashSet<>();
        for (Field field : AuditEventEntity.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) {
                continue;
            }
            String suffix = Character.toUpperCase(field.getName().charAt(0)) + field.getName().substring(1);
            if (!hasMethod("get" + suffix) && !hasMethod("is" + suffix)) {
                missing.add(field.getName() + " getter");
            }
            if (!hasMethod("set" + suffix)) {
                missing.add(field.getName() + " setter");
            }
        }
        assertThat(missing).as("manual accessors required (no Lombok)").isEmpty();
    }

    private static boolean hasMethod(String name) {
        for (Method method : AuditEventEntity.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Field> fieldsByColumn() {
        Map<String, Field> byColumn = new LinkedHashMap<>();
        for (Field field : AuditEventEntity.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) {
                continue;
            }
            Column column = field.getAnnotation(Column.class);
            if (column != null) {
                byColumn.put(column.name(), field);
            }
        }
        return byColumn;
    }
}
