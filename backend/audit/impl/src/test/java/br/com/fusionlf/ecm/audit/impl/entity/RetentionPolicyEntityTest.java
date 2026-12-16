package br.com.fusionlf.ecm.audit.impl.entity;

import br.com.fusionlf.ecm.audit.api.domain.RetentionScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit mapping gate for {@link RetentionPolicyEntity} (RT-002, TDD-first):
 * reflection only, no Spring, no database. Pins the 10 frozen columns of
 * migration {@code V20261218001} (SPEC §5.1/§5.5), the standalone entity shape
 * (no {@code BaseEntity}, no {@code @GeneratedValue}) and the
 * {@code retentionInterval} as {@code Duration} + {@code INTERVAL} (§5.5).
 */
class RetentionPolicyEntityTest {

    private static final Set<String> FROZEN_COLUMNS = Set.of(
            "policy_id", "company_id", "document_type_id", "scope", "retention_interval",
            "enabled", "created_by", "created_at", "updated_by", "updated_at");

    private static final Set<String> NOT_NULL_COLUMNS = Set.of(
            "policy_id", "scope", "retention_interval", "enabled",
            "created_at", "updated_at");

    @Test
    @DisplayName("entity is standalone on retention_policy with exactly the 10 frozen columns")
    void whenInspected_thenStandaloneTableAndExactlyFrozenColumns() {
        assertThat(RetentionPolicyEntity.class.isAnnotationPresent(Entity.class)).isTrue();
        assertThat(RetentionPolicyEntity.class.getAnnotation(Table.class).name())
                .isEqualTo("retention_policy");
        assertThat(RetentionPolicyEntity.class.getSuperclass())
                .as("standalone entity: must NOT extend BaseEntity (SPEC §5.5/§5.6)")
                .isEqualTo(Object.class);

        Map<String, Field> fieldsByColumn = fieldsByColumn();
        assertThat(fieldsByColumn.keySet())
                .as("exactly the 10 frozen columns, no BaseEntity extras")
                .containsExactlyInAnyOrderElementsOf(FROZEN_COLUMNS);
        assertThat(fieldsByColumn).hasSize(10);
    }

    @Test
    @DisplayName("@Id sits on policy_id without @GeneratedValue (service generates the UUID)")
    void whenInspected_thenIdOnPolicyIdWithoutGeneratedValue() throws NoSuchFieldException {
        Field policyId = RetentionPolicyEntity.class.getDeclaredField("policyId");
        assertThat(policyId.isAnnotationPresent(Id.class)).isTrue();
        assertThat(policyId.isAnnotationPresent(GeneratedValue.class)).isFalse();
        assertThat(policyId.getAnnotation(Column.class).name()).isEqualTo("policy_id");
        assertThat(policyId.getType()).isEqualTo(UUID.class);
    }

    @Test
    @DisplayName("nullability and lengths mirror V20261218001; scope is STRING enum")
    void whenInspected_thenNullabilityLengthsAndScopeEnum() throws NoSuchFieldException {
        Map<String, Field> fieldsByColumn = fieldsByColumn();
        for (String column : FROZEN_COLUMNS) {
            boolean nullable = fieldsByColumn.get(column).getAnnotation(Column.class).nullable();
            assertThat(nullable)
                    .as("column %s nullable flag must mirror V20261218001", column)
                    .isEqualTo(!NOT_NULL_COLUMNS.contains(column));
        }
        assertThat(fieldsByColumn.get("scope").getAnnotation(Column.class).length()).isEqualTo(16);

        Field scope = RetentionPolicyEntity.class.getDeclaredField("scope");
        assertThat(scope.getType()).isEqualTo(RetentionScope.class);
        Enumerated enumerated = scope.getAnnotation(Enumerated.class);
        assertThat(enumerated).isNotNull();
        assertThat(enumerated.value()).isEqualTo(EnumType.STRING);
    }

    @Test
    @DisplayName("retentionInterval is Duration mapped with columnDefinition INTERVAL (SPEC §5.5)")
    void whenInspected_thenRetentionIntervalIsDurationInterval() throws NoSuchFieldException {
        Field interval = RetentionPolicyEntity.class.getDeclaredField("retentionInterval");
        assertThat(interval.getType()).isEqualTo(Duration.class);
        assertThat(interval.getAnnotation(Column.class).columnDefinition()).isEqualTo("INTERVAL");
    }

    @Test
    @DisplayName("manual getters/setters round-trip every field (no Lombok)")
    void whenFieldsSet_thenGettersReturnSameValues() {
        RetentionPolicyEntity entity = new RetentionPolicyEntity();
        UUID policyId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID documentTypeId = UUID.randomUUID();
        UUID createdBy = UUID.randomUUID();
        UUID updatedBy = UUID.randomUUID();
        var createdAt = java.time.OffsetDateTime.parse("2026-12-18T10:00:00Z");

        entity.setPolicyId(policyId);
        entity.setCompanyId(companyId);
        entity.setDocumentTypeId(documentTypeId);
        entity.setScope(RetentionScope.TYPE);
        entity.setRetentionInterval(Duration.ofDays(4000));
        entity.setEnabled(true);
        entity.setCreatedBy(createdBy);
        entity.setCreatedAt(createdAt);
        entity.setUpdatedBy(updatedBy);
        entity.setUpdatedAt(createdAt.plusDays(1));

        assertThat(entity.getPolicyId()).isEqualTo(policyId);
        assertThat(entity.getCompanyId()).isEqualTo(companyId);
        assertThat(entity.getDocumentTypeId()).isEqualTo(documentTypeId);
        assertThat(entity.getScope()).isEqualTo(RetentionScope.TYPE);
        assertThat(entity.getRetentionInterval()).isEqualTo(Duration.ofDays(4000));
        assertThat(entity.isEnabled()).isTrue();
        assertThat(entity.getCreatedBy()).isEqualTo(createdBy);
        assertThat(entity.getCreatedAt()).isEqualTo(createdAt);
        assertThat(entity.getUpdatedBy()).isEqualTo(updatedBy);
        assertThat(entity.getUpdatedAt()).isEqualTo(createdAt.plusDays(1));
    }

    @Test
    @DisplayName("every persistent field has a manual getter and setter")
    void whenInspected_thenEveryFieldHasGetterAndSetter() {
        Set<String> missing = new LinkedHashSet<>();
        for (Field field : RetentionPolicyEntity.class.getDeclaredFields()) {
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
        for (Method method : RetentionPolicyEntity.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Field> fieldsByColumn() {
        Map<String, Field> byColumn = new LinkedHashMap<>();
        for (Field field : RetentionPolicyEntity.class.getDeclaredFields()) {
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
