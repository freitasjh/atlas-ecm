package br.com.fusionlf.ecm.audit.impl.entity;

import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit mapping gate for {@link RetentionPurgeRunEntity} (RT-002, TDD-first):
 * reflection only, no Spring, no database. Pins the 10 frozen columns of
 * migration {@code V20261218001} (SPEC §5.1/§5.5/§5.6), the standalone entity
 * shape and {@code counts} as {@code Map<String,Object>} + JSON type code.
 */
class RetentionPurgeRunEntityTest {

    private static final Set<String> FROZEN_COLUMNS = Set.of(
            "run_id", "company_id", "dry_run", "status", "requested_by", "approved_by",
            "confirmation_hash", "counts", "started_at", "finished_at");

    private static final Set<String> NOT_NULL_COLUMNS = Set.of(
            "run_id", "dry_run", "status", "counts", "started_at");

    @Test
    @DisplayName("entity is standalone on retention_purge_run with exactly the 10 frozen columns")
    void whenInspected_thenStandaloneTableAndExactlyFrozenColumns() {
        assertThat(RetentionPurgeRunEntity.class.isAnnotationPresent(Entity.class)).isTrue();
        assertThat(RetentionPurgeRunEntity.class.getAnnotation(Table.class).name())
                .isEqualTo("retention_purge_run");
        assertThat(RetentionPurgeRunEntity.class.getSuperclass())
                .as("standalone entity: must NOT extend BaseEntity (SPEC §5.5/§5.6)")
                .isEqualTo(Object.class);

        Map<String, Field> fieldsByColumn = fieldsByColumn();
        assertThat(fieldsByColumn.keySet())
                .as("exactly the 10 frozen columns, no BaseEntity extras")
                .containsExactlyInAnyOrderElementsOf(FROZEN_COLUMNS);
        assertThat(fieldsByColumn).hasSize(10);
    }

    @Test
    @DisplayName("@Id sits on run_id without @GeneratedValue (service generates the UUID)")
    void whenInspected_thenIdOnRunIdWithoutGeneratedValue() throws NoSuchFieldException {
        Field runId = RetentionPurgeRunEntity.class.getDeclaredField("runId");
        assertThat(runId.isAnnotationPresent(Id.class)).isTrue();
        assertThat(runId.isAnnotationPresent(GeneratedValue.class)).isFalse();
        assertThat(runId.getAnnotation(Column.class).name()).isEqualTo("run_id");
        assertThat(runId.getType()).isEqualTo(UUID.class);
    }

    @Test
    @DisplayName("nullability and lengths mirror V20261218001; status is STRING enum")
    void whenInspected_thenNullabilityLengthsAndStatusEnum() throws NoSuchFieldException {
        Map<String, Field> fieldsByColumn = fieldsByColumn();
        for (String column : FROZEN_COLUMNS) {
            boolean nullable = fieldsByColumn.get(column).getAnnotation(Column.class).nullable();
            assertThat(nullable)
                    .as("column %s nullable flag must mirror V20261218001", column)
                    .isEqualTo(!NOT_NULL_COLUMNS.contains(column));
        }
        assertThat(fieldsByColumn.get("status").getAnnotation(Column.class).length()).isEqualTo(16);
        assertThat(fieldsByColumn.get("confirmation_hash").getAnnotation(Column.class).length()).isEqualTo(64);

        Field status = RetentionPurgeRunEntity.class.getDeclaredField("status");
        assertThat(status.getType()).isEqualTo(RunStatus.class);
        Enumerated enumerated = status.getAnnotation(Enumerated.class);
        assertThat(enumerated).isNotNull();
        assertThat(enumerated.value()).isEqualTo(EnumType.STRING);
    }

    @Test
    @DisplayName("counts maps JSONB as Map<String,Object> via Hibernate type code (SPEC §5.5)")
    void whenInspected_thenCountsJsonbMap() throws NoSuchFieldException {
        Field counts = RetentionPurgeRunEntity.class.getDeclaredField("counts");
        JdbcTypeCode typeCode = counts.getAnnotation(JdbcTypeCode.class);
        assertThat(typeCode).as("counts must carry @JdbcTypeCode").isNotNull();
        assertThat(typeCode.value()).isEqualTo(SqlTypes.JSON);
        assertThat(counts.getType()).isEqualTo(Map.class);
        assertThat(((ParameterizedType) counts.getGenericType()).getActualTypeArguments())
                .containsExactly(String.class, Object.class);
        assertThat(counts.getAnnotation(Column.class).columnDefinition()).isEqualTo("JSONB");
    }

    @Test
    @DisplayName("manual getters/setters round-trip every field (no Lombok)")
    void whenFieldsSet_thenGettersReturnSameValues() {
        RetentionPurgeRunEntity entity = new RetentionPurgeRunEntity();
        UUID runId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID requestedBy = UUID.randomUUID();
        UUID approvedBy = UUID.randomUUID();
        OffsetDateTime startedAt = OffsetDateTime.parse("2026-12-18T10:00:00Z");
        Map<String, Object> counts = Map.of("run_kind", "PURGE", "documents_deleted", 3L);

        entity.setRunId(runId);
        entity.setCompanyId(companyId);
        entity.setDryRun(true);
        entity.setStatus(RunStatus.RUNNING);
        entity.setRequestedBy(requestedBy);
        entity.setApprovedBy(approvedBy);
        entity.setConfirmationHash("a".repeat(64));
        entity.setCounts(counts);
        entity.setStartedAt(startedAt);
        entity.setFinishedAt(startedAt.plusMinutes(5));

        assertThat(entity.getRunId()).isEqualTo(runId);
        assertThat(entity.getCompanyId()).isEqualTo(companyId);
        assertThat(entity.isDryRun()).isTrue();
        assertThat(entity.getStatus()).isEqualTo(RunStatus.RUNNING);
        assertThat(entity.getRequestedBy()).isEqualTo(requestedBy);
        assertThat(entity.getApprovedBy()).isEqualTo(approvedBy);
        assertThat(entity.getConfirmationHash()).isEqualTo("a".repeat(64));
        assertThat(entity.getCounts()).isEqualTo(counts);
        assertThat(entity.getStartedAt()).isEqualTo(startedAt);
        assertThat(entity.getFinishedAt()).isEqualTo(startedAt.plusMinutes(5));
    }

    @Test
    @DisplayName("every persistent field has a manual getter and setter")
    void whenInspected_thenEveryFieldHasGetterAndSetter() {
        Set<String> missing = new LinkedHashSet<>();
        for (Field field : RetentionPurgeRunEntity.class.getDeclaredFields()) {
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
        for (Method method : RetentionPurgeRunEntity.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Field> fieldsByColumn() {
        Map<String, Field> byColumn = new LinkedHashMap<>();
        for (Field field : RetentionPurgeRunEntity.class.getDeclaredFields()) {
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
